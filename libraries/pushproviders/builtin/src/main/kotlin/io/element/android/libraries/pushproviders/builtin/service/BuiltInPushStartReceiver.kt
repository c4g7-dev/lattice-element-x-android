/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.bindings

@ContributesTo(AppScope::class)
interface BuiltInPushStartReceiverBindings {
    fun inject(receiver: BuiltInPushStartReceiver)
}

/**
 * Lattice: opens the built-in push connection again after the phone restarted or the app was updated, which are moments when
 * Android lets the app start its foreground service from the background.
 */
class BuiltInPushStartReceiver : BroadcastReceiver() {
    @Inject lateinit var serviceStarter: BuiltInPushServiceStarter

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        context.bindings<BuiltInPushStartReceiverBindings>().inject(this)
        serviceStarter.ensureRunning()
    }
}
