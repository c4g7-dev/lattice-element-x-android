/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aLocalLatestEvent
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.matrix.test.sync.FakeSyncService
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.push.impl.notifications.factories.DefaultNotificationCreator
import io.element.android.libraries.push.impl.notifications.factories.NotificationCreator
import io.element.android.libraries.push.impl.notifications.fake.FakeActiveNotificationsProvider
import io.element.android.libraries.push.test.notifications.FakeNotificationCleaner
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The newest event shown in the notifications built by [aMessageStatusBarNotification]. */
internal const val A_NOTIFIED_TIMESTAMP = 1_000_000L

/** A sender on the server of [A_SESSION_ID]. */
internal val A_LOCAL_SENDER = A_USER_ID_2

/** A sender on another server. */
internal val A_REMOTE_SENDER = UserId("@carol:remote.org")

class DefaultReadElsewhereNotificationCleanerTest : RobolectricTest() {
    @Test
    fun `the room is not up to date when its latest event is older than the notified one`() {
        assertThat(aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP - 1).isAtLeastAsNewAs(aNotifiedEvent())).isFalse()
    }

    @Test
    fun `the room is up to date when its latest event has the timestamp and the sender of the notified one`() {
        val latestEvent = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP, senderId = A_LOCAL_SENDER)
        assertThat(latestEvent.isAtLeastAsNewAs(aNotifiedEvent(senderId = A_LOCAL_SENDER))).isTrue()
    }

    @Test
    fun `the room is up to date when its latest event has the timestamp and the sender of the notified one, from another server`() {
        val latestEvent = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP, senderId = A_REMOTE_SENDER)
        assertThat(latestEvent.isAtLeastAsNewAs(aNotifiedEvent(senderId = A_REMOTE_SENDER))).isTrue()
    }

    @Test
    fun `the room is not up to date when its latest event has the timestamp of the notified one, from another or an unknown sender`() {
        val latestEvent = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP, senderId = A_LOCAL_SENDER)
        assertThat(latestEvent.isAtLeastAsNewAs(aNotifiedEvent(senderId = UserId("@dave:server.org")))).isFalse()
        assertThat(latestEvent.isAtLeastAsNewAs(aNotifiedEvent(senderId = null))).isFalse()
    }

    @Test
    fun `the room is not up to date when its latest event is less than 2 seconds newer than the notified one`() {
        val latestEvent = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP + 1_999, senderId = A_LOCAL_SENDER)
        assertThat(latestEvent.isAtLeastAsNewAs(aNotifiedEvent(senderId = A_LOCAL_SENDER))).isFalse()
    }

    @Test
    fun `the room is up to date when its latest event is at least 2 seconds newer than the notified one`() {
        val latestEvent = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP + 2_000, senderId = A_REMOTE_SENDER)
        assertThat(latestEvent.isAtLeastAsNewAs(aNotifiedEvent(senderId = A_REMOTE_SENDER))).isTrue()
        assertThat(latestEvent.isAtLeastAsNewAs(aNotifiedEvent(senderId = null))).isTrue()
    }

    @Test
    fun `the room is not up to date when its latest event is a local one`() {
        assertThat(aLocalLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP + 60_000).isAtLeastAsNewAs(aNotifiedEvent())).isFalse()
    }

    @Test
    fun `a room is read only when nothing is unread and it is not marked as unread`() {
        assertThat(aRoomInfo().hasNothingUnread()).isTrue()
        assertThat(aRoomInfo(numUnreadNotifications = 1).hasNothingUnread()).isFalse()
        assertThat(aRoomInfo(numUnreadMentions = 1).hasNothingUnread()).isFalse()
        assertThat(aRoomInfo(numUnreadMessages = 1).hasNothingUnread()).isFalse()
        assertThat(aRoomInfo(isMarkedUnread = true).hasNothingUnread()).isFalse()
    }

    @Test
    fun `the newest notified event is the newest message of another user`() {
        val notification = aMessageStatusBarNotification(senderId = A_REMOTE_SENDER, ownReplyTimestamp = A_NOTIFIED_TIMESTAMP + 5_000).notification
        assertThat(notification.newestNotifiedEvent()).isEqualTo(NotifiedEvent(A_NOTIFIED_TIMESTAMP, A_REMOTE_SENDER))
    }

    @Test
    fun `the sender of the newest notified event falls back to the key of the person, unless it is not a user id`() {
        val fromKey = aMessageStatusBarNotification(senderId = A_REMOTE_SENDER, storeSenderId = false).notification
        assertThat(fromKey.newestNotifiedEvent()).isEqualTo(NotifiedEvent(A_NOTIFIED_TIMESTAMP, A_REMOTE_SENDER))
        val mention = aMessageStatusBarNotification(personKey = "mention-or-reply:${AN_EVENT_ID_2.value}", storeSenderId = false).notification
        assertThat(mention.newestNotifiedEvent()).isEqualTo(NotifiedEvent(A_NOTIFIED_TIMESTAMP, null))
    }

    @Test
    fun `sweep dismisses the notification of a read and up to date room`() = runTest {
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val cleaner = createCleaner(
            notifications = listOf(aMessageStatusBarNotification()),
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoom),
        )
        cleaner.sweep(aClient(summaries = listOf(anUpToDateSummary()), roomInfo = aRoomInfo()))
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
    }

    @Test
    fun `sweep dismisses the notification of a read room whose latest event is the notified one, from a sender on another server`() = runTest {
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val cleaner = createCleaner(
            notifications = listOf(aMessageStatusBarNotification(senderId = A_REMOTE_SENDER)),
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoom),
        )
        val summary = aRoomSummary(
            info = aRoomInfo(id = A_ROOM_ID),
            latestEventValue = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP, senderId = A_REMOTE_SENDER),
        )
        cleaner.sweep(aClient(summaries = listOf(summary), roomInfo = aRoomInfo()))
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
    }

    @Test
    fun `sweep keeps the notification of a room whose latest event has the timestamp of the notified one, from another sender`() = runTest {
        // The default fake notification cleaner fails the test if anything is dismissed
        val cleaner = createCleaner(notifications = listOf(aMessageStatusBarNotification(senderId = A_REMOTE_SENDER)))
        val summary = aRoomSummary(
            info = aRoomInfo(id = A_ROOM_ID),
            latestEventValue = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP, senderId = A_LOCAL_SENDER),
        )
        cleaner.sweep(aClient(summaries = listOf(summary), roomInfo = aRoomInfo()))
    }

    @Test
    fun `sweep keeps the notification of a room which is not up to date`() = runTest {
        // The default fake notification cleaner fails the test if anything is dismissed
        val cleaner = createCleaner(notifications = listOf(aMessageStatusBarNotification()))
        val staleSummary = aRoomSummary(info = aRoomInfo(id = A_ROOM_ID), latestEventValue = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP - 60_000))
        cleaner.sweep(aClient(summaries = listOf(staleSummary), roomInfo = aRoomInfo()))
    }

    @Test
    fun `sweep keeps the notification of a room which is unknown`() = runTest {
        val cleaner = createCleaner(notifications = listOf(aMessageStatusBarNotification()))
        cleaner.sweep(aClient(summaries = listOf(anUpToDateSummary(roomId = A_ROOM_ID_2)), roomInfo = aRoomInfo()))
        cleaner.sweep(aClient(summaries = listOf(anUpToDateSummary()), roomInfo = null))
    }

    @Test
    fun `sweep keeps the notification of an unread room`() = runTest {
        val cleaner = createCleaner(notifications = listOf(aMessageStatusBarNotification()))
        cleaner.sweep(aClient(summaries = listOf(anUpToDateSummary()), roomInfo = aRoomInfo(numUnreadNotifications = 1, numUnreadMessages = 1)))
        cleaner.sweep(aClient(summaries = listOf(anUpToDateSummary()), roomInfo = aRoomInfo(numUnreadMentions = 1)))
    }

    @Test
    fun `sweep keeps the notification of a room marked as unread`() = runTest {
        val cleaner = createCleaner(notifications = listOf(aMessageStatusBarNotification()))
        cleaner.sweep(aClient(summaries = listOf(anUpToDateSummary()), roomInfo = aRoomInfo(isMarkedUnread = true)))
    }

    @Test
    fun `sweep reads the unread counts again after the summary`() = runTest {
        val cleaner = createCleaner(notifications = listOf(aMessageStatusBarNotification()))
        // The summary says the room is read, but the room info read afterwards says otherwise
        val summary = aRoomSummary(info = aRoomInfo(id = A_ROOM_ID), latestEventValue = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP + 60_000))
        cleaner.sweep(aClient(summaries = listOf(summary), roomInfo = aRoomInfo(numUnreadNotifications = 1)))
    }

    @Test
    fun `sweep keeps thread, missed call and invite notifications`() = runTest {
        val cleaner = createCleaner(
            notifications = listOf(
                aMessageStatusBarNotification(threadId = A_THREAD_ID),
                aMessageStatusBarNotification(isMissedCall = true),
                aMessageStatusBarNotification(notificationId = NotificationIdProvider.getRoomInvitationNotificationId(A_SESSION_ID)),
            ),
        )
        cleaner.sweep(aClient(summaries = listOf(anUpToDateSummary()), roomInfo = aRoomInfo()))
    }

    @Test
    fun `sweepOnChanges returns at once when no notification is shown`() = runTest {
        val cleaner = createCleaner(notifications = emptyList())
        cleaner.sweepOnChanges(aClient(summaries = emptyList(), roomInfo = null))
    }

    @Test
    fun `sweepOnChanges dismisses the notification once the room is read, then stops`() = runTest {
        var shown = listOf(aMessageStatusBarNotification())
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> shown = emptyList() }
        val cleaner = createCleaner(
            notificationsProvider = { shown },
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoom),
        )
        val summaries = MutableStateFlow(listOf(anUpToDateSummary(numUnreadNotifications = 1)))
        var roomInfo = aRoomInfo(numUnreadNotifications = 1)
        val client = aClient(summaries = summaries, roomInfo = { roomInfo })

        val job = launch { cleaner.sweepOnChanges(client) }
        runCurrent()
        clearMessagesForRoom.assertions().isNeverCalled()
        assertThat(job.isActive).isTrue()

        // The read receipt from another device arrives
        roomInfo = aRoomInfo()
        summaries.value = listOf(anUpToDateSummary())
        runCurrent()
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
        assertThat(job.isCompleted).isTrue()
    }

    @Test
    fun `watch sweeps while the sync is running`() = runTest {
        var shown = listOf(aMessageStatusBarNotification())
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> shown = emptyList() }
        val cleaner = createCleaner(
            notificationsProvider = { shown },
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoom),
        )
        val syncService = FakeSyncService(SyncState.Idle)
        val client = aClient(summaries = MutableStateFlow(listOf(anUpToDateSummary())), roomInfo = { aRoomInfo() }, syncService = syncService)

        cleaner.watch(client, backgroundScope)
        runCurrent()
        clearMessagesForRoom.assertions().isNeverCalled()

        syncService.emitSyncState(SyncState.Running)
        runCurrent()
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
    }

    private fun createCleaner(
        notifications: List<StatusBarNotification> = emptyList(),
        notificationsProvider: (SessionId) -> List<StatusBarNotification> = { notifications },
        notificationCleaner: FakeNotificationCleaner = FakeNotificationCleaner(),
    ) = createDefaultReadElsewhereNotificationCleaner(notificationsProvider, notificationCleaner)
}

