/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.troubleshoot

import dev.zacsweers.metro.ContributesIntoSet
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.pushproviders.builtin.BuiltInPushBatteryOptimization
import io.element.android.libraries.pushproviders.builtin.BuiltInPushConfig
import io.element.android.libraries.pushproviders.builtin.R
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootNavigator
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTest
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTestDelegate
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTestState
import io.element.android.libraries.troubleshoot.api.test.TestFilterData
import io.element.android.services.toolbox.api.strings.StringProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * Lattice: suggests letting the app run in the background without restrictions, which keeps the built-in push connection open
 * on phones which stop apps in the background. Not required: notifications work without it on most phones.
 */
@ContributesIntoSet(SessionScope::class)
class BuiltInPushBatteryTest(
    private val batteryOptimization: BuiltInPushBatteryOptimization,
    private val stringProvider: StringProvider,
) : NotificationTroubleshootTest {
    override val order = 410
    private val delegate = NotificationTroubleshootTestDelegate(
        defaultName = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_battery_title),
        defaultDescription = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_battery_description),
        visibleWhenIdle = false,
        fakeDelay = NotificationTroubleshootTestDelegate.SHORT_DELAY,
    )
    override val state: StateFlow<NotificationTroubleshootTestState> = delegate.state

    override fun isRelevant(data: TestFilterData): Boolean {
        return data.currentPushProviderName == BuiltInPushConfig.NAME
    }

    override suspend fun run(coroutineScope: CoroutineScope) {
        delegate.start()
        if (batteryOptimization.isIgnoringBatteryOptimizations()) {
            delegate.updateState(
                description = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_battery_success),
                status = NotificationTroubleshootTestState.Status.Success,
            )
        } else {
            delegate.updateState(
                description = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_battery_failure),
                status = NotificationTroubleshootTestState.Status.Failure(
                    hasQuickFix = true,
                    isCritical = false,
                    quickFixButtonString = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_battery_quick_fix),
                ),
            )
        }
    }

    override suspend fun reset() = delegate.reset()

    override suspend fun quickFix(
        coroutineScope: CoroutineScope,
        navigator: NotificationTroubleshootNavigator,
    ) {
        batteryOptimization.requestIgnoringBatteryOptimizations()
    }
}
