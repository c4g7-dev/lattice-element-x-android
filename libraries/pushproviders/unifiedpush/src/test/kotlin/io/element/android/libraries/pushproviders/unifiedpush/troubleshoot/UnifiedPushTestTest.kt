/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.unifiedpush.troubleshoot

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.test.FakePushService
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.PushProvider
import io.element.android.libraries.pushproviders.test.FakePushProvider
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushConfig
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushDistributorProvider
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTestState
import io.element.android.libraries.troubleshoot.api.test.TestFilterData
import io.element.android.libraries.troubleshoot.test.FakeNotificationTroubleshootNavigator
import io.element.android.libraries.troubleshoot.test.runAndTestState
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test

class UnifiedPushTestTest {
    private val unifiedPushProvider = FakePushProvider(index = 1, name = UnifiedPushConfig.NAME, distributors = emptyList())

    @Test
    fun `test UnifiedPushTest success`() = runTest {
        val sut = createUnifiedPushTest(
            unifiedPushDistributorProvider = FakeUnifiedPushDistributorProvider(
                getDistributorsResult = listOf(
                    Distributor("value", "Name"),
                )
            ),
        )
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            val lastItem = awaitItem()
            assertThat(lastItem.status).isEqualTo(NotificationTroubleshootTestState.Status.Success)
        }
    }

    @Test
    fun `test UnifiedPushTest error`() = runTest {
        val providers = FakeUnifiedPushDistributorProvider()
        val sut = createUnifiedPushTest(
            unifiedPushDistributorProvider = providers,
            openDistributorWebPageAction = FakeOpenDistributorWebPageAction(
                executeAction = {
                    providers.setDistributorsResult(
                        listOf(
                            Distributor("value", "Name"),
                        )
                    )
                }
            ),
        )
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            val lastItem = awaitItem()
            assertThat(lastItem.status).isEqualTo(NotificationTroubleshootTestState.Status.Failure(hasQuickFix = true))
            // Quick fix
            backgroundScope.launch {
                sut.quickFix(this, FakeNotificationTroubleshootNavigator())
                sut.run(this)
            }
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Success)
        }
    }

    @Test
    fun `test UnifiedPushTest error and reset`() = runTest {
        val providers = FakeUnifiedPushDistributorProvider()
        val sut = createUnifiedPushTest(
            unifiedPushDistributorProvider = providers,
            openDistributorWebPageAction = FakeOpenDistributorWebPageAction(
                executeAction = {
                    providers.setDistributorsResult(
                        listOf(
                            Distributor("value", "Name"),
                        )
                    )
                }
            ),
        )
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            val lastItem = awaitItem()
            assertThat(lastItem.status).isEqualTo(NotificationTroubleshootTestState.Status.Failure(hasQuickFix = true))
            sut.reset()
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
        }
    }

    @Test
    fun `test UnifiedPushTest error - Lattice - quick fix switches to the built-in connection`() = runTest {
        val builtInDistributor = Distributor("io.lattice.builtin", "Built-in connection via ntfy.sh")
        val builtInProvider = FakePushProvider(index = 2, name = "Lattice", distributors = listOf(builtInDistributor))
        val registerWithLambda = lambdaRecorder<MatrixClient, PushProvider, Distributor, Result<Unit>> { _, _, _ -> Result.success(Unit) }
        val openWebPageLambda = lambdaRecorder<Unit> { }
        val sut = createUnifiedPushTest(
            openDistributorWebPageAction = FakeOpenDistributorWebPageAction(executeAction = openWebPageLambda),
            pushService = FakePushService(
                availablePushProviders = listOf(unifiedPushProvider, builtInProvider),
                currentPushProvider = { unifiedPushProvider },
                registerWithLambda = registerWithLambda,
            ),
        )
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            val failure = awaitItem().status as NotificationTroubleshootTestState.Status.Failure
            assertThat(failure.hasQuickFix).isTrue()
            assertThat(failure.quickFixButtonString).isNotNull()
            backgroundScope.launch {
                sut.quickFix(this, FakeNotificationTroubleshootNavigator())
            }
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Success)
        }
        registerWithLambda.assertions().isCalledOnce().with(any(), value(builtInProvider), value(builtInDistributor))
        openWebPageLambda.assertions().isNeverCalled()
    }

    @Test
    fun `test isRelevant`() {
        val sut = createUnifiedPushTest()
        assertThat(sut.isRelevant(TestFilterData(currentPushProviderName = UnifiedPushConfig.NAME))).isTrue()
        assertThat(sut.isRelevant(TestFilterData(currentPushProviderName = "other"))).isFalse()
    }

    private fun createUnifiedPushTest(
        unifiedPushDistributorProvider: UnifiedPushDistributorProvider = FakeUnifiedPushDistributorProvider(),
        openDistributorWebPageAction: OpenDistributorWebPageAction = FakeOpenDistributorWebPageAction(),
        pushService: PushService = FakePushService(
            availablePushProviders = listOf(unifiedPushProvider),
            currentPushProvider = { unifiedPushProvider },
        ),
    ) = UnifiedPushTest(
        unifiedPushDistributorProvider = unifiedPushDistributorProvider,
        openDistributorWebPageAction = openDistributorWebPageAction,
        stringProvider = FakeStringProvider(),
        pushService = pushService,
        matrixClient = FakeMatrixClient(),
    )
}
