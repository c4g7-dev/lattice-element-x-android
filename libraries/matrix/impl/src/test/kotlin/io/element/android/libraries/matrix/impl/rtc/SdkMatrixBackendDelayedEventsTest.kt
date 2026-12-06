/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.rtc

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiClient
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rtc.FfiBackendException

/** Lattice: the backend hands the core's delayed events to [MatrixDelayedEvents], and its failures back as the core reads them. */
class SdkMatrixBackendDelayedEventsTest {
    private class RecordingHttp(private val answers: MutableList<Pair<Int, String>>) : MatrixDelayedEvents.Http {
        val requests = mutableListOf<Pair<String, String>>()

        override fun request(method: String, url: String, accessToken: String, body: String?): MatrixDelayedEvents.Answer {
            requests += method to url.removePrefix("https://matrix.example.org")
            val (code, text) = answers.removeAt(0)
            return MatrixDelayedEvents.Answer(code = code, body = text)
        }
    }

    private fun TestScope.backend(http: RecordingHttp) = SdkMatrixBackend(
        client = FakeFfiClient(),
        sessionScope = backgroundScope,
        dispatchers = testCoroutineDispatchers(),
        delayedEvents = MatrixDelayedEvents(
            session = { MatrixDelayedEvents.Session(homeserverUrl = "https://matrix.example.org", accessToken = "token") },
            refreshSession = {},
            http = http,
            newTransactionId = { "txn" },
        ),
    )

    private val withDelayedEvents = 200 to """{"unstable_features":{"org.matrix.msc4140":true,"org.matrix.msc4354":true}}"""

    @Test
    fun `the delayed leave is scheduled, restarted and cancelled over HTTP`() = runTest {
        val http = RecordingHttp(mutableListOf(withDelayedEvents, 200 to """{"delay_id":"delay1"}""", 200 to "{}", 200 to "{}"))
        val backend = backend(http)
        val delayId = backend.sendDelayedStateEvent("!call:example.org", "org.matrix.msc3401.call.member", "_@ada:example.org_DEV", "{}", 20_000uL)
        assertThat(delayId).isEqualTo("delay1")
        backend.restartDelayedEvent("!call:example.org", delayId)
        backend.cancelDelayedEvent("!call:example.org", delayId)
        assertThat(http.requests.map { it.first }).containsExactly("GET", "PUT", "POST", "POST").inOrder()
        assertThat(http.requests[2].second).endsWith("/delayed_events/delay1/restart")
        assertThat(http.requests[3].second).endsWith("/delayed_events/delay1/cancel")
    }

    @Test
    fun `a sticky delayed leave is scheduled with its sticky duration`() = runTest {
        val http = RecordingHttp(mutableListOf(withDelayedEvents, 200 to """{"delay_id":"delay1"}"""))
        val delayId = backend(http).sendDelayedStickyEvent("!call:example.org", "org.matrix.msc4143.rtc.member", "{}", 3_600_000uL, 20_000uL)
        assertThat(delayId).isEqualTo("delay1")
        assertThat(http.requests.last().second).contains("/delayed_event/org.matrix.msc4143.rtc.member/txn")
    }

    @Test
    fun `a homeserver without delayed events is answered M_UNRECOGNIZED, as before`() = runTest {
        val http = RecordingHttp(mutableListOf(200 to """{"unstable_features":{}}"""))
        val failure = try {
            backend(http).sendDelayedStateEvent("!call:example.org", "org.matrix.msc3401.call.member", "_@ada:example.org_DEV", "{}", 20_000uL)
            null
        } catch (failure: FfiBackendException.Failed) {
            failure
        }
        assertThat(failure?.errcode).isEqualTo("M_UNRECOGNIZED")
        assertThat(http.requests).hasSize(1)
    }
}
