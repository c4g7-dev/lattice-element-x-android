/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.rtc

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test
import org.matrix.rtc.FfiBackendException
import java.io.IOException

class MatrixDelayedEventsTest {
    private val roomId = "!call:example.org"
    private val memberType = "org.matrix.msc3401.call.member"
    private val stateKey = "_@ada:example.org_ADADEVICE_m.call"
    private val leaveContent = """{"leave_reason":{"code":"delayed_leave"}}"""
    private val homeserver = "https://matrix.example.org"

    private val versionsWithDelayedEvents = 200 to """{"versions":["v1.11"],"unstable_features":{"org.matrix.msc4140":true,"org.matrix.msc4354":true}}"""
    private val versionsWithoutDelayedEvents = 200 to """{"versions":["v1.11"],"unstable_features":{"org.matrix.msc4140":false}}"""
    private val versionsWithoutStickyEvents = 200 to """{"versions":["v1.11"],"unstable_features":{"org.matrix.msc4140":true}}"""
    private val unrecognized = 404 to """{"errcode":"M_UNRECOGNIZED","error":"Unrecognized request"}"""
    private fun scheduled(delayId: String) = 200 to """{"delay_id":"$delayId"}"""

    private class Request(val method: String, val url: String, val accessToken: String, val body: String?) {
        val path: String get() = url.removePrefix("https://matrix.example.org")
        fun json(): JsonObject = Json.parseToJsonElement(checkNotNull(body)).jsonObject
    }

    /** Answers each request with the next of its answers and records it; an [IOException] answer is thrown. */
    private class FakeMatrixDelayedEventsHttp(vararg answers: Any) : MatrixDelayedEvents.Http {
        private val answers = answers.toMutableList()
        val requests = mutableListOf<Request>()

        override fun request(method: String, url: String, accessToken: String, body: String?): MatrixDelayedEvents.Answer {
            requests += Request(method, url, accessToken, body)
            check(answers.isNotEmpty()) { "Unexpected request: $method $url" }
            return when (val answer = answers.removeAt(0)) {
                is IOException -> throw answer
                is MatrixDelayedEvents.Answer -> answer
                is Pair<*, *> -> MatrixDelayedEvents.Answer(code = answer.first as Int, body = answer.second as String)
                else -> error("Not an answer: $answer")
            }
        }
    }

    private fun delayedEvents(
        http: FakeMatrixDelayedEventsHttp,
        tokens: MutableList<String> = mutableListOf("token1"),
        refreshes: MutableList<Unit> = mutableListOf(),
    ): MatrixDelayedEvents {
        var transactions = 0
        return MatrixDelayedEvents(
            session = { MatrixDelayedEvents.Session(homeserverUrl = "$homeserver/", accessToken = tokens.first()) },
            refreshSession = {
                refreshes += Unit
                if (tokens.size > 1) tokens.removeAt(0)
            },
            http = http,
            newTransactionId = { "txn${++transactions}" },
        )
    }

    private suspend fun MatrixDelayedEvents.scheduleLeave(delayMs: Long = 20_000) =
        scheduleStateEvent(roomId, memberType, stateKey, leaveContent, delayMs)

    private suspend fun failureOf(block: suspend () -> Unit): FfiBackendException.Failed {
        try {
            block()
        } catch (failure: FfiBackendException.Failed) {
            return failure
        }
        throw AssertionError("Expected a failure")
    }

    // Support

