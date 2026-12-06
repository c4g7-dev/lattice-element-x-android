/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.bindings
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.utils.CommonDrawables
import io.element.android.libraries.pushproviders.builtin.BuiltInPushStore
import io.element.android.libraries.pushproviders.builtin.R
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnectionState
import io.element.android.libraries.pushproviders.builtin.connection.builtInPushLoggerTag
import io.element.android.libraries.pushproviders.builtin.connection.isConnected
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

@ContributesTo(AppScope::class)
interface BuiltInPushServiceBindings {
    fun inject(service: BuiltInPushService)
}

/**
 * Lattice: keeps the app running while the built-in push connection is in use, so the subscription to the push server stays
 * open, also when the phone sleeps. It shows a quiet notification, as Android requires, in a channel of its own the user can hide.
 */
class BuiltInPushService : Service() {
    @Inject lateinit var connection: BuiltInPushConnection
    @Inject lateinit var store: BuiltInPushStore

    private val serviceScope = MainScope()
    private var isInForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        bindings<BuiltInPushServiceBindings>().inject(this)
        createNotificationChannel(this)
        // As soon as possible: Android stops the app if a foreground service doesn't show its notification in time.
        startInForeground(connection.state.value)
        if (!isInForeground) return
        connection.start()
        serviceScope.launch {
            connection.state.collect { state -> showNotification(state) }
        }
        serviceScope.launch {
            // No session uses the built-in connection any more.
            store.registrationsFlow.map { it.isEmpty() }.first { it }
            Timber.tag(builtInPushLoggerTag.value).i("No subscription left, stopping")
            stop()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isInForeground) {
            stopSelf()
            return START_NOT_STICKY
        }
        // Each start asks for the notification again.
        startInForeground(connection.state.value)
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(state: BuiltInPushConnectionState) {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        runCatchingExceptions {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(state), serviceType)
        }
            .onSuccess { isInForeground = true }
            .onFailure {
                // For instance when the app is in the background and Android doesn't allow it to start such a service now.
                Timber.tag(builtInPushLoggerTag.value).w(it, "Cannot run in the foreground")
                if (!isInForeground) stopSelf()
            }
    }

    // Without the permission, Android hides this notification, as it hides the one of the foreground service.
    @SuppressLint("MissingPermission")
    private fun showNotification(state: BuiltInPushConnectionState) {
        runCatchingExceptions {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun stop() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        isInForeground = false
        stopSelf()
    }

    private fun buildNotification(state: BuiltInPushConnectionState) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(CommonDrawables.ic_notification)
        .setContentTitle(getString(titleFor(state)))
        .setContentText(getString(R.string.lattice_builtin_push_notification_hint))
        .setContentIntent(hideNotificationIntent())
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setShowWhen(false)
        .setSilent(true)
        .build()

    private fun titleFor(state: BuiltInPushConnectionState) = when {
        state.isConnected() -> R.string.lattice_builtin_push_notification_connected
        state is BuiltInPushConnectionState.WaitingForNetwork -> R.string.lattice_builtin_push_notification_waiting_for_network
        else -> R.string.lattice_builtin_push_notification_connecting
    }

    /** Tapping the notification opens the settings of its channel, where it can be turned off. */
    private fun hideNotificationIntent(): PendingIntent? {
        val intent = connectionChannelSettingsIntent(this) ?: return null
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        private const val NOTIFICATION_ID = 1002
        internal const val CHANNEL_ID = "lattice_push_connection"

        internal fun createNotificationChannel(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName(context.getString(R.string.lattice_builtin_push_channel_name))
                    .setDescription(context.getString(R.string.lattice_builtin_push_channel_description))
                    .setShowBadge(false)
                    .setVibrationEnabled(false)
                    .setLightsEnabled(false)
                    .setSound(null, null)
                    .build()
            )
        }
    }
}
