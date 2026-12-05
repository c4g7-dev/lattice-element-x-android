/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.app.Notification
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.api.notifications.ReadElsewhereNotificationWatcher
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import io.element.android.libraries.push.impl.notifications.factories.NotificationCreator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

private val loggerTag = LoggerTag("ReadElsewhere", LoggerTag.NotificationLoggerTag)

/**
 * A notification posted less than this before a badge push was received may be for a message which arrived after the push was sent.
 */
private val RECENTLY_POSTED = 3.seconds

/**
 * A later event less than this newer than the notified one can't be told apart from an older one stamped by a server whose clock is ahead.
 */
private val CLOCK_SKEW_MARGIN = 2.seconds

/**
 * Lattice: dismisses the notifications of the chats read on another device.
 *
 * A notification is only dismissed when it is known to be read: when in doubt, it is kept.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<ReadElsewhereNotificationWatcher>())
class ReadElsewhereNotificationCleaner(
    // Lazy because the notification drawer depends on the MatrixClientProvider, which starts this watcher for each client it restores.
    private val notificationCleaner: Lazy<NotificationCleaner>,
    private val activeNotificationsProvider: ActiveNotificationsProvider,
) : ReadElsewhereNotificationWatcher {
    override fun watch(matrixClient: MatrixClient, coroutineScope: CoroutineScope) {
        coroutineScope.launch {
            matrixClient.syncService.syncState
                .map { it == SyncState.Running }
                .distinctUntilChanged()
                .collectLatest { isSyncing ->
                    if (isSyncing) {
                        runCatchingExceptions { sweepOnChanges(matrixClient) }
                            .onFailure { Timber.tag(loggerTag.value).e(it, "Failed to watch the notifications of ${matrixClient.sessionId}") }
                    }
                }
        }
    }

    /**
     * Dismisses the message notifications of the session, threads included, after a badge push told that nothing is unread anymore.
     * Missed calls are kept, and so are the notifications posted shortly before the push was received.
     *
     * @param sessionId the session the badge push is for.
     * @param receivedAt when the badge push was received, in milliseconds since the epoch.
     */
    fun dismissAllRead(sessionId: SessionId, receivedAt: Long) {
        val messagesNotificationId = NotificationIdProvider.getRoomMessagesNotificationId(sessionId)
        val latestPostTime = receivedAt - RECENTLY_POSTED.inWholeMilliseconds
        activeNotificationsProvider.getNotificationsForSession(sessionId)
            .filter { it.id == messagesNotificationId && !it.notification.isMissedCall() && it.postTime <= latestPostTime }
            .forEach { notification ->
                val roomId = notification.tag?.let(NotificationCreator::getMessageNotificationRoomId) ?: return@forEach
                val threadId = notification.threadIdIn(roomId)
                when {
                    notification.tag == roomId.value -> notificationCleaner.value.clearMessagesForRoom(sessionId, roomId)
                    threadId != null -> notificationCleaner.value.clearMessagesForThread(sessionId, roomId, threadId)
                    else -> return@forEach
                }
                Timber.tag(loggerTag.value).d("Nothing is unread for $sessionId, dismissed the notification ${notification.tag}")
            }
    }

    /**
     * Watches the rooms with a notification shown, sweeping them each time one of their summaries changes, and returns once none of them
     * has a notification left, at once if there is none.
     *
     * @param matrixClient the client of the session to watch.
     */
    suspend fun sweepOnChanges(matrixClient: MatrixClient) {
        var roomIds = sweepableNotifications(matrixClient.sessionId).mapTo(mutableSetOf()) { it.roomId }
        if (roomIds.isEmpty()) return
        Timber.tag(loggerTag.value).d("Watching ${roomIds.size} rooms with a notification for ${matrixClient.sessionId}")
        matrixClient.roomListService.allRooms.summaries
            .map { summaries -> summaries.filter { it.roomId in roomIds } }
            .distinctUntilChanged()
            .first { summaries ->
                sweep(matrixClient, summaries)
                roomIds = sweepableNotifications(matrixClient.sessionId).mapTo(mutableSetOf()) { it.roomId }
                roomIds.isEmpty()
            }
        Timber.tag(loggerTag.value).d("No notification left to watch for ${matrixClient.sessionId}")
    }

    /**
     * Dismisses the notification of each room which the SDK knows to be read and up to date.
     *
     * @param matrixClient the client of the session to sweep.
     */
    suspend fun sweep(matrixClient: MatrixClient) {
        sweep(matrixClient, matrixClient.roomListService.allRooms.summaries.replayCache.lastOrNull().orEmpty())
    }

    private suspend fun sweep(matrixClient: MatrixClient, summaries: List<RoomSummary>) {
        sweepableNotifications(matrixClient.sessionId)
            .filter { notification -> isReadElsewhere(matrixClient, notification, summaries) }
            .forEach { notification ->
                Timber.tag(loggerTag.value).d("${notification.roomId} was read elsewhere, dismissing its notification")
                notificationCleaner.value.clearMessagesForRoom(matrixClient.sessionId, notification.roomId)
            }
    }

    /**
     * Whether the room of the [notification] is known to be read: the SDK has received the newest event the notification shows, and has
     * nothing unread in the room.
     */
    private suspend fun isReadElsewhere(matrixClient: MatrixClient, notification: SweepableNotification, summaries: List<RoomSummary>): Boolean {
        val summary = summaries.find { it.roomId == notification.roomId } ?: return false
        if (!summary.latestEvent.isAtLeastAsNewAs(notification.newestEvent, ownServerName = matrixClient.sessionId.domainName)) return false
        // Read after the summary: the SDK updates the unread counts before the latest event, so these counts include that event.
        val roomInfo = matrixClient.getRoomInfo(notification.roomId).getOrNull() ?: return false
        return roomInfo.hasNothingUnread()
    }

    /**
     * The message notifications of the session which a sweep can dismiss.
     *
     * Thread notifications are left to a badge push with nothing unread, since the unread counts of the SDK may not cover threads.
     */
    private fun sweepableNotifications(sessionId: SessionId): List<SweepableNotification> {
        val messagesNotificationId = NotificationIdProvider.getRoomMessagesNotificationId(sessionId)
        return activeNotificationsProvider.getNotificationsForSession(sessionId).mapNotNull { notification ->
            val tag = notification.tag ?: return@mapNotNull null
            val roomId = NotificationCreator.getMessageNotificationRoomId(tag) ?: return@mapNotNull null
            if (notification.id != messagesNotificationId || tag != roomId.value || notification.notification.isMissedCall()) return@mapNotNull null
            val newestEvent = notification.notification.newestNotifiedEvent() ?: return@mapNotNull null
            SweepableNotification(roomId, newestEvent)
        }
    }

    private data class SweepableNotification(
        val roomId: RoomId,
        val newestEvent: NotifiedEvent,
    )
}

