/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.push

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.push.impl.notifications.DefaultReadElsewhereNotificationCleaner
import io.element.android.libraries.pushproviders.api.BadgePushData
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.services.appnavstate.api.AppForegroundStateService
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

private val loggerTag = LoggerTag("BadgePush", LoggerTag.PushLoggerTag)

/**
 * In the foreground the app syncs anyway: how long to wait for the read receipts after a badge push, as long as the background sync lasts.
 */
private val FOREGROUND_SWEEP_WINDOW = 10.seconds

/**
 * Lattice: handles a badge push, which the homeserver sends when the unread count of the user changed because they read a chat, maybe on
 * another device, by dismissing the notifications of the chats read elsewhere.
 */
fun interface OnBadgePushReceived {
    /**
     * Returns once the notifications are dismissed or kept.
     */
    suspend operator fun invoke(badgePushData: BadgePushData, providerInfo: String)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultOnBadgePushReceived(
    private val pushClientSecret: PushClientSecret,
    private val userPushStoreFactory: UserPushStoreFactory,
    private val matrixClientProvider: MatrixClientProvider,
    private val syncOnNotifiableEvent: SyncOnNotifiableEvent,
    private val appForegroundStateService: AppForegroundStateService,
    private val readElsewhereNotificationCleaner: DefaultReadElsewhereNotificationCleaner,
    private val systemClock: SystemClock,
) : OnBadgePushReceived {
    // One sync at a time, since they share the flag which keeps the sync service running.
    private val syncMutex = Mutex()

    override suspend fun invoke(badgePushData: BadgePushData, providerInfo: String) {
        val receivedAt = systemClock.epochMillis()
        val sessionId = pushClientSecret.getUserIdFromSecret(badgePushData.clientSecret)
        if (sessionId == null) {
            Timber.tag(loggerTag.value).w("Unable to get userId from client secret, ignoring the badge push from $providerInfo")
            return
        }
        if (!userPushStoreFactory.getOrCreate(sessionId).getNotificationEnabledForDevice().first()) {
            return
        }
        Timber.tag(loggerTag.value).d("Badge push for $sessionId from $providerInfo, unread: ${badgePushData.unread}")
        if (badgePushData.unread == 0) {
            readElsewhereNotificationCleaner.dismissAllRead(sessionId, receivedAt)
            return
        }

        // Something is still unread: sync, then dismiss the notifications of the rooms which the SDK knows to be read.
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return
        syncMutex.withLock {
            coroutineScope {
                val sweeping = launch { readElsewhereNotificationCleaner.sweepOnChanges(client) }
                val syncing = launch {
                    // This returns at once when the app is in the foreground, since it is syncing anyway.
                    syncOnNotifiableEvent.syncAfterBadgePush(sessionId)
                    if (appForegroundStateService.isInForeground.value) {
                        delay(FOREGROUND_SWEEP_WINDOW)
                    }
                }
                // Stop syncing once no notification is left to dismiss, and stop watching once the sync is over.
                sweeping.invokeOnCompletion { syncing.cancel() }
                syncing.invokeOnCompletion { sweeping.cancel() }
            }
            readElsewhereNotificationCleaner.sweep(client)
        }
    }
}
