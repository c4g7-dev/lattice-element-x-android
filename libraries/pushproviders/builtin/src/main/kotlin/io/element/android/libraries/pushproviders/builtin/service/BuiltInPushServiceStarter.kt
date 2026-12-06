/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.pushproviders.builtin.BuiltInPushStore
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.connection.builtInPushLoggerTag
import timber.log.Timber

interface BuiltInPushServiceStarter {
    /**
     * Opens the built-in push connection and its foreground service, if a session uses it. Android only lets the service start
     * while the app is on screen, at boot, after an update, or when the app may ignore battery optimisations: else the connection
     * lasts as long as the app's process, until the next of those.
     */
    fun ensureRunning()
}

@ContributesBinding(AppScope::class)
class DefaultBuiltInPushServiceStarter(
    @ApplicationContext private val context: Context,
    private val store: BuiltInPushStore,
    private val connection: BuiltInPushConnection,
) : BuiltInPushServiceStarter {
    override fun ensureRunning() {
        if (store.registrationsFlow.value.isEmpty()) return
        connection.start()
        runCatchingExceptions {
            ContextCompat.startForegroundService(context, Intent(context, BuiltInPushService::class.java))
        }.onFailure {
            Timber.tag(builtInPushLoggerTag.value).w(it, "Cannot start the foreground service now")
        }
    }
}
