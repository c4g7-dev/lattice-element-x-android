/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.createroom

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.createroom.CreateRoomParameters
import io.element.android.libraries.matrix.api.createroom.RoomPreset
import io.element.android.libraries.matrix.api.room.history.RoomHistoryVisibility
import io.element.android.libraries.matrix.api.room.join.AllowRule
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.api.roomdirectory.RoomVisibility
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.jvm.optionals.getOrNull

/**
 * Lattice: the body of a `createRoom` request for a room of a type the SDK cannot create, such as a voice channel
 * (`org.matrix.msc3417.call`): the SDK's parameters know only rooms and spaces. The request says what the SDK's own
 * would say for the same parameters, with the type in the creation content, and the power levels Element Web gives a
 * call room: everyone may join the call, only admins may change widgets.
 *
 * `power_level_content_override` replaces the server's `events` map rather than merging into it, so the server's
 * defaults for the room's own state are spelled out, as Element Web does.
 */
internal object TypedRoomRequest {
    private const val ENCRYPTION_ALGORITHM = "m.megolm.v1.aes-sha2"
    private const val ADMIN = 100
    private const val MODERATOR = 50

    /** The power levels of the room's state, as Synapse sets them and Element Web repeats them. */
    private val DEFAULT_EVENT_POWER_LEVELS = mapOf(
        "m.room.avatar" to MODERATOR,
        "m.room.canonical_alias" to MODERATOR,
        "m.room.encryption" to ADMIN,
        "m.room.history_visibility" to ADMIN,
        "m.room.name" to MODERATOR,
        "m.room.power_levels" to ADMIN,
        "m.room.server_acl" to ADMIN,
        "m.room.tombstone" to ADMIN,
    )

    fun body(params: CreateRoomParameters, roomType: String): String {
        val hasPublicAccess = params.preset == RoomPreset.PUBLIC_CHAT || params.joinRuleOverride == JoinRule.Public
        val json = buildJsonObject {
            params.name?.let { put("name", it) }
            params.topic?.let { put("topic", it) }
            put("visibility", params.visibility.value())
            put("preset", params.preset.value())
            if (params.isDirect) put("is_direct", true)
            params.invite?.takeIf { it.isNotEmpty() }?.let { invite ->
                putJsonArray("invite") { invite.forEach { add(JsonPrimitive(it.value)) } }
            }
            params.roomAliasName.getOrNull()?.let { put("room_alias_name", it) }
            putJsonObject("creation_content") { put("type", roomType) }
            put("initial_state", initialState(params))
            putJsonObject("power_level_content_override") {
                // As the SDK's own rooms: anyone may invite to a public room, moderators to the others and to one
                // people ask to join.
                put("invite", if (hasPublicAccess && params.joinRuleOverride != JoinRule.Knock) 0 else MODERATOR)
                putJsonObject("events") {
                    DEFAULT_EVENT_POWER_LEVELS.forEach { (type, level) -> put(type, level) }
                    // Everyone may join the call: that is the room's purpose.
                    put("org.matrix.msc3401.call.member", 0)
                    put("m.call.member", 0)
                    // Only admins may change the room's widgets, as Element Web sets for a call room.
                    put("im.vector.modular.widgets", ADMIN)
                }
            }
        }
        return Json.encodeToString(JsonObject.serializer(), json)
    }

    private fun initialState(params: CreateRoomParameters): JsonArray = buildJsonArray {
        if (params.isEncrypted) {
            add(stateEvent("m.room.encryption") { put("algorithm", ENCRYPTION_ALGORITHM) })
        }
        params.avatar?.let { url ->
            add(stateEvent("m.room.avatar") { put("url", url) })
        }
        params.joinRuleOverride?.let { joinRule ->
            add(stateEvent("m.room.join_rules") { joinRuleContent(joinRule) })
        }
        params.historyVisibilityOverride?.let { visibility ->
            add(stateEvent("m.room.history_visibility") { put("history_visibility", visibility.value()) })
        }
    }

    private fun stateEvent(type: String, content: JsonObjectBuilder.() -> Unit) = buildJsonObject {
        put("type", type)
        put("state_key", "")
        putJsonObject("content", content)
    }

    private fun JsonObjectBuilder.joinRuleContent(joinRule: JoinRule) {
        when (joinRule) {
            JoinRule.Public -> put("join_rule", "public")
            JoinRule.Knock -> put("join_rule", "knock")
            JoinRule.Invite -> put("join_rule", "invite")
            is JoinRule.Restricted -> {
                put("join_rule", "restricted")
                put("allow", allowRules(joinRule.rules))
            }
            is JoinRule.KnockRestricted -> {
                put("join_rule", "knock_restricted")
                put("allow", allowRules(joinRule.rules))
            }
            is JoinRule.Custom -> put("join_rule", joinRule.value)
        }
    }

    private fun allowRules(rules: List<AllowRule>): JsonArray = buildJsonArray {
        rules.forEach { rule ->
            when (rule) {
                is AllowRule.RoomMembership -> add(
                    buildJsonObject {
                        put("type", "m.room_membership")
                        put("room_id", rule.roomId.value)
                    }
                )
                is AllowRule.Custom -> runCatchingExceptions { Json.parseToJsonElement(rule.json) }.getOrNull()?.let { add(it) }
            }
        }
    }

    private fun RoomVisibility.value(): String = when (this) {
        RoomVisibility.Public -> "public"
        RoomVisibility.Private -> "private"
        is RoomVisibility.Custom -> value
    }

    private fun RoomPreset.value(): String = when (this) {
        RoomPreset.PRIVATE_CHAT -> "private_chat"
        RoomPreset.TRUSTED_PRIVATE_CHAT -> "trusted_private_chat"
        RoomPreset.PUBLIC_CHAT -> "public_chat"
    }

    private fun RoomHistoryVisibility.value(): String = when (this) {
        RoomHistoryVisibility.Invited -> "invited"
        RoomHistoryVisibility.Joined -> "joined"
        RoomHistoryVisibility.Shared -> "shared"
        RoomHistoryVisibility.WorldReadable -> "world_readable"
        is RoomHistoryVisibility.Custom -> value
    }
}