/**
 * The newest event of another user a message notification shows.
 *
 * @property timestamp the timestamp of the event, set by the server of its sender.
 * @property senderId the sender of the event, null when the notification doesn't tell.
 */
internal data class NotifiedEvent(
    val timestamp: Long,
    val senderId: UserId?,
)

internal fun Notification.newestNotifiedEvent(): NotifiedEvent? {
    val messagingStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(this) ?: return null
    // A message without a person is a reply of the user from the notification, and one without an event id is a caption or an error.
    val newestMessage = messagingStyle.messages
        .filter { it.person != null && it.extras.getString(DefaultNotificationCreator.MESSAGE_EVENT_ID) != null }
        .maxByOrNull { it.timestamp }
        ?: return null
    // The notifications posted before the sender was stored have it as the key of the person, except for mentions and replies.
    val senderId = newestMessage.extras.getString(DefaultNotificationCreator.MESSAGE_SENDER_ID) ?: newestMessage.person?.key
    return NotifiedEvent(
        timestamp = newestMessage.timestamp,
        senderId = senderId?.takeIf(MatrixPatterns::isUserId)?.let(::UserId),
    )
}

/**
 * Whether the SDK has seen the [notifiedEvent]. The SDK gives no id for the latest event of a room, so the timestamps are compared, and
 * when they are too close to tell, for instance because of a clock skew between servers, it hasn't.
 *
 * @param notifiedEvent the newest event the notification shows.
 * @param ownServerName the server of the user.
 */
internal fun LatestEventValue.isAtLeastAsNewAs(notifiedEvent: NotifiedEvent, ownServerName: String?): Boolean {
    // A local event is still being sent from this device: nothing tells what the room has received.
    if (this !is LatestEventValue.Remote) return false
    val difference = timestamp - notifiedEvent.timestamp
    return when {
        // The SDK hasn't received the notified event yet.
        difference < 0 -> false
        // Most likely the notified event itself, if it comes from the same sender. Trusted only for a sender on the server of the user,
        // whose clock stamped both events.
        difference == 0L -> notifiedEvent.senderId != null && senderId == notifiedEvent.senderId && notifiedEvent.senderId.domainName == ownServerName
        difference < CLOCK_SKEW_MARGIN.inWholeMilliseconds -> false
        else -> true
    }
}

internal fun RoomInfo.hasNothingUnread(): Boolean {
    return numUnreadNotifications == 0L && numUnreadMentions == 0L && numUnreadMessages == 0L && !isMarkedUnread
}

private fun Notification.isMissedCall() = category == NotificationCompat.CATEGORY_MISSED_CALL

private fun StatusBarNotification.threadIdIn(roomId: RoomId): ThreadId? {
    val threadId = tag.removePrefix(roomId.value).drop(1).takeIf(MatrixPatterns::isThreadId)?.let(::ThreadId) ?: return null
    return threadId.takeIf { NotificationCreator.messageTag(roomId, it) == tag }
}
