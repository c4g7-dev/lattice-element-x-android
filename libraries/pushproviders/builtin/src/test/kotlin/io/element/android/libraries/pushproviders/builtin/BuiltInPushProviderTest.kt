/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.pushproviders.api.Config
import io.element.android.libraries.pushproviders.api.InvalidPushServerException
import io.element.android.libraries.pushproviders.api.PushServer
import io.element.android.libraries.pushproviders.api.PushServerSource
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BuiltInPushProviderTest {
    private val aClientSecret = "aClientSecret"

    @Test
    fun `the provider comes after UnifiedPush and has one distributor, always available`() {
        val provider = createProvider()
        assertThat(provider.name).isEqualTo("Lattice")
        assertThat(provider.index).isEqualTo(2)
        assertThat(provider.supportMultipleDistributors).isFalse()
        val distributor = provider.getDistributors().single()
        assertThat(distributor.value).isEqualTo("io.lattice.builtin")
        // The same for every session, whatever its server: the settings show that.
        assertThat(distributor.name).doesNotContain("ntfy.sh")
        assertThat(provider.canRotateToken()).isFalse()
    }

    @Test
    fun `registerWith registers, then stores the distributor`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val register = lambdaRecorder<MatrixClient, String, Result<Unit>> { _, _ -> Result.success(Unit) }
        val provider = createProvider(store = store, registrar = FakeBuiltInPushRegistrar(registerResult = register))
        assertThat(provider.getCurrentDistributor(A_SESSION_ID)).isNull()
        val result = provider.registerWith(FakeMatrixClient(), provider.getDistributors().single())
        assertThat(result.isSuccess).isTrue()
        register.assertions().isCalledOnce().with(any(), value(aClientSecret))
        assertThat(provider.getCurrentDistributorValue(A_SESSION_ID)).isEqualTo("io.lattice.builtin")
        assertThat(provider.getCurrentDistributor(A_SESSION_ID)).isEqualTo(provider.getDistributors().single())
    }

    @Test
    fun `unregister removes the subscription and the distributor`() = runTest {
        val store = InMemoryBuiltInPushStore()
        store.setDistributorValue(A_SESSION_ID, "io.lattice.builtin")
        val unregister = lambdaRecorder<MatrixClient, String, Result<Unit>> { _, _ -> Result.success(Unit) }
        val provider = createProvider(store = store, registrar = FakeBuiltInPushRegistrar(unregisterResult = unregister))
        assertThat(provider.unregister(FakeMatrixClient()).isSuccess).isTrue()
        unregister.assertions().isCalledOnce().with(any(), value(aClientSecret))
        assertThat(provider.getCurrentDistributor(A_SESSION_ID)).isNull()
    }

    @Test
    fun `onSessionDeleted cleans up`() = runTest {
        val cleanup = lambdaRecorder<String, Unit> { }
        val provider = createProvider(registrar = FakeBuiltInPushRegistrar(cleanupLambda = cleanup))
        provider.onSessionDeleted(A_SESSION_ID)
        cleanup.assertions().isCalledOnce().with(value(aClientSecret))
    }

    @Test
    fun `getPushConfig once the homeserver accepted the pusher`() = runTest {
        val store = InMemoryBuiltInPushStore(
            registrations = listOf(BuiltInPushRegistration(clientSecret = aClientSecret, serverUrl = "https://ntfy.sh", topic = "upAbCdEf123456"))
        )
        val provider = createProvider(store = store)
        assertThat(provider.getPushConfig(A_SESSION_ID)).isNull()
        store.saveRegistration(
            store.getRegistration(aClientSecret)!!.copy(
                endpoint = "https://ntfy.sh/upAbCdEf123456?up=1",
                gateway = "https://ntfy.sh/_matrix/push/v1/notify",
            )
        )
        assertThat(provider.getPushConfig(A_SESSION_ID)).isEqualTo(
            Config(url = "https://ntfy.sh/_matrix/push/v1/notify", pushKey = "https://ntfy.sh/upAbCdEf123456?up=1")
        )
    }

    @Test
    fun `getServer tells where the server of the session comes from`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val provider = createProvider(store = store)
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://ntfy.sh", PushServerSource.Default))
        store.setAdvertisedServer(aClientSecret, AdvertisedPushServer("https://ntfy.example.org"))
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://ntfy.example.org", PushServerSource.Homeserver))
        store.setAdvertisedServer(aClientSecret, AdvertisedPushServer("https://ntfy.example.org", lastFailureMillis = 1_765_000_000_000))
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://ntfy.sh", PushServerSource.Default))
        store.setChosenServerUrl("https://push.example.net")
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://push.example.net", PushServerSource.User))
    }

    @Test
    fun `setServerUrl checks the server, stores it as picked by the user and registers again`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val register = lambdaRecorder<MatrixClient, String, Result<Unit>> { _, _ -> Result.success(Unit) }
        val provider = createProvider(
            store = store,
            registrar = FakeBuiltInPushRegistrar(
                registerResult = register,
                checkServerResult = { Result.success("https://ntfy.example.org") },
            ),
        )
        assertThat(provider.setServerUrl(FakeMatrixClient(), "ntfy.example.org").isSuccess).isTrue()
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://ntfy.example.org", PushServerSource.User))
        register.assertions().isCalledOnce()
        // Back to the automatic choice, which needs no check
        assertThat(provider.setServerUrl(FakeMatrixClient(), null).isSuccess).isTrue()
        assertThat(store.getChosenServerUrl()).isNull()
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://ntfy.sh", PushServerSource.Default))
        register.assertions().isCalledExactly(2)
    }

    @Test
    fun `setServerUrl to ntfy-sh picks it, even over the server of the homeserver`() = runTest {
        val store = InMemoryBuiltInPushStore(advertisedServers = mapOf(aClientSecret to AdvertisedPushServer("https://ntfy.example.org")))
        val provider = createProvider(
            store = store,
            registrar = FakeBuiltInPushRegistrar(
                registerResult = { _, _ -> Result.success(Unit) },
                checkServerResult = { Result.success("https://ntfy.sh") },
            ),
        )
        assertThat(provider.setServerUrl(FakeMatrixClient(), "ntfy.sh").isSuccess).isTrue()
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://ntfy.sh", PushServerSource.User))
    }

    @Test
    fun `setServerUrl back to the automatic choice checks the server of the homeserver again`() = runTest {
        val store = InMemoryBuiltInPushStore(
            chosenServerUrl = "https://push.example.net",
            advertisedServers = mapOf(aClientSecret to AdvertisedPushServer("https://ntfy.example.org", lastFailureMillis = 1_765_000_000_000)),
        )
        val register = lambdaRecorder<MatrixClient, String, Result<Unit>> { _, _ -> Result.success(Unit) }
        val provider = createProvider(store = store, registrar = FakeBuiltInPushRegistrar(registerResult = register))
        assertThat(provider.setServerUrl(FakeMatrixClient(), " ").isSuccess).isTrue()
        assertThat(store.getAdvertisedServer(aClientSecret)).isEqualTo(AdvertisedPushServer("https://ntfy.example.org"))
        assertThat(provider.getServer(A_SESSION_ID)).isEqualTo(PushServer("https://ntfy.example.org", PushServerSource.Homeserver))
        register.assertions().isCalledOnce()
    }

    @Test
    fun `setServerUrl to a server which can't be used changes nothing`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val provider = createProvider(
            store = store,
            registrar = FakeBuiltInPushRegistrar(checkServerResult = { Result.failure(InvalidPushServerException(isInvalidUrl = false)) }),
        )
        val result = provider.setServerUrl(FakeMatrixClient(), "https://example.org")
        assertThat(result.exceptionOrNull()).isInstanceOf(InvalidPushServerException::class.java)
        assertThat(store.getChosenServerUrl()).isNull()
    }

    @Test
    fun `setServerUrl to the server picked already does nothing`() = runTest {
        val provider = createProvider(
            store = InMemoryBuiltInPushStore(chosenServerUrl = "https://ntfy.example.org"),
            registrar = FakeBuiltInPushRegistrar(checkServerResult = { Result.success("https://ntfy.example.org") }),
        )
        assertThat(provider.setServerUrl(FakeMatrixClient(), "https://ntfy.example.org/").isSuccess).isTrue()
    }

    private fun createProvider(
        store: BuiltInPushStore = InMemoryBuiltInPushStore(),
        registrar: BuiltInPushRegistrar = FakeBuiltInPushRegistrar(),
    ) = BuiltInPushProvider(
        context = mockk(relaxed = true),
        store = store,
        registrar = registrar,
        pushClientSecret = FakePushClientSecret(getSecretForUserResult = { aClientSecret }),
        batteryOptimization = FakeBuiltInPushBatteryOptimization(),
        stringProvider = FakeStringProvider(),
    )
}
