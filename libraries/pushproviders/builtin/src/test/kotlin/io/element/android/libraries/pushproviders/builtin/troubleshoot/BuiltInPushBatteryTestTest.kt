/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.troubleshoot

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.pushproviders.builtin.BuiltInPushConfig
import io.element.android.libraries.pushproviders.builtin.FakeBuiltInPushBatteryOptimization
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTestState
import io.element.android.libraries.troubleshoot.api.test.TestFilterData
import io.element.android.libraries.troubleshoot.test.FakeNotificationTroubleshootNavigator
import io.element.android.libraries.troubleshoot.test.runAndTestState
import io.element.android.services.toolbox.test.strings.FakeStringProvider
import io.element.android.tests.testutils.lambda.lambdaRecorder
import kotlinx.coroutines.test.runTest
import org.junit.Test

class BuiltInPushBatteryTestTest {
    @Test
    fun `ignoring battery optimisations - success`() = runTest {
        val sut = BuiltInPushBatteryTest(
            batteryOptimization = FakeBuiltInPushBatteryOptimization(isIgnoringBatteryOptimizationsResult = true),
            stringProvider = FakeStringProvider(),
        )
        sut.runAndTestState {
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Idle(false))
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.InProgress)
            assertThat(awaitItem().status).isEqualTo(NotificationTroubleshootTestState.Status.Success)
        }
    }

    @Test
    fun `optimised - a failure which is not critical, and the quick fix asks the user`() = runTest {
        val requestLambda = lambdaRecorder<Boolean> { true }
        val sut = BuiltInPushBatteryTest(
            batteryOptimization = FakeBuiltInPushBatteryOptimization(isIgnoringBatteryOptimizationsResult = false, requestResult = requestLambda),
            stringProvider = FakeStringProvider(),
        )
        sut.runAndTestState {
            skipItems(2)
            val failure = awaitItem().status as NotificationTroubleshootTestState.Status.Failure
            assertThat(failure.hasQuickFix).isTrue()
            assertThat(failure.isCritical).isFalse()
            assertThat(failure.quickFixButtonString).isNotNull()
        }
        sut.quickFix(backgroundScope, FakeNotificationTroubleshootNavigator())
        requestLambda.assertions().isCalledOnce()
    }

    @Test
    fun `isRelevant only for the built-in connection`() {
        val sut = BuiltInPushBatteryTest(FakeBuiltInPushBatteryOptimization(), FakeStringProvider())
        assertThat(sut.isRelevant(TestFilterData(currentPushProviderName = BuiltInPushConfig.NAME))).isTrue()
        assertThat(sut.isRelevant(TestFilterData(currentPushProviderName = "UnifiedPush"))).isFalse()
    }
}