private fun aNotifiedEvent(senderId: UserId? = A_LOCAL_SENDER) = NotifiedEvent(timestamp = A_NOTIFIED_TIMESTAMP, senderId = senderId)

internal fun createDefaultReadElsewhereNotificationCleaner(
    notificationsProvider: (SessionId) -> List<StatusBarNotification> = { emptyList() },
    notificationCleaner: FakeNotificationCleaner = FakeNotificationCleaner(),
) = DefaultReadElsewhereNotificationCleaner(
    notificationCleaner = lazyOf(notificationCleaner),
    activeNotificationsProvider = FakeActiveNotificationsProvider(getNotificationsForSessionResult = notificationsProvider),
)

/**
 * A room summary whose latest event is the newest event shown by [aMessageStatusBarNotification].
 */
internal fun anUpToDateSummary(
    roomId: RoomId = A_ROOM_ID,
    numUnreadNotifications: Long = 0,
): RoomSummary = aRoomSummary(
    info = aRoomInfo(id = roomId, numUnreadNotifications = numUnreadNotifications),
    latestEventValue = aRemoteLatestEvent(timestamp = A_NOTIFIED_TIMESTAMP, senderId = A_LOCAL_SENDER),
)

internal fun aClient(
    summaries: List<RoomSummary>,
    roomInfo: RoomInfo?,
) = aClient(summaries = MutableStateFlow(summaries), roomInfo = { roomInfo })

