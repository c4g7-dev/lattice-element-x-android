/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.core.aBuildMeta
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class DefaultNtfySubscriberTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `streams the events of the subscription until the server ends it`() = runTest {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "application/x-ndjson; charset=utf-8")
                .setBody(
                    """{"id":"SLiKI64DOt","time":1635528757,"event":"open","topic":"upAbCdEf123456,upGhIjKl789012"}""" + "\n" +
                        "\n" +
                        """{"id":"DGUDShMCsc","time":1635528787,"event":"keepalive","topic":"upAbCdEf123456,upGhIjKl789012"}""" + "\n" +
                        """{"id":"hwQ2YpKdmg","time":1635528791,"event":"message","topic":"upGhIjKl789012","message":"{}"}""" + "\n"
                )
        )
        val subscriber = DefaultNtfySubscriber(aBuildMeta(applicationName = "Lattice", versionName = "26.12.0"))
        val events = subscriber.subscribe(serverUrl(), listOf("upAbCdEf123456", "upGhIjKl789012"), since = "hwQ2YpKdmg").toList()
        assertThat(events).hasSize(3)
        assertThat(events[0]).isEqualTo(NtfyEvent.Open(listOf("upAbCdEf123456", "upGhIjKl789012")))
        assertThat(events[1]).isEqualTo(NtfyEvent.Keepalive)
        assertThat((events[2] as NtfyEvent.Message).id).isEqualTo("hwQ2YpKdmg")
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.path).isEqualTo("/upAbCdEf123456,upGhIjKl789012/json?since=hwQ2YpKdmg")
        // Only the app's name and version: not the phone's model, unlike the app's other requests.
        assertThat(request.getHeader("User-Agent")).isEqualTo("Lattice/26.12.0")
    }

    @Test
    fun `without since, the subscription starts from now`() = runTest {
        server.enqueue(MockResponse().setBody(""))
        val subscriber = DefaultNtfySubscriber(aBuildMeta())
        subscriber.subscribe(serverUrl(), listOf("upAbCdEf123456"), since = null).toList()
        assertThat(server.takeRequest().path).isEqualTo("/upAbCdEf123456/json")
    }

    @Test
    fun `a refusal fails the subscription with its code and how long to wait`() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "120")
                .setBody("""{"code":42901,"http":429,"error":"limit reached: too many requests"}""")
        )
        val subscriber = DefaultNtfySubscriber(aBuildMeta())
        val exception = try {
            subscriber.subscribe(serverUrl(), listOf("upAbCdEf123456"), since = null).toList()
            null
        } catch (e: NtfyHttpException) {
            e
        }
        assertThat(exception?.code).isEqualTo(429)
        assertThat(exception?.retryAfter).isEqualTo(120.seconds)
    }

    private fun serverUrl() = server.url("/").toString().trimEnd('/')
}
