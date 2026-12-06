/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.pushproviders.builtin.BuiltInPushRegistration
import io.element.android.libraries.pushproviders.builtin.FakeBuiltInPushMessageHandler
import io.element.android.libraries.pushproviders.builtin.InMemoryBuiltInPushStore
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

class DefaultBuiltInPushConnectionTest {
    private val registration = BuiltInPushRegistration(
        clientSecret = "aClientSecret",
        serverUrl = "https://ntfy.sh",
        topic = "upAbCdEf123456",
        createdAtSeconds = 1_765_000_000,
    )

    @Test
    fun `without registrations, nothing is subscribed`() = runTest {
        val subscriber = FakeNtfySubscriber(listOf({ openForever() }))
        val connection = createConnection(subscriber = subscriber)
        connection.start()
        runCurrent()
        assertThat(connection.state.value).isEqualTo(BuiltInPushConnectionState.Stopped)
        assertThat(subscriber.subscribed).isEmpty()
    }

    @Test
    fun `registrations are subscribed to, from when the first topic was made, and pushes are handed over`() = runTest {
        val store = InMemoryBuiltInPushStore(registrations = listOf(registration))
        val handler = FakeBuiltInPushMessageHandler()
        val subscriber = FakeNtfySubscriber(
            listOf({
                flow<NtfyEvent> {
                    emit(NtfyEvent.Open(listOf(registration.topic)))
                    emit(NtfyEvent.Message("hwQ2YpKdmg", 1_765_000_100, registration.topic, "{}".encodeToByteArray()))
                    awaitCancellation()
                }
            })
        )
        val connection = createConnection(store = store, subscriber = subscriber, messageHandler = handler)
        connection.start()
        runCurrent()
        assertThat(subscriber.subscribed.single()).isEqualTo(
            FakeNtfySubscriber.Subscription("https://ntfy.sh", listOf(registration.topic), since = "1765000000")
        )
        assertThat(connection.state.value.isConnected()).isTrue()
        assertThat(connection.awaitSubscribed("https://ntfy.sh", registration.topic, 1.seconds)).isTrue()
        assertThat(handler.handled).containsExactly("https://ntfy.sh" to "hwQ2YpKdmg")
        // The next subscription resumes after this push.
        assertThat(store.getLastMessageId("https://ntfy.sh")).isEqualTo("hwQ2YpKdmg")
    }

    @Test
    fun `a new registration subscribes again with every topic of the server`() = runTest {
        val store = InMemoryBuiltInPushStore(registrations = listOf(registration))
        val subscriber = FakeNtfySubscriber(listOf({ openForever() }))
        val connection = createConnection(store = store, subscriber = subscriber)
        connection.start()
        runCurrent()
        store.saveRegistration(registration.copy(clientSecret = "anotherClientSecret", topic = "upGhIjKl789012"))
        runCurrent()
        assertThat(subscriber.subscribed.last().topics).containsExactly("upAbCdEf123456", "upGhIjKl789012").inOrder()
        store.removeRegistration("aClientSecret")
        store.removeRegistration("anotherClientSecret")
        runCurrent()
        assertThat(connection.state.value).isEqualTo(BuiltInPushConnectionState.Stopped)
        assertThat(subscriber.subscribed).hasSize(2)
    }

    @Test
    fun `without network, it waits, and a new network subscribes again at once`() = runTest {
        val store = InMemoryBuiltInPushStore(registrations = listOf(registration))
        val network = FakeDefaultNetworkObserver(initialNetwork = null)
        val subscriber = FakeNtfySubscriber(listOf({ openForever() }))
        val connection = createConnection(store = store, subscriber = subscriber, networkObserver = network)
        connection.start()
        runCurrent()
        assertThat(connection.state.value).isEqualTo(BuiltInPushConnectionState.WaitingForNetwork)
        assertThat(subscriber.subscribed).isEmpty()
        network.network.value = "wifi"
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(1)
        // From Wi-Fi to mobile data: the old connection is gone, subscribe again without waiting.
        network.network.value = "mobile"
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(2)
        assertThat(connection.state.value.isConnected()).isTrue()
    }

    @Test
    fun `reconnectNow subscribes again without waiting for the backoff`() = runTest {
        val store = InMemoryBuiltInPushStore(registrations = listOf(registration))
        val subscriber = FakeNtfySubscriber(listOf({ flow<NtfyEvent> { throw IOException("unreachable") } }))
        val connection = createConnection(store = store, subscriber = subscriber)
        connection.start()
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(1)
        val serverState = (connection.state.value as BuiltInPushConnectionState.Running).servers.getValue("https://ntfy.sh")
        assertThat(serverState).isEqualTo(ServerConnectionState.WaitingToReconnect(ConnectionEnd.NetworkError, 5.seconds))
        connection.reconnectNow()
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(2)
    }

    @Test
    fun `start is done once`() = runTest {
        val store = InMemoryBuiltInPushStore(registrations = listOf(registration))
        val subscriber = FakeNtfySubscriber(listOf({ openForever() }))
        val connection = createConnection(store = store, subscriber = subscriber)
        connection.start()
        connection.start()
        runCurrent()
        assertThat(subscriber.subscribed).hasSize(1)
    }

    private fun openForever() = flow<NtfyEvent> {
        emit(NtfyEvent.Open(listOf("upAbCdEf123456", "upGhIjKl789012")))
        awaitCancellation()
    }

    private fun TestScope.createConnection(
        store: InMemoryBuiltInPushStore = InMemoryBuiltInPushStore(),
        subscriber: NtfySubscriber = FakeNtfySubscriber(listOf({ openForever() })),
        networkObserver: DefaultNetworkObserver = FakeDefaultNetworkObserver(),
        messageHandler: FakeBuiltInPushMessageHandler = FakeBuiltInPushMessageHandler(),
    ) = DefaultBuiltInPushConnection(
        coroutineScope = backgroundScope,
        store = store,
        subscriber = subscriber,
        networkObserver = networkObserver,
        messageHandler = messageHandler,
    )
}
