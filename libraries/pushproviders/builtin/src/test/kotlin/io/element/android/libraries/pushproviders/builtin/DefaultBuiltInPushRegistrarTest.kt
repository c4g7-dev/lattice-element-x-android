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
import io.element.android.libraries.pushproviders.builtin.connection.FakeBuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.service.FakeBuiltInPushServiceStarter
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.test.runTest
import org.junit.Test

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
        val store = InMemoryBuiltInPushStore(serverUrl = "https://ntfy.example.org", registrations = listOf(existing))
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

    private fun aRegistration() = BuiltInPushRegistration(
        clientSecret = aClientSecret,
        serverUrl = "https://ntfy.sh",
        topic = "upAbCdEf123456",
        endpoint = "https://ntfy.sh/upAbCdEf123456?up=1",
        gateway = "https://ntfy.sh/_matrix/push/v1/notify",
        createdAtSeconds = 1_765_000_000,
    )

    private fun createRegistrar(
        store: BuiltInPushStore = InMemoryBuiltInPushStore(),
        connection: FakeBuiltInPushConnection = FakeBuiltInPushConnection(),
        serviceStarter: FakeBuiltInPushServiceStarter = FakeBuiltInPushServiceStarter(),
        pusherSubscriber: FakePusherSubscriber = FakePusherSubscriber(),
        gatewayResolver: FakeUnifiedPushGatewayResolver = FakeUnifiedPushGatewayResolver(),
    ) = DefaultBuiltInPushRegistrar(
        store = store,
        connection = connection,
        serviceStarter = serviceStarter,
        pusherSubscriber = pusherSubscriber,
        gatewayResolver = gatewayResolver,
        defaultPushGatewayHttpUrlProvider = FakeDefaultPushGatewayHttpUrlProvider(),
        systemClock = FakeSystemClock(),
    )
}