    @Test
    fun `a server that does not advertise delayed events is answered as before, and is never sent the event`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithoutDelayedEvents)
        val events = delayedEvents(http)
        val failure = failureOf { events.scheduleLeave() }
        assertThat(failure.errcode).isEqualTo("M_UNRECOGNIZED")
        // Asked once for the session, and nothing else sent: such a server would send the leave at once.
        failureOf { events.scheduleLeave() }
        failureOf { events.restart("delay1") }
        assertThat(http.requests.map { it.method to it.path }).containsExactly("GET" to "/_matrix/client/versions")
    }

    @Test
    fun `a server whose versions say nothing of delayed events has none`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(200 to """{"versions":["v1.11"]}""")
        assertThat(failureOf { delayedEvents(http).scheduleLeave() }.errcode).isEqualTo("M_UNRECOGNIZED")
    }

    @Test
    fun `a sticky delayed event needs sticky events too, a state one does not`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithoutStickyEvents, scheduled("delay1"))
        val events = delayedEvents(http)
        val failure = failureOf { events.scheduleStickyEvent(roomId, "org.matrix.msc4143.rtc.member", leaveContent, 3_600_000, 20_000) }
        assertThat(failure.errcode).isEqualTo("M_UNRECOGNIZED")
        assertThat(events.scheduleLeave()).isEqualTo("delay1")
        assertThat(http.requests).hasSize(2)
    }

    @Test
    fun `versions that cannot be read are a passing failure, and are asked for again`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(500 to "", IOException("No network"), versionsWithDelayedEvents, scheduled("delay1"))
        val events = delayedEvents(http)
        val serverError = failureOf { events.scheduleLeave() }
        assertThat(serverError.errcode).isNull()
        assertThat(serverError.status).isEqualTo(500.toUShort())
        val offline = failureOf { events.scheduleLeave() }
        assertThat(offline.errcode).isNull()
        assertThat(offline.status).isNull()
        assertThat(events.scheduleLeave()).isEqualTo("delay1")
        assertThat(http.requests.count { it.path == "/_matrix/client/versions" }).isEqualTo(3)
    }

    // Scheduling

    @Test
    fun `a delayed state event is scheduled on MSC4140's endpoint with the session's token`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, scheduled("delay1"))
        assertThat(delayedEvents(http).scheduleLeave()).isEqualTo("delay1")
        val request = http.requests.last()
        assertThat(request.method).isEqualTo("PUT")
        assertThat(request.path).isEqualTo(
            "/_matrix/client/unstable/org.matrix.msc4140/rooms/%21call%3Aexample.org/delayed_event/org.matrix.msc3401.call.member/txn1"
        )
        assertThat(request.accessToken).isEqualTo("token1")
        val body = request.json()
        assertThat(body["delay_ms"]?.jsonPrimitive?.long).isEqualTo(20_000)
        assertThat(body["state_key"]?.jsonPrimitive?.content).isEqualTo(stateKey)
        assertThat(body["content"]).isEqualTo(Json.parseToJsonElement(leaveContent))
    }

    @Test
    fun `a server without MSC4140's endpoint gets the delay as a query parameter of the state endpoint, from then on`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, unrecognized, scheduled("delay1"), scheduled("delay2"))
        val events = delayedEvents(http)
        assertThat(events.scheduleLeave()).isEqualTo("delay1")
        assertThat(events.scheduleLeave()).isEqualTo("delay2")
        val legacy = "/_matrix/client/v3/rooms/%21call%3Aexample.org/state/org.matrix.msc3401.call.member/" +
            "_%40ada%3Aexample.org_ADADEVICE_m.call?org.matrix.msc4140.delay=20000"
        assertThat(http.requests.drop(2).map { it.method to it.path }).containsExactly("PUT" to legacy, "PUT" to legacy)
        // The content as it is, not wrapped.
        assertThat(http.requests[2].body).isEqualTo(leaveContent)
    }

    @Test
    fun `a 404 that is not a Matrix error also means the endpoint is unknown`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, 404 to "<html>Not found</html>", scheduled("delay1"))
        assertThat(delayedEvents(http).scheduleLeave()).isEqualTo("delay1")
        assertThat(http.requests.last().path).contains("/state/")
    }

    @Test
    fun `a delayed sticky event carries its sticky duration on either endpoint`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, unrecognized, scheduled("delay1"))
        val delayId = delayedEvents(http).scheduleStickyEvent(roomId, "org.matrix.msc4143.rtc.member", leaveContent, 3_600_000, 20_000)
        assertThat(delayId).isEqualTo("delay1")
        val dedicated = http.requests[1]
        assertThat(dedicated.path).isEqualTo(
            "/_matrix/client/unstable/org.matrix.msc4140/rooms/%21call%3Aexample.org/delayed_event/org.matrix.msc4143.rtc.member/txn1"
        )
        assertThat(dedicated.json()["org.matrix.msc4354.sticky_duration_ms"]?.jsonPrimitive?.long).isEqualTo(3_600_000)
        assertThat(dedicated.json().containsKey("state_key")).isFalse()
        // The same transaction on the other endpoint: it is one request, retried where the server knows it.
        assertThat(http.requests[2].path).isEqualTo(
            "/_matrix/client/v3/rooms/%21call%3Aexample.org/send/org.matrix.msc4143.rtc.member/txn1" +
                "?org.matrix.msc4140.delay=20000&org.matrix.msc4354.sticky_duration_ms=3600000"
        )
    }

    @Test
    fun `an answer without a delay id is a failure`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, 200 to "{}")
        assertThat(failureOf { delayedEvents(http).scheduleLeave() }.reason).contains("no delay_id")
    }

    @Test
    fun `content that is not JSON is not sent`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents)
        val failure = failureOf { delayedEvents(http).scheduleStateEvent(roomId, memberType, stateKey, "not json", 20_000) }
        assertThat(failure.permanent).isTrue()
        assertThat(http.requests).hasSize(1)
    }

    @Test
    fun `a refusal is passed on with its errcode, status and reason for the core to classify`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(
            versionsWithDelayedEvents,
            403 to """{"errcode":"M_FORBIDDEN","error":"Sending delayed events has been disallowed"}""",
        )
        val failure = failureOf { delayedEvents(http).scheduleLeave() }
        assertThat(failure.errcode).isEqualTo("M_FORBIDDEN")
        assertThat(failure.status).isEqualTo(403.toUShort())
        assertThat(failure.reason).contains("Sending delayed events has been disallowed")
    }

    // The server's maximum delay

    @Test
    fun `an older Synapse's maximum is read from its refusal, the delay shortened to it and kept to from then on`() = runTest {
        val tooLong = 400 to
            """{"errcode":"M_UNKNOWN","error":"too long","org.matrix.msc4140.errcode":"M_MAX_DELAY_EXCEEDED","org.matrix.msc4140.max_delay":16000}"""
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, tooLong, scheduled("delay1"), scheduled("delay2"))
        val events = delayedEvents(http)
        assertThat(events.scheduleLeave()).isEqualTo("delay1")
        assertThat(http.requests[2].json()["delay_ms"]?.jsonPrimitive?.long).isEqualTo(16_000)
        assertThat(events.maxDelayMs).isEqualTo(16_000)
        assertThat(events.scheduleLeave()).isEqualTo("delay2")
        assertThat(http.requests[3].json()["delay_ms"]?.jsonPrimitive?.long).isEqualTo(16_000)
    }

    @Test
    fun `M_DELAY_TOO_LARGE takes the maximum from the capabilities`() = runTest {
        val capabilities = 200 to """{"capabilities":{"m.delayed_events":{"max_delay_ms":18000,"max_scheduled":10}}}"""
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, 400 to """{"errcode":"M_DELAY_TOO_LARGE"}""", capabilities, scheduled("delay1"))
        assertThat(delayedEvents(http).scheduleLeave()).isEqualTo("delay1")
        assertThat(http.requests[2].path).isEqualTo("/_matrix/client/v3/capabilities")
        assertThat(http.requests[3].json()["delay_ms"]?.jsonPrimitive?.long).isEqualTo(18_000)
    }

    @Test
    fun `the unstable capability and error code are read too`() = runTest {
        val capabilities = 200 to """{"capabilities":{"org.matrix.msc4140.delayed_events":{"max_delay_ms":17000}}}"""
        val http = FakeMatrixDelayedEventsHttp(
            versionsWithDelayedEvents,
            400 to """{"errcode":"ORG.MATRIX.MSC4140_DELAY_TOO_LARGE"}""",
            capabilities,
            scheduled("delay1"),
        )
        assertThat(delayedEvents(http).scheduleLeave()).isEqualTo("delay1")
        assertThat(http.requests[3].json()["delay_ms"]?.jsonPrimitive?.long).isEqualTo(17_000)
    }

    @Test
    fun `without a maximum to read, the delay is halved`() = runTest {
        val tooLarge = 400 to """{"errcode":"M_DELAY_TOO_LARGE"}"""
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, tooLarge, 500 to "", scheduled("delay1"))
        assertThat(delayedEvents(http).scheduleLeave(delayMs = 60_000)).isEqualTo("delay1")
        assertThat(http.requests.last().json()["delay_ms"]?.jsonPrimitive?.long).isEqualTo(30_000)
    }

    @Test
    fun `a maximum too short to keep a call's delayed leave alive is no delayed events, and nothing more is sent`() = runTest {
        val tooLong = 400 to """{"errcode":"M_UNKNOWN","org.matrix.msc4140.errcode":"M_MAX_DELAY_EXCEEDED","org.matrix.msc4140.max_delay":5000}"""
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, tooLong)
        val events = delayedEvents(http)
        assertThat(failureOf { events.scheduleLeave() }.errcode).isEqualTo("M_UNRECOGNIZED")
        assertThat(http.requests).hasSize(2)
        // Remembered: the next join does not try again.
        assertThat(failureOf { events.scheduleLeave() }.errcode).isEqualTo("M_UNRECOGNIZED")
        assertThat(http.requests).hasSize(2)
    }

    @Test
    fun `a capability of 0 means delayed events are turned off`() = runTest {
        val capabilities = 200 to """{"capabilities":{"m.delayed_events":{"max_delay_ms":0}}}"""
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, 400 to """{"errcode":"M_DELAY_TOO_LARGE"}""", capabilities)
        assertThat(failureOf { delayedEvents(http).scheduleLeave() }.errcode).isEqualTo("M_UNRECOGNIZED")
    }

    @Test
    fun `a delay the call itself asks to be short is sent as it is`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, scheduled("delay1"))
        assertThat(delayedEvents(http).scheduleLeave(delayMs = 8_000)).isEqualTo("delay1")
        assertThat(http.requests.last().json()["delay_ms"]?.jsonPrimitive?.long).isEqualTo(8_000)
    }

    // Restart, cancel and send

    @Test
    fun `restart, cancel and send are posted per action`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, 200 to "{}", 200 to "{}", 200 to "{}")
        val events = delayedEvents(http)
        events.restart("delay/1")
        events.cancel("delay/1")
        events.send("delay/1")
        assertThat(http.requests.drop(1).map { it.method to it.path }).containsExactly(
            "POST" to "/_matrix/client/unstable/org.matrix.msc4140/delayed_events/delay%2F1/restart",
            "POST" to "/_matrix/client/unstable/org.matrix.msc4140/delayed_events/delay%2F1/cancel",
            "POST" to "/_matrix/client/unstable/org.matrix.msc4140/delayed_events/delay%2F1/send",
        ).inOrder()
        assertThat(http.requests.drop(1).all { it.accessToken == "token1" }).isTrue()
    }

    @Test
    fun `a server without the per-action endpoints gets the action in the body, from then on`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, unrecognized, 200 to "{}", 200 to "{}")
        val events = delayedEvents(http)
        events.restart("delay1")
        events.cancel("delay1")
        assertThat(http.requests.drop(2).map { it.path to it.json()["action"]?.jsonPrimitive?.content }).containsExactly(
            "/_matrix/client/unstable/org.matrix.msc4140/delayed_events/delay1" to "restart",
            "/_matrix/client/unstable/org.matrix.msc4140/delayed_events/delay1" to "cancel",
        ).inOrder()
    }

    @Test
    fun `a delay that is gone is M_NOT_FOUND, for the core to arm a new one`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, 404 to """{"errcode":"M_NOT_FOUND","error":"Unknown delay_id"}""")
        val failure = failureOf { delayedEvents(http).restart("delay1") }
        assertThat(failure.errcode).isEqualTo("M_NOT_FOUND")
        assertThat(failure.status).isEqualTo(404.toUShort())
        // Not taken for an unknown endpoint.
        assertThat(http.requests).hasSize(2)
    }

    @Test
    fun `a lost connection during a restart is a passing failure`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, IOException("timeout"))
        val failure = failureOf { delayedEvents(http).restart("delay1") }
        assertThat(failure.errcode).isNull()
        assertThat(failure.status).isNull()
        assertThat(failure.permanent).isFalse()
    }

    // Tokens and rate limits

    @Test
    fun `an expired token is renewed once and the request sent again with the new one`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, 401 to """{"errcode":"M_UNKNOWN_TOKEN","soft_logout":true}""", scheduled("delay1"))
        val refreshes = mutableListOf<Unit>()
        val events = delayedEvents(http, tokens = mutableListOf("token1", "token2"), refreshes = refreshes)
        assertThat(events.scheduleLeave()).isEqualTo("delay1")
        assertThat(refreshes).hasSize(1)
        assertThat(http.requests.map { it.accessToken }).containsExactly("token1", "token1", "token2").inOrder()
        // The same transaction: a retry of the same request.
        assertThat(http.requests[1].path).isEqualTo(http.requests[2].path)
    }

    @Test
    fun `a token refused twice is a failure with its status`() = runTest {
        val http = FakeMatrixDelayedEventsHttp(
            versionsWithDelayedEvents,
            401 to """{"errcode":"M_UNKNOWN_TOKEN"}""",
            401 to """{"errcode":"M_UNKNOWN_TOKEN"}""",
        )
        val failure = failureOf { delayedEvents(http).restart("delay1") }
        assertThat(failure.errcode).isEqualTo("M_UNKNOWN_TOKEN")
        assertThat(failure.status).isEqualTo(401.toUShort())
    }

    @Test
    fun `a rate limit carries how long to wait, from the body or the header`() = runTest {
        val limited = 429 to """{"errcode":"M_LIMIT_EXCEEDED","retry_after_ms":2500}"""
        val limitedByHeader = MatrixDelayedEvents.Answer(code = 429, body = """{"errcode":"M_LIMIT_EXCEEDED"}""", retryAfterMs = 3000)
        val http = FakeMatrixDelayedEventsHttp(versionsWithDelayedEvents, limited, limitedByHeader)
        val events = delayedEvents(http)
        val fromBody = failureOf { events.restart("delay1") }
        assertThat(fromBody.errcode).isEqualTo("M_LIMIT_EXCEEDED")
        assertThat(fromBody.retryAfterMs).isEqualTo(2_500uL)
        assertThat(failureOf { events.restart("delay1") }.retryAfterMs).isEqualTo(3_000uL)
    }
}
