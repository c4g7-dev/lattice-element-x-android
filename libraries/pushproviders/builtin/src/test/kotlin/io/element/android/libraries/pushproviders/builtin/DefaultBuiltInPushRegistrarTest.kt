/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.push.test.FakePusherSubscriber
import io.element.android.libraries.pushproviders.api.InvalidPushServerException
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnectionState
import io.element.android.libraries.pushproviders.builtin.connection.ConnectionEnd
import io.element.android.libraries.pushproviders.builtin.connection.FakeBuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.connection.FakeNtfySubscriber
import io.element.android.libraries.pushproviders.builtin.connection.NtfyEvent
import io.element.android.libraries.pushproviders.builtin.connection.NtfyHttpException
import io.element.android.libraries.pushproviders.builtin.connection.ServerConnectionState
import io.element.android.libraries.pushproviders.builtin.service.FakeBuiltInPushServiceStarter
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import io.element.android.services.toolbox.test.systemclock.A_FAKE_TIMESTAMP
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class DefaultBuiltInPushRegistrarTest {
    private val aClientSecret = "aClientSecret"

    @Test
    fun `register makes a topic, subscribes, then registers the pusher through ntfy's gateway`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val starter = FakeBuiltInPushServiceStarter()
        val awaitSubscribed = lambdaRecorder<String, String, Boolean> { _, _ -> true }
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            serviceStarter = starter,
            connection = FakeBuiltInPushConnection(awaitSubscribedResult = awaitSubscribed),
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher),
        )
        val result = registrar.register(FakeMatrixClient(), aClientSecret)
        assertThat(result.isSuccess).isTrue()
        val registration = store.getRegistration(aClientSecret)!!
        assertThat(registration.serverUrl).isEqualTo("https://ntfy.sh")
        assertThat(NtfyTopics.isValidTopic(registration.topic)).isTrue()
        assertThat(registration.createdAtSeconds).isEqualTo(FakeSystemClock().epochMillis() / 1000)
        assertThat(registration.endpoint).isEqualTo("https://ntfy.sh/${registration.topic}?up=1")
        assertThat(registration.gateway).isEqualTo("https://ntfy.sh/_matrix/push/v1/notify")
        assertThat(starter.ensureRunningCount).isEqualTo(1)
        awaitSubscribed.assertions().isCalledOnce().with(value("https://ntfy.sh"), value(registration.topic))
        registerPusher.assertions().isCalledOnce()
            .with(any(), value("https://ntfy.sh/${registration.topic}?up=1"), value("https://ntfy.sh/_matrix/push/v1/notify"))
    }

    @Test
    fun `register again keeps the topic`() = runTest {
        val existing = aRegistration()
        val store = InMemoryBuiltInPushStore(registrations = listOf(existing))
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(store = store, pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher))
        registrar.register(FakeMatrixClient(), aClientSecret)
        assertThat(store.getRegistration(aClientSecret)?.topic).isEqualTo(existing.topic)
        registerPusher.assertions().isCalledOnce().with(any(), value(existing.endpoint), value(existing.gateway))
    }

    @Test
    fun `register on another server removes the old pusher and makes a new topic`() = runTest {
        val existing = aRegistration()
        val store = InMemoryBuiltInPushStore(chosenServerUrl = "https://ntfy.example.org", registrations = listOf(existing))
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher, unregisterPusherResult = unregisterPusher),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        unregisterPusher.assertions().isCalledOnce().with(any(), value(existing.endpoint), value(existing.gateway))
        val registration = store.getRegistration(aClientSecret)!!
        assertThat(registration.serverUrl).isEqualTo("https://ntfy.example.org")
        assertThat(registration.topic).isNotEqualTo(existing.topic)
        registerPusher.assertions().isCalledOnce()
            .with(any(), value("https://ntfy.example.org/${registration.topic}?up=1"), value("https://ntfy.example.org/_matrix/push/v1/notify"))
    }

    @Test
    fun `register when the gateway can't be asked uses the server's own gateway, or the one used before`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            gatewayResolver = FakeUnifiedPushGatewayResolver { UnifiedPushGatewayResolverResult.Error("https://ntfy.sh/_matrix/push/v1/notify") },
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher),
        )
        registrar.register(FakeMatrixClient(), aClientSecret)
        registerPusher.assertions().isCalledOnce().with(any(), any(), value("https://ntfy.sh/_matrix/push/v1/notify"))
    }

    @Test
    fun `register when the server has no Matrix gateway uses the default gateway`() = runTest {
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            gatewayResolver = FakeUnifiedPushGatewayResolver { UnifiedPushGatewayResolverResult.NoMatrixGateway },
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher),
        )
        registrar.register(FakeMatrixClient(), aClientSecret)
        registerPusher.assertions().isCalledOnce()
            .with(any(), any(), value("https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify"))
    }

    @Test
    fun `register goes on if the push server is slow to confirm the subscription`() = runTest {
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            connection = FakeBuiltInPushConnection(awaitSubscribedResult = { _, _ -> false }),
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        registerPusher.assertions().isCalledOnce()
    }

    @Test
    fun `register failure keeps the subscription for the next attempt`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val registrar = createRegistrar(
            store = store,
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = { _, _, _ -> Result.failure(IllegalStateException("homeserver")) }),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isFailure).isTrue()
        val registration = store.getRegistration(aClientSecret)!!
        assertThat(registration.endpoint).isNull()
        assertThat(registration.gateway).isNull()
    }

    @Test
    fun `unregister removes the pusher, then the subscription`() = runTest {
        val existing = aRegistration()
        val store = InMemoryBuiltInPushStore(registrations = listOf(existing))
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(store = store, pusherSubscriber = FakePusherSubscriber(unregisterPusherResult = unregisterPusher))
        assertThat(registrar.unregister(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        unregisterPusher.assertions().isCalledOnce().with(any(), value(existing.endpoint), value(existing.gateway))
        assertThat(store.getRegistration(aClientSecret)).isNull()
    }

    @Test
    fun `unregister failure keeps the subscription`() = runTest {
        val store = InMemoryBuiltInPushStore(registrations = listOf(aRegistration()))
        val registrar = createRegistrar(
            store = store,
            pusherSubscriber = FakePusherSubscriber(unregisterPusherResult = { _, _, _ -> Result.failure(IllegalStateException("offline")) }),
        )
        assertThat(registrar.unregister(FakeMatrixClient(), aClientSecret).isFailure).isTrue()
        assertThat(store.getRegistration(aClientSecret)).isNotNull()
    }

    @Test
    fun `unregister without a subscription is a success`() = runTest {
        val registrar = createRegistrar()
        assertThat(registrar.unregister(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
    }

    @Test
    fun `register uses the push server the homeserver advertises, once it let the phone subscribe`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val subscriber = anOpeningSubscriber()
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            subscriber = subscriber,
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        val registration = store.getRegistration(aClientSecret)!!
        assertThat(registration.serverUrl).isEqualTo(AN_ADVERTISED_SERVER)
        assertThat(store.getAdvertisedServer(aClientSecret)).isEqualTo(AdvertisedPushServer(AN_ADVERTISED_SERVER))
        // The check subscribes to a topic of its own, not to the session's.
        val probe = subscriber.subscribed.single()
        assertThat(probe.serverUrl).isEqualTo(AN_ADVERTISED_SERVER)
        assertThat(probe.topics.single()).isNotEqualTo(registration.topic)
        registerPusher.assertions().isCalledOnce()
            .with(any(), value("$AN_ADVERTISED_SERVER/${registration.topic}?up=1"), value("$AN_ADVERTISED_SERVER/_matrix/push/v1/notify"))
    }

    @Test
    fun `register prefers the server the user picked, without asking the homeserver`() = runTest {
        val store = InMemoryBuiltInPushStore(chosenServerUrl = "https://push.example.net")
        val discovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) }
        val registrar = createRegistrar(store = store, serverDiscovery = discovery, pusherSubscriber = aPusherSubscriber())
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.serverUrl).isEqualTo("https://push.example.net")
        assertThat(discovery.findCount).isEqualTo(0)
    }

    @Test
    fun `register uses ntfy-sh when the advertised server refuses the subscription`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            subscriber = FakeNtfySubscriber(listOf({ failingFlow(NtfyHttpException(403, null)) })),
            pusherSubscriber = aPusherSubscriber(),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.serverUrl).isEqualTo("https://ntfy.sh")
        assertThat(store.getAdvertisedServer(aClientSecret)).isEqualTo(AdvertisedPushServer(AN_ADVERTISED_SERVER, lastFailureMillis = A_FAKE_TIMESTAMP))
    }

    @Test
    fun `register uses ntfy-sh when the advertised server can't be reached or has no Matrix gateway`() = runTest {
        val unreachable = InMemoryBuiltInPushStore()
        createRegistrar(
            store = unreachable,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            subscriber = FakeNtfySubscriber(listOf({ failingFlow(IOException("unreachable")) })),
            pusherSubscriber = aPusherSubscriber(),
        ).register(FakeMatrixClient(), aClientSecret)
        assertThat(unreachable.getRegistration(aClientSecret)?.serverUrl).isEqualTo("https://ntfy.sh")
        val noGateway = InMemoryBuiltInPushStore()
        val gatewayResolver = FakeUnifiedPushGatewayResolver { endpoint ->
            if (endpoint.startsWith(AN_ADVERTISED_SERVER)) {
                UnifiedPushGatewayResolverResult.NoMatrixGateway
            } else {
                UnifiedPushGatewayResolverResult.Success("https://ntfy.sh/_matrix/push/v1/notify")
            }
        }
        createRegistrar(
            store = noGateway,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            gatewayResolver = gatewayResolver,
            pusherSubscriber = aPusherSubscriber(),
        ).register(FakeMatrixClient(), aClientSecret)
        assertThat(noGateway.getRegistration(aClientSecret)?.serverUrl).isEqualTo("https://ntfy.sh")
        assertThat(noGateway.getAdvertisedServer(aClientSecret)?.isUnusable).isTrue()
    }

    @Test
    fun `register stays on ntfy-sh for a day while the homeserver advertises the server which could not be used`() = runTest {
        val existing = aRegistration()
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER, lastFailureMillis = A_FAILURE_TIME)),
            registrations = listOf(existing),
        )
        val subscriber = anOpeningSubscriber()
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            subscriber = subscriber,
            pusherSubscriber = aPusherSubscriber(unregisterPusher = unregisterPusher),
            systemClock = FakeSystemClock(A_FAILURE_TIME + 23.hours.inWholeMilliseconds),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.topic).isEqualTo(existing.topic)
        assertThat(store.getAdvertisedServer(aClientSecret)?.lastFailureMillis).isEqualTo(A_FAILURE_TIME)
        assertThat(subscriber.subscribed).isEmpty()
        unregisterPusher.assertions().isNeverCalled()
    }

    @Test
    fun `register tries the server which could not be used again after a day, and moves to it if it works`() = runTest {
        val existing = aRegistration()
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER, lastFailureMillis = A_FAILURE_TIME)),
            registrations = listOf(existing),
        )
        val subscriber = anOpeningSubscriber()
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            subscriber = subscriber,
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher, unregisterPusherResult = unregisterPusher),
            systemClock = FakeSystemClock(A_FAILURE_TIME + 24.hours.inWholeMilliseconds),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(subscriber.subscribed.single().serverUrl).isEqualTo(AN_ADVERTISED_SERVER)
        assertThat(store.getAdvertisedServer(aClientSecret)).isEqualTo(AdvertisedPushServer(AN_ADVERTISED_SERVER))
        val registration = store.getRegistration(aClientSecret)!!
        assertThat(registration.serverUrl).isEqualTo(AN_ADVERTISED_SERVER)
        unregisterPusher.assertions().isCalledOnce().with(any(), value(existing.endpoint), value(existing.gateway))
        registerPusher.assertions().isCalledOnce()
            .with(any(), value("$AN_ADVERTISED_SERVER/${registration.topic}?up=1"), value("$AN_ADVERTISED_SERVER/_matrix/push/v1/notify"))
    }

    @Test
    fun `register keeps ntfy-sh when the server which could not be used still can't be, and waits another day`() = runTest {
        val existing = aRegistration()
        val now = A_FAILURE_TIME + 30.hours.inWholeMilliseconds
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER, lastFailureMillis = A_FAILURE_TIME)),
            registrations = listOf(existing),
        )
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            subscriber = FakeNtfySubscriber(listOf({ failingFlow(NtfyHttpException(403, null)) })),
            pusherSubscriber = aPusherSubscriber(unregisterPusher = unregisterPusher),
            systemClock = FakeSystemClock(now),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.topic).isEqualTo(existing.topic)
        assertThat(store.getAdvertisedServer(aClientSecret)).isEqualTo(AdvertisedPushServer(AN_ADVERTISED_SERVER, lastFailureMillis = now))
        unregisterPusher.assertions().isNeverCalled()
    }

    @Test
    fun `register tries the server again when the phone's clock is before the failure`() = runTest {
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER, lastFailureMillis = A_FAILURE_TIME)),
            registrations = listOf(aRegistration()),
        )
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            systemClock = FakeSystemClock(A_FAILURE_TIME - 1.hours.inWholeMilliseconds),
            pusherSubscriber = aPusherSubscriber(),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.serverUrl).isEqualTo(AN_ADVERTISED_SERVER)
    }

    @Test
    fun `register keeps a subscription on the advertised server through outages`() = runTest {
        val existing = anAdvertisedRegistration()
        listOf(ConnectionEnd.NetworkError, ConnectionEnd.Closed, ConnectionEnd.HttpError(503, null), ConnectionEnd.HttpError(429, 60.seconds)).forEach { end ->
            val store = InMemoryBuiltInPushStore(
                advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER)),
                registrations = listOf(existing),
            )
            val subscriber = anOpeningSubscriber()
            val registrar = createRegistrar(
                store = store,
                connection = FakeBuiltInPushConnection(initialState = aStateOfTheAdvertisedServer(end)),
                serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
                subscriber = subscriber,
                pusherSubscriber = aPusherSubscriber(),
            )
            assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
            assertThat(store.getRegistration(aClientSecret)?.topic).isEqualTo(existing.topic)
            assertThat(store.getAdvertisedServer(aClientSecret)?.isUnusable).isFalse()
            // Not checked again: it is in use.
            assertThat(subscriber.subscribed).isEmpty()
        }
    }

    @Test
    fun `register leaves an advertised server which refuses the subscription, for ntfy-sh`() = runTest {
        val existing = anAdvertisedRegistration()
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER)),
            registrations = listOf(existing),
        )
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            connection = FakeBuiltInPushConnection(initialState = aStateOfTheAdvertisedServer(ConnectionEnd.HttpError(401, null))),
            serverDiscovery = FakePushServerDiscovery { Result.success(AN_ADVERTISED_SERVER) },
            pusherSubscriber = aPusherSubscriber(unregisterPusher = unregisterPusher),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.serverUrl).isEqualTo("https://ntfy.sh")
        assertThat(store.getAdvertisedServer(aClientSecret)?.isUnusable).isTrue()
        unregisterPusher.assertions().isCalledOnce().with(any(), value(existing.endpoint), value(existing.gateway))
    }

    @Test
    fun `register moves the subscription when the homeserver advertises another server`() = runTest {
        val existing = anAdvertisedRegistration()
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER)),
            registrations = listOf(existing),
        )
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registerPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success("https://push.example.org") },
            pusherSubscriber = FakePusherSubscriber(registerPusherResult = registerPusher, unregisterPusherResult = unregisterPusher),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        unregisterPusher.assertions().isCalledOnce().with(any(), value(existing.endpoint), value(existing.gateway))
        val registration = store.getRegistration(aClientSecret)!!
        assertThat(registration.serverUrl).isEqualTo("https://push.example.org")
        assertThat(registration.topic).isNotEqualTo(existing.topic)
        registerPusher.assertions().isCalledOnce()
            .with(any(), value("https://push.example.org/${registration.topic}?up=1"), value("https://push.example.org/_matrix/push/v1/notify"))
    }

    @Test
    fun `register tries a newly advertised server even after the previous one could not be used`() = runTest {
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER, lastFailureMillis = A_FAILURE_TIME)),
            registrations = listOf(aRegistration()),
        )
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success("https://push.example.org") },
            pusherSubscriber = aPusherSubscriber(),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.serverUrl).isEqualTo("https://push.example.org")
        assertThat(store.getAdvertisedServer(aClientSecret)).isEqualTo(AdvertisedPushServer("https://push.example.org"))
    }

    @Test
    fun `register moves to ntfy-sh when the homeserver no longer advertises a server`() = runTest {
        val existing = anAdvertisedRegistration()
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER)),
            registrations = listOf(existing),
        )
        val unregisterPusher = lambdaRecorder<MatrixClient, String, String, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.success(null) },
            pusherSubscriber = aPusherSubscriber(unregisterPusher = unregisterPusher),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.serverUrl).isEqualTo("https://ntfy.sh")
        assertThat(store.getAdvertisedServer(aClientSecret)).isNull()
        unregisterPusher.assertions().isCalledOnce()
    }

    @Test
    fun `register keeps what the homeserver advertised when its well-known can't be read`() = runTest {
        val existing = anAdvertisedRegistration()
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER)),
            registrations = listOf(existing),
        )
        val registrar = createRegistrar(
            store = store,
            serverDiscovery = FakePushServerDiscovery { Result.failure(IOException("offline")) },
            pusherSubscriber = aPusherSubscriber(),
        )
        assertThat(registrar.register(FakeMatrixClient(), aClientSecret).isSuccess).isTrue()
        assertThat(store.getRegistration(aClientSecret)?.topic).isEqualTo(existing.topic)
        assertThat(store.getAdvertisedServer(aClientSecret)).isEqualTo(AdvertisedPushServer(AN_ADVERTISED_SERVER))
    }

    @Test
    fun `cleanup forgets the subscription and what the homeserver advertised`() = runTest {
        val store = InMemoryBuiltInPushStore(
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer(AN_ADVERTISED_SERVER)),
            registrations = listOf(anAdvertisedRegistration()),
        )
        createRegistrar(store = store).cleanup(aClientSecret)
        assertThat(store.getRegistration(aClientSecret)).isNull()
        assertThat(store.getAdvertisedServer(aClientSecret)).isNull()
    }

    @Test
    fun `checkServer accepts an ntfy server and normalises its address`() = runTest {
        val resolver = FakeUnifiedPushGatewayResolver()
        val registrar = createRegistrar(gatewayResolver = resolver)
        assertThat(registrar.checkServer("ntfy.example.org/").getOrNull()).isEqualTo("https://ntfy.example.org")
        assertThat(resolver.endpoints.single()).startsWith("https://ntfy.example.org/up")
    }

    @Test
    fun `checkServer rejects an invalid address or a server without a Matrix gateway`() = runTest {
        val invalid = createRegistrar().checkServer("not an address").exceptionOrNull()
        assertThat((invalid as InvalidPushServerException).isInvalidUrl).isTrue()
        val noGateway = createRegistrar(gatewayResolver = FakeUnifiedPushGatewayResolver { UnifiedPushGatewayResolverResult.NoMatrixGateway })
            .checkServer("https://example.org")
            .exceptionOrNull()
        assertThat((noGateway as InvalidPushServerException).isInvalidUrl).isFalse()
        val unreachable = createRegistrar(gatewayResolver = FakeUnifiedPushGatewayResolver { UnifiedPushGatewayResolverResult.Error(it) })
            .checkServer("https://example.org")
            .exceptionOrNull()
        assertThat((unreachable as InvalidPushServerException).isInvalidUrl).isFalse()
    }

    @Test
    fun `checkServer rejects a server which wants an account to subscribe`() = runTest {
        val registrar = createRegistrar(subscriber = FakeNtfySubscriber(listOf({ failingFlow(NtfyHttpException(403, null)) })))
        val refused = registrar.checkServer("https://ntfy.example.org").exceptionOrNull()
        assertThat((refused as InvalidPushServerException).isInvalidUrl).isFalse()
    }

    private fun aRegistration() = BuiltInPushRegistration(
        clientSecret = aClientSecret,
        serverUrl = "https://ntfy.sh",
        topic = "upAbCdEf123456",
        endpoint = "https://ntfy.sh/upAbCdEf123456?up=1",
        gateway = "https://ntfy.sh/_matrix/push/v1/notify",
        createdAtSeconds = 1_765_000_000,
    )

    private fun anAdvertisedRegistration() = BuiltInPushRegistration(
        clientSecret = aClientSecret,
        serverUrl = AN_ADVERTISED_SERVER,
        topic = "upZyXwVu654321",
        endpoint = "$AN_ADVERTISED_SERVER/upZyXwVu654321?up=1",
        gateway = "$AN_ADVERTISED_SERVER/_matrix/push/v1/notify",
        createdAtSeconds = 1_765_000_000,
    )

    private fun aStateOfTheAdvertisedServer(end: ConnectionEnd) = BuiltInPushConnectionState.Running(
        servers = mapOf(AN_ADVERTISED_SERVER to ServerConnectionState.WaitingToReconnect(end, retryIn = 10.minutes)),
    )

    private fun aPusherSubscriber(
        unregisterPusher: (MatrixClient, String, String) -> Result<Unit> = { _, _, _ -> Result.success(Unit) },
    ) = FakePusherSubscriber(registerPusherResult = { _, _, _ -> Result.success(Unit) }, unregisterPusherResult = unregisterPusher)

    private fun anOpeningSubscriber() = FakeNtfySubscriber(listOf({ flowOf(NtfyEvent.Open(topics = emptyList())) }))

    private fun failingFlow(error: Exception): Flow<NtfyEvent> = flow { throw error }

    private fun createRegistrar(
        store: BuiltInPushStore = InMemoryBuiltInPushStore(),
        connection: FakeBuiltInPushConnection = FakeBuiltInPushConnection(),
        serviceStarter: FakeBuiltInPushServiceStarter = FakeBuiltInPushServiceStarter(),
        pusherSubscriber: FakePusherSubscriber = FakePusherSubscriber(),
        gatewayResolver: FakeUnifiedPushGatewayResolver = FakeUnifiedPushGatewayResolver(),
        serverDiscovery: FakePushServerDiscovery = FakePushServerDiscovery(),
        subscriber: FakeNtfySubscriber = anOpeningSubscriber(),
        systemClock: FakeSystemClock = FakeSystemClock(),
    ) = DefaultBuiltInPushRegistrar(
        store = store,
        connection = connection,
        serviceStarter = serviceStarter,
        pusherSubscriber = pusherSubscriber,
        gatewayResolver = gatewayResolver,
        defaultPushGatewayHttpUrlProvider = FakeDefaultPushGatewayHttpUrlProvider(),
        systemClock = systemClock,
        serverDiscovery = serverDiscovery,
        subscriber = subscriber,
    )

    private companion object {
        const val AN_ADVERTISED_SERVER = "https://ntfy.example.org"
        const val A_FAILURE_TIME = 1_765_000_000_000L
    }
}
