/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

class ServerSubscriptionTest {
    private val topics = listOf("upAbCdEf123456")

    @Test
    fun `an open subscription reports Connected and hands over each message once`() = runTest {
        val states = mutableListOf<ServerConnectionState>()
        val received = mutableListOf<String>()
        val subscriber = FakeNtfySubscriber(
            listOf({
                flow<NtfyEvent> {
                    emit(NtfyEvent.Open(topics))
                    emit(aMessage("m1"))
                    emit(NtfyEvent.Keepalive)
                    emit(aMessage("m2"))
                    // ntfy may send a message again
                    emit(aMessage("m1"))
                    emit(NtfyEvent.Other("poll_request"))
                    emit(NtfyEvent.Invalid)
                    awaitCancellation()
                }
            })
        )
        val job = launchSubscription(subscriber, states, received)
        runCurrent()
        assertThat(states).containsExactly(
            ServerConnectionState.Connecting,
            ServerConnectionState.Connected(topics.toSet()),
        ).inOrder()
        assertThat(received).containsExactly("m1", "m2").inOrder()
        assertThat(subscriber.subscribed.single().since).isEqualTo("aSince")
        job.cancel()
    }

    @Test
    fun `failed subscriptions are retried with backoff, which resets once one opens`() = runTest {
        val states = mutableListOf<ServerConnectionState>()
        val subscriber = FakeNtfySubscriber(
            listOf(
                { flow<NtfyEvent> { throw IOException("no route") } },
                { flow<NtfyEvent> { throw NtfyHttpException(502, null) } },
                // Opens, then the server closes the stream
                { flow<NtfyEvent> { emit(NtfyEvent.Open(topics)) } },
                { flow<NtfyEvent> { throw IOException("reset") } },
            )
        )
        val job = launchSubscription(subscriber, states, mutableListOf())
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(1)
        assertThat(states.last()).isEqualTo(ServerConnectionState.WaitingToReconnect(ConnectionEnd.NetworkError, 5.seconds))
        advanceTimeBy(5.seconds)
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(2)
        assertThat(states.last()).isEqualTo(ServerConnectionState.WaitingToReconnect(ConnectionEnd.HttpError(502, null), 10.seconds))
        advanceTimeBy(10.seconds)
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(3)
        // It opened, so the next attempt is soon
        assertThat(states.takeLast(2)).containsExactly(
            ServerConnectionState.Connected(topics.toSet()),
            ServerConnectionState.WaitingToReconnect(ConnectionEnd.Closed, 1.seconds),
        ).inOrder()
        advanceTimeBy(1.seconds)
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(4)
        // And the backoff starts again from the first delay
        assertThat(states.last()).isEqualTo(ServerConnectionState.WaitingToReconnect(ConnectionEnd.NetworkError, 5.seconds))
        job.cancel()
    }

    @Test
    fun `a failing message handler does not end the subscription`() = runTest {
        val states = mutableListOf<ServerConnectionState>()
        val subscriber = FakeNtfySubscriber(
            listOf({
                flow<NtfyEvent> {
                    emit(NtfyEvent.Open(topics))
                    emit(aMessage("m1"))
                    awaitCancellation()
                }
            })
        )
        val job = launch {
            ServerSubscription(
                serverUrl = "https://ntfy.sh",
                topics = topics,
                subscriber = subscriber,
                reconnectPolicy = ReconnectPolicy(),
                since = { null },
                onState = { states += it },
                onMessage = { error("failure") },
            ).run()
        }
        runCurrent()
        assertThat(states.last()).isEqualTo(ServerConnectionState.Connected(topics.toSet()))
        assertThat(subscriber.subscribed).hasSize(1)
        job.cancel()
    }

    private fun TestScope.launchSubscription(
        subscriber: NtfySubscriber,
        states: MutableList<ServerConnectionState>,
        received: MutableList<String>,
    ) = launch {
        ServerSubscription(
            serverUrl = "https://ntfy.sh",
            topics = topics,
            subscriber = subscriber,
            reconnectPolicy = ReconnectPolicy(),
            since = { "aSince" },
            onState = { states += it },
            onMessage = { received += it.id },
        ).run()
    }

    private fun aMessage(id: String) = NtfyEvent.Message(id = id, time = 1_765_000_000, topic = topics.first(), body = "{}".encodeToByteArray())
}
