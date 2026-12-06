/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.welcome

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.api.welcome.LatticeWelcome
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeChannel
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeParser.SPACE_CHILD_EVENT_TYPE
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeParser.WELCOME_EVENT_TYPE
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class DefaultLatticeWelcomeSourceTest {
    private val space = RoomId("!harbour:example.org")
    private val rules = RoomId("!rules:example.org")
    private val hello = RoomId("!hello:example.org")
    private val builds = RoomId("!builds:example.org")

    private val welcomeContent = """
        {
          "enabled": true,
          "description": "A harbour for people who build weather stations.",
          "channels": [
            { "room_id": "!rules:example.org", "title": "Read the rules", "emoji": "📜" },
            { "room_id": "!hello:example.org", "title": "Say hello", "emoji": "👋" },
            { "room_id": "!builds:example.org", "title": "Show your station" }
          ]
        }
    """.trimIndent()

    private fun welcomeEvent(content: String = welcomeContent) = RawStateEvent(type = WELCOME_EVENT_TYPE, stateKey = "", contentJson = content)

    private fun childEvent(roomId: RoomId, via: String = """["example.org"]""") =
        RawStateEvent(type = SPACE_CHILD_EVENT_TYPE, stateKey = roomId.value, contentJson = """{"via": $via}""")

    private fun createSource(reader: FakeRoomStateReader) = DefaultLatticeWelcomeSource(FakeMatrixClient(roomStateReader = reader))

    @Test
    fun `a space without a welcome screen has none`() = runTest {
        val reader = FakeRoomStateReader()
        assertThat(createSource(reader).welcome(space).getOrThrow()).isNull()
        assertThat(reader.requests).containsExactly("$space $WELCOME_EVENT_TYPE/")
    }

    @Test
    fun `a welcome screen that is turned off is none`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(welcomeEvent(welcomeContent.replace("true", "false")))))
        assertThat(createSource(reader).welcome(space).getOrThrow()).isNull()
    }

    @Test
    fun `only the channels whose room is a child of the space are shown, from the links the sync stored`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(space to listOf(welcomeEvent())),
            localState = mapOf(space to listOf(childEvent(rules, """["example.org", "other.example.org"]"""), childEvent(hello, "[]"), childEvent(builds))),
        )
        val welcome = createSource(reader).welcome(space).getOrThrow()
        assertThat(welcome).isEqualTo(
            LatticeWelcome(
                description = "A harbour for people who build weather stations.",
                channels = listOf(
                    LatticeWelcomeChannel(roomId = rules, title = "Read the rules", emoji = "📜", via = listOf("example.org", "other.example.org")),
                    LatticeWelcomeChannel(roomId = builds, title = "Show your station", emoji = null, via = listOf("example.org")),
                ),
            )
        )
        // Every room had a link in the local store: nothing more was asked.
        assertThat(reader.requests).containsExactly("$space $WELCOME_EVENT_TYPE/")
    }

    @Test
    fun `a link the local store does not have is asked of the homeserver`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(space to listOf(welcomeEvent(), childEvent(hello))),
            localState = mapOf(space to listOf(childEvent(rules))),
        )
        val welcome = createSource(reader).welcome(space).getOrThrow()!!
        assertThat(welcome.channels.map { it.roomId }).containsExactly(rules, hello).inOrder()
        assertThat(reader.requests).containsExactly(
            "$space $WELCOME_EVENT_TYPE/",
            "$space $SPACE_CHILD_EVENT_TYPE/${hello.value}",
            "$space $SPACE_CHILD_EVENT_TYPE/${builds.value}",
        ).inOrder()
    }

    @Test
    fun `channels of rooms that are not children, and no description, are nothing to show`() = runTest {
        val content = """{"enabled": true, "channels": [{"room_id": "!hello:example.org", "title": "Say hello"}]}"""
        val reader = FakeRoomStateReader(
            remoteState = mapOf(space to listOf(welcomeEvent(content))),
            localState = mapOf(space to listOf(childEvent(hello, "[]"))),
        )
        assertThat(createSource(reader).welcome(space).getOrThrow()).isNull()
    }

    @Test
    fun `a description alone is something to show`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(welcomeEvent("""{"enabled": true, "description": "Hi!"}"""))))
        assertThat(createSource(reader).welcome(space).getOrThrow()).isEqualTo(LatticeWelcome(description = "Hi!", channels = emptyList()))
    }

    @Test
    fun `a homeserver that cannot be asked is a failure`() = runTest {
        val reader = FakeRoomStateReader(fetchFailure = { IOException("offline") })
        assertThat(createSource(reader).welcome(space).exceptionOrNull()).isInstanceOf(IOException::class.java)
    }
}
