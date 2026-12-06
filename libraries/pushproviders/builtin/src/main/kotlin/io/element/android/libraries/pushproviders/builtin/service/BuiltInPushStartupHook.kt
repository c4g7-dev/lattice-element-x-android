/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.service

import android.app.Activity
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import io.element.android.features.enterprise.api.AppStartupHook

/**
 * Lattice: opens the built-in push connection when the app is opened, should Android have stopped it.
 */
@ContributesIntoSet(AppScope::class)
class BuiltInPushStartupHook(
    private val serviceStarter: BuiltInPushServiceStarter,
) : AppStartupHook {
    override suspend fun onAppStartup(activity: Activity) {
        serviceStarter.ensureRunning()
    }
}
