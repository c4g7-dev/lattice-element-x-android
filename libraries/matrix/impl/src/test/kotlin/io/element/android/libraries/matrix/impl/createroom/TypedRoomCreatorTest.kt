/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.createroom

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.createroom.CreateRoomParameters
import io.element.android.libraries.matrix.api.createroom.RoomPreset
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.api.room.history.RoomHistoryVisibility
import io.element.android.libraries.matrix.api.room.join.AllowRule
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.api.roomdirectory.RoomVisibility
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.util.Optional

class TypedRoomCreatorTest {
    private val aSpaceId = RoomId("!space:example.org")

    private val aVoiceChannelInASpace = CreateRoomParameters(
        name = "Lounge",
        topic = "Drop in",
        isEncrypted = true,
        visibility = RoomVisibility.Private,
        preset = RoomPreset.PRIVATE_CHAT,
        joinRuleOverride = JoinRule.Restricted(persistentListOf(AllowRule.RoomMembership(aSpaceId))),
        historyVisibilityOverride = RoomHistoryVisibility.Invited,
        roomType = RoomType.CALL,
    )

    @Test
    fun `a voice channel of a space is a call room every member of the space can join`() {
        val body = parse(TypedRoomRequest.body(aVoiceChannelInASpace, RoomType.CALL))

        assertThat(body["name"]!!.jsonPrimitive.content).isEqualTo("Lounge")
        assertThat(body["topic"]!!.jsonPrimitive.content).isEqualTo("Drop in")
        assertThat(body["visibility"]!!.jsonPrimitive.content).isEqualTo("private")
        assertThat(body["preset"]!!.jsonPrimitive.content).isEqualTo("private_chat")
        assertThat(body["creation_content"]!!.jsonObject["type"]!!.jsonPrimitive.content).isEqualTo("org.matrix.msc3417.call")
        val state = body["initial_state"]!!.jsonArray.map { it.jsonObject }
        assertThat(state.map { it["type"]!!.jsonPrimitive.content })
            .containsExactly("m.room.encryption", "m.room.join_rules", "m.room.history_visibility")
            .inOrder()
        val joinRules = state.first { it["type"]!!.jsonPrimitive.content == "m.room.join_rules" }["content"]!!.jsonObject
        assertThat(joinRules["join_rule"]!!.jsonPrimitive.content).isEqualTo("restricted")
        val allow = joinRules["allow"]!!.jsonArray.single().jsonObject
        assertThat(allow["type"]!!.jsonPrimitive.content).isEqualTo("m.room_membership")
        assertThat(allow["room_id"]!!.jsonPrimitive.content).isEqualTo(aSpaceId.value)
        assertThat(state.first()["content"]!!.jsonObject["algorithm"]!!.jsonPrimitive.content).isEqualTo("m.megolm.v1.aes-sha2")
    }

    @Test
    fun `everyone may join the call, only admins may change widgets, the room's state keeps the server's levels`() {
        val levels = parse(TypedRoomRequest.body(aVoiceChannelInASpace, RoomType.CALL))["power_level_content_override"]!!.jsonObject
        val events = levels["events"]!!.jsonObject
        assertThat(events["org.matrix.msc3401.call.member"]!!.jsonPrimitive.int).isEqualTo(0)
        assertThat(events["m.call.member"]!!.jsonPrimitive.int).isEqualTo(0)
        assertThat(events["im.vector.modular.widgets"]!!.jsonPrimitive.int).isEqualTo(100)
        assertThat(events["m.room.power_levels"]!!.jsonPrimitive.int).isEqualTo(100)
        assertThat(events["m.room.name"]!!.jsonPrimitive.int).isEqualTo(50)
        assertThat(events["m.room.encryption"]!!.jsonPrimitive.int).isEqualTo(100)
        assertThat(levels["invite"]!!.jsonPrimitive.int).isEqualTo(50)
    }

    @Test
    fun `a public voice channel is published, unencrypted, and anyone may invite`() {
        val params = CreateRoomParameters(
            name = "Stage",
            isEncrypted = false,
            visibility = RoomVisibility.Public,
            preset = RoomPreset.PUBLIC_CHAT,
            roomAliasName = Optional.of("stage"),
            roomType = RoomType.CALL,
        )
        val body = parse(TypedRoomRequest.body(params, RoomType.CALL))
        assertThat(body["visibility"]!!.jsonPrimitive.content).isEqualTo("public")
        assertThat(body["preset"]!!.jsonPrimitive.content).isEqualTo("public_chat")
        assertThat(body["room_alias_name"]!!.jsonPrimitive.content).isEqualTo("stage")
        assertThat(body["initial_state"]!!.jsonArray).isEmpty()
        assertThat(body["power_level_content_override"]!!.jsonObject["invite"]!!.jsonPrimitive.int).isEqualTo(0)
        assertThat(body.containsKey("topic")).isFalse()
    }

    @Test
    fun `the room is created with the session's token at the homeserver's createRoom`() = runTest {
        val requests = mutableListOf<Triple<String, String, String>>()
        val creator = TypedRoomCreator(
            session = { TypedRoomCreator.Session("https://matrix.example.org/", "token-1") },
            refreshSession = { error("No renewal needed") },
            post = { url, token, body ->
                requests += Triple(url, token, body)
                TypedRoomCreator.Response(200, """{"room_id":"!new:example.org"}""")
            },
        )
        assertThat(creator.create(aVoiceChannelInASpace, RoomType.CALL)).isEqualTo(RoomId("!new:example.org"))
        val (url, token, body) = requests.single()
        assertThat(url).isEqualTo("https://matrix.example.org/_matrix/client/v3/createRoom")
        assertThat(token).isEqualTo("token-1")
        assertThat(parse(body)["creation_content"]!!.jsonObject["type"]!!.jsonPrimitive.content).isEqualTo(RoomType.CALL)
    }

    @Test
    fun `a refused token is renewed through the SDK and the request is sent once more`() = runTest {
        var token = "expired"
        val tokens = mutableListOf<String>()
        val creator = TypedRoomCreator(
            session = { TypedRoomCreator.Session("https://matrix.example.org", token) },
            refreshSession = { token = "renewed" },
            post = { _, sentToken, _ ->
                tokens += sentToken
                if (sentToken == "expired") {
                    TypedRoomCreator.Response(401, """{"errcode":"M_UNKNOWN_TOKEN","error":"Token expired","soft_logout":true}""")
                } else {
                    TypedRoomCreator.Response(200, """{"room_id":"!new:example.org"}""")
                }
            },
        )
        assertThat(creator.create(aVoiceChannelInASpace, RoomType.CALL)).isEqualTo(RoomId("!new:example.org"))
        assertThat(tokens).containsExactly("expired", "renewed").inOrder()
    }

    @Test
    fun `an error of the server fails the creation with its code`() = runTest {
        val creator = TypedRoomCreator(
            session = { TypedRoomCreator.Session("https://matrix.example.org", "token") },
            refreshSession = {},
            post = { _, _, _ -> TypedRoomCreator.Response(403, """{"errcode":"M_FORBIDDEN","error":"Not allowed"}""") },
        )
        val failure = runCatchingExceptions { creator.create(aVoiceChannelInASpace, RoomType.CALL) }.exceptionOrNull()
        assertThat(failure).isInstanceOf(TypedRoomCreator.CreateRoomException::class.java)
        assertThat(failure!!.message).contains("M_FORBIDDEN")
    }

    private fun parse(body: String): JsonObject = Json.parseToJsonElement(body).jsonObject
}
