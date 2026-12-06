/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.troubleshoot

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.test.FakePushService
import io.element.android.libraries.pushproviders.builtin.BuiltInPushConfig
import io.element.android.libraries.pushproviders.builtin.BuiltInPushRegistration
import io.element.android.libraries.pushproviders.builtin.InMemoryBuiltInPushStore
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnectionState
import io.element.android.libraries.pushproviders.builtin.connection.ConnectionEnd
import io.element.android.libraries.pushproviders.builtin.connection.FakeBuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.connection.ServerConnectionState
import io.element.android.libraries.pushproviders.builtin.service.FakeBuiltInPushServiceStarter
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTestState
import io.element.android.libraries.troubleshoot.api.test.TestFilterData
import io.element.android.libraries.troubleshoot.test.FakeNotificationTroubleshootNavigator
import io.element.android.libraries.troubleshoot.test.runAndTestState
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.tests.testutils.lambda.lambdaRecorder
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class BuiltInPushConnectionTestTest {
    private val registration = BuiltInPushRegistration(
        clientSecret = "aClientSecret",
        serverUrl = "https://ntfy.sh",
        topic = "upAbCdEf123456",
    )

    @Test
    fun `connected - success`() = runTest {
        val starter = FakeBuiltInPushServiceStarter()
        val sut = createTest(serviceStarter = starter)
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            val lastItem = awaitItem()
            assertThat(lastItem.status).isEqualTo(NotificationTroubleshootTestState.Status.Success)
            assertThat(lastItem.description).contains("ntfy.sh")
        }
        assertThat(starter.ensureRunningCount).isEqualTo(1)
    }

    @Test
    fun `not connected - failure, and the quick fix connects again`() = runTest {
        var isSubscribed = false
        val reconnectLambda = lambdaRecorder<Unit> { isSubscribed = true }
        val connection = FakeBuiltInPushConnection(
            initialState = BuiltInPushConnectionState.Running(
                mapOf("https://ntfy.sh" to ServerConnectionState.WaitingToReconnect(ConnectionEnd.HttpError(429, null), 5.minutes))
            ),
            awaitSubscribedResult = { _, _ -> isSubscribed },
            reconnectNowLambda = reconnectLambda,
        )
        val sut = createTest(connection = connection)
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            val failure = awaitItem()
            assertThat((failure.status as NotificationTroubleshootTestState.Status.Failure).hasQuickFix).isTrue()
            assertThat(failure.description).contains("429")
            backgroundScope.launch {
                sut.quickFix(this, FakeNotificationTroubleshootNavigator())
            }
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Success)
        }
        reconnectLambda.assertions().isCalledOnce()
    }

    @Test
    fun `no network - failure`() = runTest {
        val sut = createTest(
            connection = FakeBuiltInPushConnection(
                initialState = BuiltInPushConnectionState.WaitingForNetwork,
                awaitSubscribedResult = { _, _ -> false },
            ),
            stringProvider = FakeStringProvider(defaultResult = "no network"),
        )
        sut.runAndTestState {
            skipItems(2)
            val failure = awaitItem()
            assertThat(failure.status).isInstanceOf(NotificationTroubleshootTestState.Status.Failure::class.java)
        }
    }

    @Test
    fun `not subscribed - failure, and the quick fix registers the pusher`() = runTest {
        val store = InMemoryBuiltInPushStore()
        val ensurePusherLambda = lambdaRecorder<Result<Unit>> {
            store.saveRegistration(registration)
            Result.success(Unit)
        }
        val sut = createTest(store = store, pushService = FakePushService(ensurePusherIsRegisteredResult = ensurePusherLambda))
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Failure(hasQuickFix = true))
            backgroundScope.launch {
                sut.quickFix(this, FakeNotificationTroubleshootNavigator())
            }
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Success)
        }
        ensurePusherLambda.assertions().isCalledOnce()
    }

    @Test
    fun `isRelevant only for the built-in connection`() {
        val sut = createTest()
        assertThat(sut.isRelevant(TestFilterData(currentPushProviderName = BuiltInPushConfig.NAME))).isTrue()
        assertThat(sut.isRelevant(TestFilterData(currentPushProviderName = "UnifiedPush"))).isFalse()
    }

    private fun createTest(
        store: InMemoryBuiltInPushStore = InMemoryBuiltInPushStore(registrations = listOf(registration)),
        connection: FakeBuiltInPushConnection = FakeBuiltInPushConnection(),
        serviceStarter: FakeBuiltInPushServiceStarter = FakeBuiltInPushServiceStarter(),
        pushService: PushService = FakePushService(),
        stringProvider: FakeStringProvider = FakeStringProvider(),
    ) = BuiltInPushConnectionTest(
        matrixClient = FakeMatrixClient(),
        pushService = pushService,
        pushClientSecret = FakePushClientSecret(getSecretForUserResult = { "aClientSecret" }),
        store = store,
        connection = connection,
        serviceStarter = serviceStarter,
        stringProvider = stringProvider,
    )
}
