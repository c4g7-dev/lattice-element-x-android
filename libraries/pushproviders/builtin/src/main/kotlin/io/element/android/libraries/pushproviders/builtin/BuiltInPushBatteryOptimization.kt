/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.services.toolbox.api.intent.ExternalIntentLauncher
import timber.log.Timber

/**
 * Lattice: whether Android lets the app run in the background without restrictions. Some phones, Xiaomi ones among them, stop
 * apps in the background otherwise, and with them the built-in push connection.
 */
interface BuiltInPushBatteryOptimization {
    fun isIgnoringBatteryOptimizations(): Boolean

    /** @return false if no system screen could be opened. */
    fun requestIgnoringBatteryOptimizations(): Boolean
}

@ContributesBinding(AppScope::class)
class AndroidBuiltInPushBatteryOptimization(
    @ApplicationContext private val context: Context,
    private val externalIntentLauncher: ExternalIntentLauncher,
) : BuiltInPushBatteryOptimization {
    override fun isIgnoringBatteryOptimizations(): Boolean {
        return context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) == true
    }

    // The app keeps a connection the user chose for notifications, which is what this permission is for.
    @SuppressLint("BatteryLife")
    override fun requestIgnoringBatteryOptimizations(): Boolean {
        return launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())) ||
            launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun launch(intent: Intent): Boolean {
        return try {
            externalIntentLauncher.launch(intent)
            true
        } catch (exception: ActivityNotFoundException) {
            Timber.w(exception, "Cannot open ${intent.action}")
            false
        }
    }
}
