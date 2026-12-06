/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.push.impl.push

import android.service.notification.StatusBarNotification
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_SECRET
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.push.impl.db.PushRequest
import io.element.android.libraries.push.impl.notifications.aClient
import io.element.android.libraries.push.impl.notifications.aMessageStatusBarNotification
import io.element.android.libraries.push.impl.notifications.anUpToDateSummary
import io.element.android.libraries.push.impl.notifications.createDefaultReadElsewhereNotificationCleaner
import io.element.android.libraries.push.test.notifications.FakeNotificationCleaner
import io.element.android.libraries.pushproviders.api.BadgePushData
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val A_PROVIDER_INFO = "info"
private const val RECEIVED_AT = 10_000_000L

class DefaultOnBadgePushReceivedTest : RobolectricTest() {
    @Test
    fun `a badge push for an unknown client secret is ignored`() = runTest {
        // The default fakes fail the test if any notification is looked at or dismissed
        val sut = createOnBadgePushReceived(pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { null }))
        sut(BadgePushData(unread = 0, clientSecret = A_SECRET), A_PROVIDER_INFO)
    }

    @Test
    fun `a badge push is ignored when the notifications are disabled on the device`() = runTest {
        val sut = createOnBadgePushReceived(
            userPushStore = FakeUserPushStore().apply { setNotificationEnabledForDevice(false) },
        )
        sut(BadgePushData(unread = 0, clientSecret = A_SECRET), A_PROVIDER_INFO)
    }

    @Test
    fun `with nothing unread, the message notifications are dismissed, except missed calls and the ones posted just before`() = runTest {
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val clearMessagesForThread = lambdaRecorder<SessionId, RoomId, ThreadId, Unit> { _, _, _ -> }
        val sut = createOnBadgePushReceived(
            notifications = listOf(
                aMessageStatusBarNotification(roomId = A_ROOM_ID, posted = RECEIVED_AT - 60_000),
                aMessageStatusBarNotification(roomId = A_ROOM_ID, threadId = A_THREAD_ID, posted = RECEIVED_AT - 3_000),
                // Posted less than 3 seconds before the badge push, maybe for a message sent after it
                aMessageStatusBarNotification(roomId = A_ROOM_ID_2, posted = RECEIVED_AT - 2_999),
                aMessageStatusBarNotification(roomId = A_ROOM_ID_2, posted = RECEIVED_AT + 1),
                aMessageStatusBarNotification(roomId = A_ROOM_ID_3, isMissedCall = true, posted = RECEIVED_AT - 60_000),
            ),
            notificationCleaner = FakeNotificationCleaner(
                clearMessagesForRoomLambda = clearMessagesForRoom,
                clearMessagesForThreadLambda = clearMessagesForThread,
            ),
        )
        sut(BadgePushData(unread = 0, clientSecret = A_SECRET), A_PROVIDER_INFO)
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
        clearMessagesForThread.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID), value(A_THREAD_ID))
    }

    @Test
    fun `with something unread, the read rooms are dismissed once the sync has caught up`() = runTest {
        var shown = listOf(aMessageStatusBarNotification(roomId = A_ROOM_ID), aMessageStatusBarNotification(roomId = A_ROOM_ID_2))
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, roomId -> shown = shown.filter { it.tag != roomId.value } }
        // Before the sync, the SDK hasn't received the read receipt of the first room yet
        val summaries = MutableStateFlow(listOf(anUpToDateSummary(A_ROOM_ID, numUnreadNotifications = 1), anUpToDateSummary(A_ROOM_ID_2, 1)))
        val roomInfos = mutableMapOf(A_ROOM_ID to aRoomInfo(numUnreadNotifications = 1), A_ROOM_ID_2 to aRoomInfo(numUnreadNotifications = 1))
        val syncAfterBadgePush = lambdaRecorder<SessionId, Unit> { }
        val sut = createOnBadgePushReceived(
            notificationsProvider = { shown },
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoom),
            client = aClient(summaries = summaries, roomInfo = { roomInfos[it] }),
            onSyncAfterBadgePush = { sessionId ->
                syncAfterBadgePush(sessionId)
                delay(1_000)
                // The sync brings the read receipt of the first room
                roomInfos[A_ROOM_ID] = aRoomInfo()
                summaries.value = listOf(anUpToDateSummary(A_ROOM_ID), anUpToDateSummary(A_ROOM_ID_2, 1))
                delay(9_000)
            },
        )
        sut(BadgePushData(unread = 1, clientSecret = A_SECRET), A_PROVIDER_INFO)
        syncAfterBadgePush.assertions().isCalledOnce().with(value(A_SESSION_ID))
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
        // The second room is still unread, so the whole sync ran
        assertThat(currentTime).isEqualTo(10_000)
    }

    @Test
    fun `with something unread, the sync stops early once no notification is left`() = runTest {
        var shown = listOf(aMessageStatusBarNotification(roomId = A_ROOM_ID))
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> shown = emptyList() }
        val summaries = MutableStateFlow(listOf(anUpToDateSummary(A_ROOM_ID, numUnreadNotifications = 1)))
        var roomInfo = aRoomInfo(numUnreadNotifications = 1)
        val sut = createOnBadgePushReceived(
            notificationsProvider = { shown },
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoom),
            client = aClient(summaries = summaries, roomInfo = { roomInfo }),
            onSyncAfterBadgePush = {
                delay(2_000)
                roomInfo = aRoomInfo()
                summaries.value = listOf(anUpToDateSummary(A_ROOM_ID))
                delay(8_000)
            },
        )
        sut(BadgePushData(unread = 1, clientSecret = A_SECRET), A_PROVIDER_INFO)
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
        assertThat(currentTime).isEqualTo(2_000)
    }

    @Test
    fun `with something unread, nothing is synced when no notification can be dismissed`() = runTest {
        val sut = createOnBadgePushReceived(
            notifications = listOf(aMessageStatusBarNotification(threadId = A_THREAD_ID)),
            onSyncAfterBadgePush = { lambdaError() },
        )
        sut(BadgePushData(unread = 1, clientSecret = A_SECRET), A_PROVIDER_INFO)
    }

    @Test
    fun `with something unread in the foreground, the read rooms are dismissed as the receipts arrive`() = runTest {
        var shown = listOf(aMessageStatusBarNotification(roomId = A_ROOM_ID))
        val clearMessagesForRoom = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> shown = emptyList() }
        val summaries = MutableStateFlow(listOf(anUpToDateSummary(A_ROOM_ID, numUnreadNotifications = 1)))
        var roomInfo = aRoomInfo(numUnreadNotifications = 1)
        val syncAfterBadgePush = lambdaRecorder<SessionId, Unit> { }
        val sut = createOnBadgePushReceived(
            notificationsProvider = { shown },
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = clearMessagesForRoom),
            client = aClient(summaries = summaries, roomInfo = { roomInfo }),
            // In the foreground the app is already syncing, so this returns at once
            onSyncAfterBadgePush = { syncAfterBadgePush(it) },
            isInForeground = true,
        )
        launch {
            delay(3_000)
            roomInfo = aRoomInfo()
            summaries.value = listOf(anUpToDateSummary(A_ROOM_ID))
        }
        sut(BadgePushData(unread = 1, clientSecret = A_SECRET), A_PROVIDER_INFO)
        syncAfterBadgePush.assertions().isCalledOnce()
        clearMessagesForRoom.assertions().isCalledOnce().with(value(A_SESSION_ID), value(A_ROOM_ID))
        assertThat(currentTime).isEqualTo(3_000)
    }

    @Test
    fun `with something unread in the foreground, the watch ends after a while`() = runTest {
        val sut = createOnBadgePushReceived(
            notifications = listOf(aMessageStatusBarNotification(roomId = A_ROOM_ID)),
            client = aClient(summaries = listOf(anUpToDateSummary(A_ROOM_ID, numUnreadNotifications = 1)), roomInfo = aRoomInfo(numUnreadNotifications = 1)),
            onSyncAfterBadgePush = { },
            isInForeground = true,
        )
        sut(BadgePushData(unread = 1, clientSecret = A_SECRET), A_PROVIDER_INFO)
        assertThat(currentTime).isEqualTo(10_000)
    }

    private fun createOnBadgePushReceived(
        pushClientSecret: FakePushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_SESSION_ID }),
        userPushStore: FakeUserPushStore = FakeUserPushStore(),
        notifications: List<StatusBarNotification>? = null,
        notificationsProvider: (SessionId) -> List<StatusBarNotification> = { notifications ?: lambdaError() },
        notificationCleaner: FakeNotificationCleaner = FakeNotificationCleaner(),
        client: MatrixClient = aClient(summaries = emptyList(), roomInfo = null),
        onSyncAfterBadgePush: suspend (SessionId) -> Unit = { lambdaError() },
        isInForeground: Boolean = false,
    ) = DefaultOnBadgePushReceived(
        pushClientSecret = pushClientSecret,
        userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
        matrixClientProvider = FakeMatrixClientProvider { Result.success(client) },
        syncOnNotifiableEvent = object : SyncOnNotifiableEvent {
            override suspend fun invoke(requests: List<PushRequest>) = lambdaError()
            override suspend fun syncAfterBadgePush(sessionId: SessionId) = onSyncAfterBadgePush(sessionId)
        },
        appForegroundStateService = FakeAppForegroundStateService(initialForegroundValue = isInForeground),
        readElsewhereNotificationCleaner = createDefaultReadElsewhereNotificationCleaner(notificationsProvider, notificationCleaner),
        systemClock = FakeSystemClock(RECEIVED_AT),
    )
}