internal fun aClient(
    summaries: MutableStateFlow<List<RoomSummary>>,
    roomInfo: (RoomId) -> RoomInfo?,
    syncService: FakeSyncService = FakeSyncService(),
) = FakeMatrixClient(
    sessionId = A_SESSION_ID,
    roomListService = FakeRoomListService(allRooms = FakeDynamicRoomList(summaries = summaries)),
    syncService = syncService,
).apply {
    getRoomInfoLambda = { roomId -> Result.success(roomInfo(roomId)?.copy(id = roomId)) }
}

/**
 * A message notification as [DefaultNotificationCreator] builds it: an older message and the newest one, at [A_NOTIFIED_TIMESTAMP], from
 * [senderId], and optionally a reply of the user from the notification.
 */
internal fun aMessageStatusBarNotification(
    roomId: RoomId = A_ROOM_ID,
    threadId: ThreadId? = null,
    senderId: UserId = A_LOCAL_SENDER,
    personKey: String = senderId.value,
    storeSenderId: Boolean = true,
    ownReplyTimestamp: Long? = null,
    isMissedCall: Boolean = false,
    posted: Long = 0L,
    notificationId: Int = NotificationIdProvider.getRoomMessagesNotificationId(A_SESSION_ID),
): StatusBarNotification {
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    val sender = Person.Builder().setName("A sender").setKey(personKey).build()
    fun aMessage(timestamp: Long, eventId: EventId, person: Person?) = NotificationCompat.MessagingStyle.Message("A message", timestamp, person).also {
        it.extras.putString(DefaultNotificationCreator.MESSAGE_EVENT_ID, eventId.value)
        if (storeSenderId) {
            it.extras.putString(DefaultNotificationCreator.MESSAGE_SENDER_ID, senderId.value)
        }
    }
    val messagingStyle = NotificationCompat.MessagingStyle(Person.Builder().setName("Me").setKey(A_SESSION_ID.value).build())
        .addMessage(aMessage(A_NOTIFIED_TIMESTAMP - 60_000, AN_EVENT_ID, sender))
        .addMessage(aMessage(A_NOTIFIED_TIMESTAMP, AN_EVENT_ID_2, sender))
    if (ownReplyTimestamp != null) {
        messagingStyle.addMessage(aMessage(ownReplyTimestamp, EventId("\$aReply"), null))
    }
    val builtNotification = NotificationCompat.Builder(context, "aChannel")
        .setStyle(messagingStyle)
        .setGroup(A_SESSION_ID.value)
        .setCategory(if (isMissedCall) NotificationCompat.CATEGORY_MISSED_CALL else NotificationCompat.CATEGORY_MESSAGE)
        .build()
    val notificationTag = NotificationCreator.messageTag(roomId, threadId)
    return mockk {
        every { id } returns notificationId
        every { tag } returns notificationTag
        every { postTime } returns posted
        every { notification } returns builtNotification
    }
}
