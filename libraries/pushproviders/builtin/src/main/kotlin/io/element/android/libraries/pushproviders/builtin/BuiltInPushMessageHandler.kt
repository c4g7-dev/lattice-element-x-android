/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import android.content.Context
import android.os.PowerManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.push.api.push.FetchPushForegroundServiceManager
import io.element.android.libraries.pushproviders.api.PushHandler
import io.element.android.libraries.pushproviders.builtin.connection.NtfyEvent
import io.element.android.libraries.pushproviders.builtin.connection.builtInPushLoggerTag
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushParser
import timber.log.Timber

interface BuiltInPushMessageHandler {
    /**
     * Handles a push received from the server at [serverUrl].
     */
    suspend fun handle(serverUrl: String, message: NtfyEvent.Message)
}

/**
 * Hands the pushes to the same handler as the UnifiedPush receiver does: the push gateway sends the same content.
 */
@ContributesBinding(AppScope::class)
class DefaultBuiltInPushMessageHandler(
    @ApplicationContext private val context: Context,
    private val store: BuiltInPushStore,
    private val pushParser: UnifiedPushParser,
    private val pushHandler: PushHandler,
    private val fetchPushForegroundServiceManager: FetchPushForegroundServiceManager,
) : BuiltInPushMessageHandler {
    override suspend fun handle(serverUrl: String, message: NtfyEvent.Message) {
        val registration = store.getRegistrationForTopic(serverUrl, message.topic)
        if (registration == null) {
            Timber.tag(builtInPushLoggerTag.value).w("Push for a topic no session uses, ignoring it")
            return
        }
        // The phone may be asleep: keep it awake until the push is handed over, then the foreground service below takes over.
        acquireWakeLock()
        fetchPushForegroundServiceManager.start()
        val clientSecret = registration.clientSecret
        val providerInfo = "${BuiltInPushConfig.NAME} - $clientSecret"
        val pushData = pushParser.parse(message.body, clientSecret)
        // As the UnifiedPush receiver does: a push without an event can be a badge push, sent when a chat was read
        val badgePushData = if (pushData == null) pushParser.parseBadge(message.body, clientSecret) else null
        if (badgePushData != null) {
            pushHandler.handleBadge(
                badgePushData = badgePushData,
                providerInfo = providerInfo,
            )
            fetchPushForegroundServiceManager.stop()
        } else if (pushData == null) {
            Timber.tag(builtInPushLoggerTag.value).w("Invalid data received from the built-in push connection")
            pushHandler.handleInvalid(
                providerInfo = providerInfo,
                data = String(message.body),
            )
            fetchPushForegroundServiceManager.stop()
        } else {
            val handled = pushHandler.handle(
                pushData = pushData,
                providerInfo = providerInfo,
            )
            // If we failed to handle the push, we should stop the foreground service early to avoid keeping the device awake for too long.
            if (!handled) {
                fetchPushForegroundServiceManager.stop()
            }
        }
    }

    private fun acquireWakeLock() {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG)
            .apply { setReferenceCounted(false) }
            .acquire(WAKE_LOCK_TIMEOUT_MILLIS)
    }

    private companion object {
        const val WAKE_LOCK_TAG = "Lattice:BuiltInPush"
        const val WAKE_LOCK_TIMEOUT_MILLIS = 10_000L
    }
}
