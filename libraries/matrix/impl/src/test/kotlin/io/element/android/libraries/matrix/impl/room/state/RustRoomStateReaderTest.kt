/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room.state

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiClient
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.InputStream

class RustRoomStateReaderTest {
    private val aSpaceId = RoomId("!space:example.org")

    private class Request(val url: String, val accessToken: String)

    /** Answers each request with the next of [answers], a status code and a body, and records it. */
    private class FakeRustRoomStateReaderHttpGet(private val answers: MutableList<Pair<Int, String>>) : RustRoomStateReader.HttpGet {
        val requests = mutableListOf<Request>()

        override fun <T> get(url: String, accessToken: String, read: (code: Int, body: InputStream?) -> T): T {
            requests += Request(url, accessToken)
            val (code, body) = answers.removeAt(0)
            return body.byteInputStream().use { read(code, it) }
        }
    }

    private fun TestScope.createReader(
        http: FakeRustRoomStateReaderHttpGet,
        tokens: MutableList<String> = mutableListOf("token1"),
        refreshed: MutableList<Unit> = mutableListOf(),
    ) = RustRoomStateReader(
            client = FakeFfiClient(),
            dispatcher = StandardTestDispatcher(testScheduler),
            session = { RustRoomStateReader.Session(homeserverUrl = "https://matrix.example.org/", accessToken = tokens.first()) },
            refreshSession = {
                refreshed += Unit
                tokens.removeAt(0)
            },
            http = http,
        )

    @Test
    fun `one state event is asked for with the session's token, its path encoded`() = runTest {
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(200 to """{"roles": []}"""))
        val content = createReader(http).fetchStateEvent(aSpaceId, "io.lattice.member_roles", "_@alice:example.org").getOrThrow()
        assertThat(content).isEqualTo("""{"roles": []}""")
        val request = http.requests.single()
        assertThat(request.url).isEqualTo(
            "https://matrix.example.org/_matrix/client/v3/rooms/%21space%3Aexample.org/state/io.lattice.member_roles/_%40alice%3Aexample.org"
        )
        assertThat(request.accessToken).isEqualTo("token1")
    }

    @Test
    fun `the empty state key ends the path with a slash`() = runTest {
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(200 to "{}"))
        createReader(http).fetchStateEvent(aSpaceId, "io.lattice.roles", "").getOrThrow()
        assertThat(http.requests.single().url).endsWith("/state/io.lattice.roles/")
    }

    @Test
    fun `a room without the event is null, not a failure`() = runTest {
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(404 to """{"errcode": "M_NOT_FOUND"}"""))
        assertThat(createReader(http).fetchStateEvent(aSpaceId, "io.lattice.roles", "").getOrThrow()).isNull()
    }

    @Test
    fun `any other answer is a failure`() = runTest {
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(403 to """{"errcode": "M_FORBIDDEN"}""", 500 to "", 403 to ""))
        val reader = createReader(http)
        assertThat(reader.fetchStateEvent(aSpaceId, "io.lattice.roles", "").isFailure).isTrue()
        assertThat(reader.fetchStateEvent(aSpaceId, "io.lattice.roles", "").isFailure).isTrue()
        assertThat(reader.fetchStateEvents(aSpaceId, setOf("io.lattice.roles")).isFailure).isTrue()
    }

    @Test
    fun `a refused token is renewed once and the request sent again with the new one`() = runTest {
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(401 to """{"errcode": "M_UNKNOWN_TOKEN"}""", 200 to "{}"))
        val tokens = mutableListOf("expired", "renewed")
        val refreshed = mutableListOf<Unit>()
        assertThat(createReader(http, tokens, refreshed).fetchStateEvent(aSpaceId, "io.lattice.roles", "").getOrThrow()).isEqualTo("{}")
        assertThat(http.requests.map { it.accessToken }).containsExactly("expired", "renewed").inOrder()
        assertThat(refreshed).hasSize(1)
    }

    @Test
    fun `a token refused twice is a failure`() = runTest {
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(401 to "", 401 to ""))
        val result = createReader(http, mutableListOf("expired", "still expired")).fetchStateEvent(aSpaceId, "io.lattice.roles", "")
        assertThat(result.isFailure).isTrue()
        assertThat(http.requests).hasSize(2)
    }

    @Test
    fun `a room's state is asked for once and only the asked types are kept`() = runTest {
        val state = """
            [
              {"type": "m.room.create", "state_key": "", "content": {"creator": "@alice:example.org"}, "sender": "@alice:example.org"},
              {"type": "m.room.member", "state_key": "@alice:example.org", "content": {"membership": "join"}},
              {"type": "io.lattice.roles", "state_key": "", "content": {"roles": [{"id": "admin", "name": "Admin"}]}},
              {"type": "io.lattice.member_roles", "state_key": "_@alice:example.org", "content": {"roles": ["admin"]}},
              {"type": "io.lattice.member_roles", "state_key": "_@bob:example.org", "content": {}},
              {"type": "io.lattice.member_roles", "content": {"roles": ["admin"]}},
              {"type": "io.lattice.member_roles", "state_key": "_@carol:example.org", "content": "not an object"},
              "not an event"
            ]
        """.trimIndent()
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(200 to state))
        val events = createReader(http).fetchStateEvents(aSpaceId, setOf("io.lattice.roles", "io.lattice.member_roles")).getOrThrow()
        assertThat(http.requests.single().url).isEqualTo("https://matrix.example.org/_matrix/client/v3/rooms/%21space%3Aexample.org/state")
        assertThat(events).containsExactly(
            RawStateEvent("io.lattice.roles", "", """{"roles":[{"id":"admin","name":"Admin"}]}"""),
            RawStateEvent("io.lattice.member_roles", "_@alice:example.org", """{"roles":["admin"]}"""),
            RawStateEvent("io.lattice.member_roles", "_@bob:example.org", "{}"),
        ).inOrder()
    }

    @Test
    fun `an answer that is not a JSON array is a failure`() = runTest {
        val http = FakeRustRoomStateReaderHttpGet(mutableListOf(200 to """{"errcode": "M_UNKNOWN"}"""))
        assertThat(createReader(http).fetchStateEvents(aSpaceId, setOf("io.lattice.roles")).isFailure).isTrue()
    }
}
