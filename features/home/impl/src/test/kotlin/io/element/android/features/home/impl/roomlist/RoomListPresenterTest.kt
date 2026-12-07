/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.roomlist

import androidx.compose.runtime.collectAsState
import com.google.common.truth.Truth.assertThat
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.features.announcement.api.Announcement
import io.element.android.features.announcement.api.AnnouncementService
import io.element.android.features.announcement.test.FakeAnnouncementService
import io.element.android.features.call.api.CallData
import io.element.android.features.call.test.FakeCallLiveStateProvider
import io.element.android.features.call.test.FakeCurrentCallService
import io.element.android.features.call.test.FakeElementCallEntryPoint
import io.element.android.features.home.impl.FakeDateTimeObserver
import io.element.android.features.home.impl.datasource.RoomListDataSource
import io.element.android.features.home.impl.datasource.aRoomListRoomSummaryFactory
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.filters.aRoomListFiltersState
import io.element.android.features.home.impl.model.createRoomListRoomSummary
import io.element.android.features.home.impl.rail.ChannelCategory
import io.element.android.features.home.impl.rail.ChannelListEntry
import io.element.android.features.home.impl.rail.RailSelection
import io.element.android.features.home.impl.rail.SpaceRailState
import io.element.android.features.home.impl.rail.aRailSpace
import io.element.android.features.home.impl.rail.aSpaceRailState
import io.element.android.features.home.impl.search.RoomListSearchEvent
import io.element.android.features.home.impl.search.RoomListSearchState
import io.element.android.features.home.impl.search.aGlobalSearchState
import io.element.android.features.home.impl.search.aRoomListSearchState
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.aDisabledSpaceFiltersState
import io.element.android.features.home.impl.spacefilters.aSelectedSpaceFiltersState
import io.element.android.features.home.impl.voicechannels.VoiceChannelsDataSource
import io.element.android.features.invite.api.SeenInvitesStore
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.features.invite.api.acceptdecline.anAcceptDeclineInviteState
import io.element.android.features.invite.test.InMemorySeenInvitesStore
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.features.preferences.impl.tasks.MarkRoomAsRead
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.api.ShowAllActivityInRoomListFeature
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.fullscreenintent.api.aFullScreenIntentPermissionsState
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.encryption.FakeEncryptionService
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.matrix.test.sync.FakeSyncService
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.push.api.battery.aBatteryOptimizationState
import io.element.android.libraries.push.api.notifications.NotificationCleaner
import io.element.android.libraries.push.test.notifications.FakeNotificationCleaner
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analytics.test.FakeAnalyticsService
import io.element.android.services.analytics.test.watchers.FakeAnalyticsColdStartWatcher
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.consumeItemsUntilTimeout
import io.element.android.tests.testutils.lambda.assert
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class RoomListPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    @Test
    fun `present - load 1 room with success`() = runTest {
        val roomList = FakeDynamicRoomList()
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
            seenInvitesStore = InMemorySeenInvitesStore(setOf(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID_3)),
        )
        presenter.test {
            val initialState = consumeItemsUntilPredicate { state -> state.contentState is RoomListContentState.Skeleton }.last()
            assertThat(initialState.contentState).isInstanceOf(RoomListContentState.Skeleton::class.java)
            roomList.loadingState.emit(RoomList.LoadingState.Loaded(1))
            roomList.summaries.emit(
                listOf(
                    aRoomSummary(
                        numUnreadMentions = 1,
                        numUnreadMessages = 2,
                    )
                )
            )
            val withRoomsState =
                consumeItemsUntilPredicate { state -> state.contentState is RoomListContentState.Rooms && state.contentAsRooms().summaries.isNotEmpty() }.last()
            assertThat(withRoomsState.contentAsRooms().summaries).hasSize(1)
            assertThat(withRoomsState.contentAsRooms().summaries.first()).isEqualTo(
                createRoomListRoomSummary(
                    numberOfUnreadMentions = 1,
                    numberOfUnreadMessages = 2,
                    timestamp = "0 TimeOrDate true",
                )
            )
            assertThat(withRoomsState.contentAsRooms().seenRoomInvites).containsExactly(A_ROOM_ID, A_ROOM_ID_2, A_ROOM_ID_3)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - handle DismissRequestVerificationPrompt`() = runTest {
        val roomList = FakeDynamicRoomList(
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val encryptionService = FakeEncryptionService().apply {
            emitRecoveryState(RecoveryState.INCOMPLETE)
        }
        val syncService = FakeSyncService(initialSyncState = SyncState.Running)
        val presenter = createRoomListPresenter(
            client = FakeMatrixClient(roomListService = roomListService, encryptionService = encryptionService, syncService = syncService),
        )
        presenter.test {
            val eventWithContentAsRooms = consumeItemsUntilPredicate {
                it.contentState is RoomListContentState.Rooms
            }.last()
            val eventSink = eventWithContentAsRooms.eventSink
            assertThat(eventWithContentAsRooms.contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.RecoveryKeyConfirmation)
            eventSink(RoomListEvent.DismissRequestVerificationPrompt)
            assertThat(awaitItem().contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.None)
        }
    }

    @Test
    fun `present - handle DismissRecoveryKeyPrompt`() = runTest {
        val encryptionService = FakeEncryptionService().apply {
            recoveryStateStateFlow.emit(RecoveryState.DISABLED)
        }
        val roomList = FakeDynamicRoomList(
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
            encryptionService = encryptionService,
            sessionVerificationService = FakeSessionVerificationService().apply {
                emitNeedsSessionVerification(false)
            },
            syncService = FakeSyncService(initialSyncState = SyncState.Running),
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
        )
        presenter.test {
            val initialState = consumeItemsUntilPredicate {
                it.contentState is RoomListContentState.Rooms
            }.last()
            assertThat(initialState.contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.SetUpRecovery)
            encryptionService.emitRecoveryState(RecoveryState.INCOMPLETE)
            val nextState = awaitItem()
            assertThat(nextState.contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.RecoveryKeyConfirmation)
            // Also check other states
            encryptionService.emitRecoveryState(RecoveryState.DISABLED)
            assertThat(awaitItem().contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.SetUpRecovery)
            encryptionService.emitRecoveryState(RecoveryState.WAITING_FOR_SYNC)
            assertThat(awaitItem().contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.None)
            encryptionService.emitRecoveryState(RecoveryState.DISABLED)
            assertThat(awaitItem().contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.SetUpRecovery)
            encryptionService.emitRecoveryState(RecoveryState.ENABLED)
            assertThat(awaitItem().contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.None)
            encryptionService.emitRecoveryState(RecoveryState.DISABLED)
            assertThat(awaitItem().contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.SetUpRecovery)
            nextState.eventSink(RoomListEvent.DismissBanner)
            val finalState = awaitItem()
            assertThat(finalState.contentAsRooms().securityBannerState).isEqualTo(SecurityBannerState.None)
        }
    }

    @Test
    fun `present - show context menu`() = runTest {
        val room = FakeBaseRoom()
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, room)
        }
        val presenter = createRoomListPresenter(client = client)
        presenter.test {
            val initialState = awaitItem()

            // Skip intermediate event for loading the value of the feature flags
            skipItems(1)

            val summary = createRoomListRoomSummary()
            initialState.eventSink(RoomListEvent.ShowContextMenu(summary))

            awaitItem().also { state ->
                assertThat(state.contextMenu)
                    .isEqualTo(
                        RoomListState.ContextMenu.Shown(
                            roomId = summary.roomId,
                            roomName = summary.name,
                            isDm = false,
                            isFavorite = false,
                            hasNewContent = false,
                            isVoiceChannel = false,
                        )
                    )
            }

            room.givenRoomInfo(
                aRoomInfo(isFavorite = true)
            )
            awaitItem().also { state ->
                assertThat(state.contextMenu)
                    .isEqualTo(
                        RoomListState.ContextMenu.Shown(
                            roomId = summary.roomId,
                            roomName = summary.name,
                            isDm = false,
                            isFavorite = true,
                            hasNewContent = false,
                            isVoiceChannel = false,
                        )
                    )
            }
        }
    }

    @Test
    fun `present - hide context menu`() = runTest {
        val room = FakeBaseRoom()
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, room)
        }
        val presenter = createRoomListPresenter(client = client)
        presenter.test {
            val initialState = awaitItem()

            // Skip intermediate event for loading the value of the feature flags
            skipItems(1)

            val summary = createRoomListRoomSummary()
            initialState.eventSink(RoomListEvent.ShowContextMenu(summary))

            val shownState = awaitItem()
            assertThat(shownState.contextMenu)
                .isEqualTo(
                    RoomListState.ContextMenu.Shown(
                        roomId = summary.roomId,
                        roomName = summary.name,
                        isDm = false,
                        isFavorite = false,
                        hasNewContent = false,
                        isVoiceChannel = false,
                    )
                )

            shownState.eventSink(RoomListEvent.HideContextMenu)

            val hiddenState = awaitItem()
            assertThat(hiddenState.contextMenu).isEqualTo(RoomListState.ContextMenu.Hidden)
        }
    }

    @Test
    fun `present - leave room calls into leave room presenter`() = runTest {
        val leaveRoomEventsRecorder = EventsRecorder<LeaveRoomEvent>()
        val presenter = createRoomListPresenter(
            leaveRoomState = aLeaveRoomState(eventSink = leaveRoomEventsRecorder),
        )
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(RoomListEvent.LeaveRoom(A_ROOM_ID, needsConfirmation = true))
            leaveRoomEventsRecorder.assertSingle(LeaveRoomEvent.LeaveRoom(A_ROOM_ID, needsConfirmation = true))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - toggle search menu`() = runTest {
        val eventRecorder = EventsRecorder<RoomListSearchEvent>()
        val searchPresenter: Presenter<RoomListSearchState> = Presenter {
            aRoomListSearchState(
                eventSink = eventRecorder
            )
        }
        val presenter = createRoomListPresenter(
            searchPresenter = searchPresenter,
        )
        presenter.test {
            val initialState = awaitItem()

            // Skip intermediate event for loading the value of the feature flags
            skipItems(1)

            eventRecorder.assertEmpty()
            initialState.eventSink(RoomListEvent.ToggleSearchResults)
            eventRecorder.assertSingle(
                RoomListSearchEvent.ToggleSearchVisibility
            )
            initialState.eventSink(RoomListEvent.ToggleSearchResults)
            eventRecorder.assertList(
                listOf(
                    RoomListSearchEvent.ToggleSearchVisibility,
                    RoomListSearchEvent.ToggleSearchVisibility
                )
            )
        }
    }

    @Test
    fun `present - change in notification settings updates the summary for decorations`() = runTest {
        val userDefinedMode = RoomNotificationMode.MENTIONS_AND_KEYWORDS_ONLY
        val notificationSettingsService = FakeNotificationSettingsService()
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(userDefinedNotificationMode = userDefinedMode))),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
            notificationSettingsService = notificationSettingsService
        )
        val presenter = createRoomListPresenter(client = matrixClient)
        presenter.test {
            notificationSettingsService.setRoomNotificationMode(A_ROOM_ID, userDefinedMode)
            val updatedState = consumeItemsUntilPredicate { state ->
                (state.contentState as? RoomListContentState.Rooms)?.summaries.orEmpty().any { summary ->
                    summary.id == A_ROOM_ID.value && summary.userDefinedNotificationMode == userDefinedMode
                }
            }.last()

            val room = updatedState.contentAsRooms().summaries.find { it.id == A_ROOM_ID.value }
            assertThat(room?.userDefinedNotificationMode).isEqualTo(userDefinedMode)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - when set is favorite event is emitted, then the action is called`() = runTest {
        val setIsFavoriteResult = lambdaRecorder { _: Boolean -> Result.success(Unit) }
        val room = FakeBaseRoom(
            setIsFavoriteResult = setIsFavoriteResult
        )
        val analyticsService = FakeAnalyticsService()
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, room)
        }
        val presenter = createRoomListPresenter(client = client, analyticsService = analyticsService)
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(RoomListEvent.SetRoomIsFavorite(A_ROOM_ID, true))
            setIsFavoriteResult.assertions().isCalledOnce().with(value(true))
            initialState.eventSink(RoomListEvent.SetRoomIsFavorite(A_ROOM_ID, false))
            setIsFavoriteResult.assertions().isCalledExactly(2)
                .withSequence(
                    listOf(value(true)),
                    listOf(value(false)),
                )
            assertThat(analyticsService.capturedEvents).containsExactly(
                Interaction(name = Interaction.Name.MobileRoomListRoomContextMenuFavouriteToggle),
                Interaction(name = Interaction.Name.MobileRoomListRoomContextMenuFavouriteToggle)
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - when room service returns no room, then contentState is Empty`() = runTest {
        val roomList = FakeDynamicRoomList(
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(0))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
        )
        presenter.test {
            skipItems(1) // Skip initial state
            assertThat(awaitItem().contentState).isInstanceOf(RoomListContentState.Empty::class.java)
        }
    }

    @Test
    fun `present - check that the room is marked as read with correct RR and as unread`() = runTest {
        val markAsReadResult = lambdaRecorder<ReceiptType, Result<Unit>> { Result.success(Unit) }
        val markAsReadResult3 = lambdaRecorder<ReceiptType, Result<Unit>> { Result.success(Unit) }
        val room = FakeBaseRoom(
            markAsReadResult = markAsReadResult,
        )
        val room2 = FakeBaseRoom(
            roomId = A_ROOM_ID_2,
        )
        val room3 = FakeBaseRoom(
            roomId = A_ROOM_ID_3,
            markAsReadResult = markAsReadResult3,
        )
        val allRooms = setOf(room, room2, room3)
        val sessionPreferencesStore = InMemorySessionPreferencesStore()
        val matrixClient = FakeMatrixClient().apply {
            givenGetRoomResult(A_ROOM_ID, room)
            givenGetRoomResult(A_ROOM_ID_2, room2)
            givenGetRoomResult(A_ROOM_ID_3, room3)
        }
        val analyticsService = FakeAnalyticsService()
        val clearMessagesForRoomLambda = lambdaRecorder<SessionId, RoomId, Unit> { _, _ -> }
        val notificationCleaner = FakeNotificationCleaner(
            clearMessagesForRoomLambda = clearMessagesForRoomLambda,
        )
        val markRoomAsRead = createTestMarkRoomAsRead(
            client = matrixClient,
            notificationCleaner = notificationCleaner,
            sessionPreferencesStore = sessionPreferencesStore,
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
            sessionPreferencesStore = sessionPreferencesStore,
            analyticsService = analyticsService,
            notificationCleaner = notificationCleaner,
            markRoomAsRead = markRoomAsRead,
        )
        presenter.test {
            val initialState = awaitItem()
            allRooms.forEach {
                assertThat(it.setUnreadFlagCalls).isEmpty()
            }
            initialState.eventSink.invoke(RoomListEvent.MarkAsRead(A_ROOM_ID))
            markAsReadResult.assertions().isCalledOnce().with(value(ReceiptType.READ))
            assertThat(room.setUnreadFlagCalls).isEqualTo(listOf(false))
            clearMessagesForRoomLambda.assertions().isCalledOnce()
                .with(value(A_SESSION_ID), value(A_ROOM_ID))
            initialState.eventSink.invoke(RoomListEvent.MarkAsUnread(A_ROOM_ID_2))
            assertThat(room2.setUnreadFlagCalls).isEqualTo(listOf(true))
            // Test again with private read receipts
            sessionPreferencesStore.setSendPublicReadReceipts(false)
            initialState.eventSink.invoke(RoomListEvent.MarkAsRead(A_ROOM_ID_3))
            markAsReadResult3.assertions().isCalledOnce().with(value(ReceiptType.READ_PRIVATE))
            assertThat(room3.setUnreadFlagCalls).isEqualTo(listOf(false))
            clearMessagesForRoomLambda.assertions().isCalledExactly(2)
                .withSequence(
                    listOf(value(A_SESSION_ID), value(A_ROOM_ID)),
                    listOf(value(A_SESSION_ID), value(A_ROOM_ID_3)),
                )
            assertThat(analyticsService.capturedEvents).containsExactly(
                Interaction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle),
                Interaction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle),
                Interaction(name = Interaction.Name.MobileRoomListRoomContextMenuUnreadToggle),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - when a room is invited then accept and decline events are sent to acceptDeclinePresenter`() = runTest {
        val eventSinkRecorder = lambdaRecorder { _: AcceptDeclineInviteEvent -> }
        val acceptDeclinePresenter = Presenter {
            anAcceptDeclineInviteState(eventSink = eventSinkRecorder)
        }

        val roomSummary = aRoomSummary(
            currentUserMembership = CurrentUserMembership.INVITED,
            inviter = aRoomMember(),
        )
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(roomSummary)),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList }
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
            acceptDeclineInvitePresenter = acceptDeclinePresenter
        )
        presenter.test {
            val state = consumeItemsUntilPredicate {
                it.contentState is RoomListContentState.Rooms
            }.last()

            val roomListRoomSummary = state.contentAsRooms().summaries.first {
                it.id == roomSummary.roomId.value
            }

            state.eventSink(RoomListEvent.AcceptInvite(roomListRoomSummary))
            state.eventSink(RoomListEvent.DeclineInvite(roomListRoomSummary, blockUser = false))

            val inviteData = roomListRoomSummary.toInviteData()
            assert(eventSinkRecorder)
                .isCalledExactly(2)
                .withSequence(
                    listOf(value(AcceptDeclineInviteEvent.AcceptInvite(inviteData))),
                    listOf(value(AcceptDeclineInviteEvent.DeclineInvite(inviteData, blockUser = false, shouldConfirm = false))),
                )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `present - UpdateVisibleRange will cancel the previous subscription if called too soon`() = runTest {
        val subscribeToVisibleRoomsLambda = lambdaRecorder { _: List<RoomId> -> }
        val roomSummary = aRoomSummary(
            currentUserMembership = CurrentUserMembership.INVITED
        )
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(roomSummary)),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList },
            subscribeToVisibleRoomsLambda = subscribeToVisibleRoomsLambda,
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
        )
        presenter.test {
            val state = consumeItemsUntilPredicate {
                it.contentState is RoomListContentState.Rooms
            }.last()

            state.eventSink(RoomListEvent.UpdateVisibleRange(IntRange(0, 10)))
            // If called again, it will cancel the current one, which should not result in a test failure
            state.eventSink(RoomListEvent.UpdateVisibleRange(IntRange(0, 11)))
            advanceTimeBy(1.seconds)
            subscribeToVisibleRoomsLambda.assertions().isCalledOnce()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `present - UpdateVisibleRange subscribes to rooms in visible range`() = runTest {
        val subscribeToVisibleRoomsLambda = lambdaRecorder { _: List<RoomId> -> }
        val roomSummary = aRoomSummary(
            currentUserMembership = CurrentUserMembership.INVITED
        )
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(roomSummary)),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList },
            subscribeToVisibleRoomsLambda = subscribeToVisibleRoomsLambda,
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
        )
        presenter.test {
            val state = consumeItemsUntilPredicate {
                it.contentState is RoomListContentState.Rooms
            }.last()

            state.eventSink(RoomListEvent.UpdateVisibleRange(IntRange(0, 10)))
            advanceTimeBy(1.seconds)
            subscribeToVisibleRoomsLambda.assertions().isCalledOnce()

            // If called again, it will subscribe to the next items
            state.eventSink(RoomListEvent.UpdateVisibleRange(IntRange(0, 11)))
            advanceTimeBy(1.seconds)
            subscribeToVisibleRoomsLambda.assertions().isCalledExactly(2)
        }
    }

    @Test
    fun `present - notification sound banner`() = runTest {
        val subscribeToVisibleRoomsLambda = lambdaRecorder { _: List<RoomId> -> }
        val roomSummary = aRoomSummary(
            currentUserMembership = CurrentUserMembership.INVITED
        )
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(roomSummary)),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList },
            subscribeToVisibleRoomsLambda = subscribeToVisibleRoomsLambda,
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
        )
        val onAnnouncementDismissedResult = lambdaRecorder<Announcement, Unit> { }
        val announcementService = FakeAnnouncementService(
            onAnnouncementDismissedResult = onAnnouncementDismissedResult,
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
            announcementService = announcementService,
        )
        presenter.test {
            assertThat(announcementService.announcementsToShowFlow().first()).isEmpty()
            skipItems(2) // Skip initial state and intermediate event for loading the value of the feature flags
            val state = awaitItem()
            assertThat(state.contentAsRooms().showNewNotificationSoundBanner).isFalse()
            announcementService.emitAnnouncementsToShow(listOf(Announcement.NewNotificationSound))
            assertThat(awaitItem().contentAsRooms().showNewNotificationSoundBanner).isTrue()
            state.eventSink(RoomListEvent.DismissNewNotificationSoundBanner)
            onAnnouncementDismissedResult.assertions().isCalledOnce()
                .with(value(Announcement.NewNotificationSound))
            // Simulate service updating the value
            announcementService.emitAnnouncementsToShow(emptyList())
            assertThat(awaitItem().contentAsRooms().showNewNotificationSoundBanner).isFalse()
        }
    }

    @Test
    fun `present - swipe avatar banner`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary())),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1))
        )
        val roomListService = FakeRoomListService(
            createRoomListLambda = { roomList },
            subscribeToVisibleRoomsLambda = { },
        )
        val matrixClient = FakeMatrixClient(
            roomListService = roomListService,
        )
        val onAnnouncementDismissedResult = lambdaRecorder<Announcement, Unit> { }
        val announcementService = FakeAnnouncementService(
            initialAnnouncementsToShowFlowValue = listOf(Announcement.SwipeAvatarToSwitchAccount),
            onAnnouncementDismissedResult = onAnnouncementDismissedResult,
        )
        val sessionStore = InMemorySessionStore(
            initialList = listOf(aSessionData(sessionId = A_SESSION_ID.value)),
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
            announcementService = announcementService,
            sessionStore = sessionStore,
        )
        presenter.test {
            skipItems(2) // Skip initial state and intermediate event for loading the value of the feature flags
            val state = awaitItem()
            // Only one account, the banner is not displayed
            assertThat(state.contentAsRooms().showSwipeAvatarBanner).isFalse()
            sessionStore.addSession(aSessionData(sessionId = A_SESSION_ID_2.value))
            assertThat(awaitItem().contentAsRooms().showSwipeAvatarBanner).isTrue()
            state.eventSink(RoomListEvent.DismissSwipeAvatarBanner)
            onAnnouncementDismissedResult.assertions().isCalledOnce()
                .with(value(Announcement.SwipeAvatarToSwitchAccount))
            // Simulate service updating the value
            announcementService.emitAnnouncementsToShow(emptyList())
            assertThat(awaitItem().contentAsRooms().showSwipeAvatarBanner).isFalse()
        }
    }

    @Test
    fun `present - showAllActivity and showUnreadCount reflect the feature flag values`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary())),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)),
        )
        val matrixClient = FakeMatrixClient(
            roomListService = FakeRoomListService(createRoomListLambda = { roomList }),
        )
        val featureFlagService = FakeFeatureFlagService(
            initialState = mapOf(
                ShowAllActivityInRoomListFeature.key to true,
                FeatureFlags.UnreadIndicatorCount.key to true,
            )
        )
        val presenter = createRoomListPresenter(
            client = matrixClient,
            featureFlagService = featureFlagService,
        )
        presenter.test {
            val enabledState = consumeItemsUntilPredicate { state ->
                state.contentState is RoomListContentState.Rooms &&
                    state.contentAsRooms().showAllActivity &&
                    state.contentAsRooms().showUnreadCount
            }.last()
            assertThat(enabledState.contentAsRooms().showAllActivity).isTrue()
            assertThat(enabledState.contentAsRooms().showUnreadCount).isTrue()

            featureFlagService.setFeatureEnabled(ShowAllActivityInRoomListFeature, false)
            val allActivityDisabledState = consumeItemsUntilPredicate { state ->
                state.contentState is RoomListContentState.Rooms && !state.contentAsRooms().showAllActivity
            }.last()
            assertThat(allActivityDisabledState.contentAsRooms().showAllActivity).isFalse()
            assertThat(allActivityDisabledState.contentAsRooms().showUnreadCount).isTrue()

            featureFlagService.setFeatureEnabled(FeatureFlags.UnreadIndicatorCount, false)
            val unreadCountDisabledState = consumeItemsUntilPredicate { state ->
                state.contentState is RoomListContentState.Rooms && !state.contentAsRooms().showUnreadCount
            }.last()
            assertThat(unreadCountDisabledState.contentAsRooms().showAllActivity).isFalse()
            assertThat(unreadCountDisabledState.contentAsRooms().showUnreadCount).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a tap on a voice channel joins its call, ringing nobody`() = runTest {
        val startCallResult = lambdaRecorder<CallData, Unit> { }
        val presenter = createRoomListPresenter(
            elementCallEntryPoint = FakeElementCallEntryPoint(startCallResult = startCallResult),
        )
        presenter.test {
            awaitItem().eventSink(RoomListEvent.JoinVoiceChannel(A_ROOM_ID))
            startCallResult.assertions().isCalledOnce().with(
                value(CallData(sessionId = A_SESSION_ID, roomId = A_ROOM_ID, isAudioCall = true, isVoiceChannel = true))
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - inside a space, its voice channels apart, with the voice channels of Labs`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(
                listOf(
                    aRoomSummary(roomId = A_ROOM_ID),
                    aRoomSummary(roomId = A_ROOM_ID_2, roomType = RoomType.Other(RoomType.CALL)),
                )
            ),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(2)),
        )
        val featureFlagService = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.VoiceChannels.key to true))
        val presenter = createRoomListPresenter(
            client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })),
            featureFlagService = featureFlagService,
            spaceFiltersPresenter = Presenter { aSelectedSpaceFiltersState() },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { state ->
                state.contentState is RoomListContentState.Rooms && state.contentAsRooms().voiceChannels.showSections
            }.last()
            assertThat(state.contentAsRooms().summaries.map { it.isVoiceChannel }).containsExactly(false, true).inOrder()
            assertThat(state.contentAsRooms().voiceChannels.isEnabled).isTrue()

            featureFlagService.setFeatureEnabled(FeatureFlags.VoiceChannels, false)
            val disabledState = consumeItemsUntilPredicate { state ->
                state.contentState is RoomListContentState.Rooms && !state.contentAsRooms().voiceChannels.isEnabled
            }.last()
            assertThat(disabledState.contentAsRooms().voiceChannels.showSections).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - outside a space, no sections`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID_2, roomType = RoomType.Other(RoomType.CALL)))),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)),
        )
        val presenter = createRoomListPresenter(
            client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })),
            featureFlagService = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.VoiceChannels.key to true)),
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { state ->
                state.contentState is RoomListContentState.Rooms && state.contentAsRooms().voiceChannels.isEnabled
            }.last()
            assertThat(state.contentAsRooms().summaries.single().isVoiceChannel).isTrue()
            assertThat(state.contentAsRooms().voiceChannels.showSections).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - Lattice layout, the rooms of what the rail selects, in categories, voice channels with their own`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(
                listOf(
                    aRoomSummary(roomId = A_ROOM_ID),
                    aRoomSummary(roomId = A_ROOM_ID_2, roomType = RoomType.Other(RoomType.CALL)),
                )
            ),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(2)),
        )
        val presenter = createRoomListPresenter(
            client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })),
            featureFlagService = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.VoiceChannels.key to true)),
            spaceRailPresenter = Presenter {
                aSpaceRailState(
                    selection = RailSelection.Space(RoomId("!harbour:example.org")),
                    spaces = listOf(aRailSpace(id = "!harbour:example.org")),
                    selectedRoomIds = listOf(A_ROOM_ID, A_ROOM_ID_2),
                )
            },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { state ->
                state.contentState is RoomListContentState.Rooms &&
                    state.contentAsRooms().voiceChannels.isEnabled &&
                    state.contentAsRooms().channelList?.entries?.isNotEmpty() == true
            }.last()
            assertThat(roomList.currentFilter.value).isEqualTo(RoomListFilter.All(listOf(RoomListFilter.Identifiers(listOf(A_ROOM_ID, A_ROOM_ID_2)))))
            val channelList = state.contentAsRooms().channelList!!
            assertThat(channelList.isSpace).isTrue()
            assertThat(
                channelList.entries.map { entry ->
                    when (entry) {
                        is ChannelListEntry.Category -> entry.category.name
                        is ChannelListEntry.Room -> entry.summary.roomId.value
                    }
                }
            ).containsExactly(
                ChannelCategory.TextChannels.name,
                A_ROOM_ID.value,
                ChannelCategory.VoiceChannels.name,
                A_ROOM_ID_2.value,
            ).inOrder()
            // The categories are the titles: the voice channels of Labs keep their rows, without their own titles
            assertThat(state.contentAsRooms().voiceChannels.isEnabled).isTrue()
            assertThat(state.contentAsRooms().voiceChannels.showSections).isFalse()
            assertThat(state.railState.isEnabled).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - Lattice layout, until the rail knows the rooms of what it selects, no room is listed`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID))),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)),
        )
        val presenter = createRoomListPresenter(
            client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })),
            spaceRailPresenter = Presenter { aSpaceRailState(selectedRoomIds = null) },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { roomList.currentFilter.value == RoomListFilter.All(listOf(RoomListFilter.None)) }.last()
            assertThat(state.contentState).isInstanceOf(RoomListContentState.Skeleton::class.java)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - Lattice layout, after another space is selected, never a row of the space before`() = runTest {
        val harbourRooms = listOf(A_ROOM_ID, A_ROOM_ID_2)
        val bookClubRooms = listOf(A_ROOM_ID_3)
        val everyRoom = (harbourRooms + bookClubRooms).map { aRoomSummary(roomId = it) }
        val allRooms = FakeDynamicRoomList(
            summaries = MutableStateFlow(everyRoom),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(everyRoom.size)),
        )
        val roomListRows = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(
            summaries = roomListRows,
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(everyRoom.size)),
            // As the SDK's: the filter's rows come a moment after the filter
            updateFilterLambda = { filter ->
                backgroundScope.launch {
                    delay(50)
                    roomListRows.value = everyRoom.filter { it.roomId in filter.identifiers() }
                }
            },
        )
        val harbour = RoomId("!harbour:example.org")
        val bookClub = RoomId("!bookclub:example.org")
        val railState = MutableStateFlow(
            aSpaceRailState(
                selection = RailSelection.Space(harbour),
                spaces = listOf(aRailSpace(id = harbour.value), aRailSpace(id = bookClub.value, name = "Book club")),
                selectedRoomIds = harbourRooms,
            )
        )
        val presenter = createRoomListPresenter(
            client = FakeMatrixClient(
                roomListService = FakeRoomListService(
                    createRoomListLambda = { pageSize -> if (pageSize == Int.MAX_VALUE) allRooms else roomList },
                ),
            ),
            spaceRailPresenter = Presenter { railState.collectAsState().value },
        )
        presenter.test {
            consumeItemsUntilPredicate { it.listedRoomIds() == harbourRooms && roomListRows.value.size == harbourRooms.size }
            railState.value = railState.value.copy(
                selection = RailSelection.Space(bookClub),
                selectedRoomIds = bookClubRooms.toImmutableList(),
            )
            val inBookClub = consumeItemsUntilPredicate { state ->
                state.railState.selection == RailSelection.Space(bookClub) && roomListRows.value.map { it.roomId } == bookClubRooms
            } + consumeItemsUntilTimeout()
            val states = inBookClub.filter { it.railState.selection == RailSelection.Space(bookClub) }
            assertThat(states).isNotEmpty()
            states.forEach { state -> assertThat(state.listedRoomIds()).containsNoneIn(harbourRooms) }
            // The tap's own frame already has the Book club's room, from the session's list of all its rooms
            assertThat(states.first().listedRoomIds()).isEqualTo(bookClubRooms)
            assertThat(states.last().listedRoomIds()).isEqualTo(bookClubRooms)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - Classic layout, no channel list and Element X's space filter`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID))),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)),
        )
        val presenter = createRoomListPresenter(
            client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })),
            spaceRailPresenter = Presenter { aSpaceRailState(isEnabled = false, selectedRoomIds = null) },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { state -> state.contentState is RoomListContentState.Rooms }.last()
            assertThat(state.contentAsRooms().channelList).isNull()
            assertThat(roomList.currentFilter.value).isEqualTo(RoomListFilter.All(emptyList()))
            cancelAndIgnoreRemainingEvents()
        }
    }

    /** The rooms a state lists: its rows and its channel list's, which must be the same. */
    private fun RoomListState.listedRoomIds(): List<RoomId> {
        val rooms = contentState as? RoomListContentState.Rooms ?: return emptyList()
        val channelRoomIds = rooms.channelList?.entries.orEmpty().filterIsInstance<ChannelListEntry.Room>().map { it.summary.roomId }
        assertThat(channelRoomIds).containsExactlyElementsIn(rooms.summaries.map { it.roomId })
        return rooms.summaries.map { it.roomId }
    }

    private fun RoomListFilter.identifiers(): List<RoomId> =
        ((this as? RoomListFilter.All)?.filters?.firstOrNull() as? RoomListFilter.Identifiers)?.values.orEmpty()

    private fun createTestMarkRoomAsRead(
        client: MatrixClient,
        notificationCleaner: NotificationCleaner,
        sessionPreferencesStore: SessionPreferencesStore,
    ): MarkRoomAsRead = FakeMarkRoomAsRead { roomId ->
        notificationCleaner.clearMessagesForRoom(client.sessionId, roomId)
        val room = client.getRoom(roomId) ?: return@FakeMarkRoomAsRead Result.failure(IllegalStateException("Room not found"))
        room.use {
            it.setUnreadFlag(isUnread = false)
            val receiptType = if (sessionPreferencesStore.isSendPublicReadReceiptsEnabled().first()) {
                ReceiptType.READ
            } else {
                ReceiptType.READ_PRIVATE
            }
            it.markAsRead(receiptType)
        }
    }

    private fun TestScope.createRoomListPresenter(
        client: MatrixClient = FakeMatrixClient(),
        leaveRoomState: LeaveRoomState = aLeaveRoomState(),
        dateFormatter: DateFormatter = FakeDateFormatter(),
        roomLatestEventFormatter: RoomLatestEventFormatter = FakeRoomLatestEventFormatter(),
        sessionPreferencesStore: SessionPreferencesStore = InMemorySessionPreferencesStore(),
        analyticsService: AnalyticsService = FakeAnalyticsService(),
        filtersPresenter: Presenter<RoomListFiltersState> = Presenter { aRoomListFiltersState() },
        searchPresenter: Presenter<RoomListSearchState> = Presenter { aRoomListSearchState() },
        spaceFiltersPresenter: Presenter<SpaceFiltersState> = Presenter { aDisabledSpaceFiltersState() },
        acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState> = Presenter { anAcceptDeclineInviteState() },
        notificationCleaner: NotificationCleaner = FakeNotificationCleaner(),
        seenInvitesStore: SeenInvitesStore = InMemorySeenInvitesStore(),
        announcementService: AnnouncementService = FakeAnnouncementService(),
        // Voice channels are on by default; the tests that are not about them count their states without them.
        featureFlagService: FeatureFlagService = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.VoiceChannels.key to false)),
        markRoomAsRead: MarkRoomAsRead? = null,
        sessionStore: SessionStore = InMemorySessionStore(),
        elementCallEntryPoint: FakeElementCallEntryPoint = FakeElementCallEntryPoint(),
        callLiveStateProvider: FakeCallLiveStateProvider = FakeCallLiveStateProvider(),
        currentCallService: FakeCurrentCallService = FakeCurrentCallService(),
        spaceRailPresenter: Presenter<SpaceRailState> = Presenter { aSpaceRailState(isEnabled = false) },
    ) = RoomListPresenter(
        client = client,
        leaveRoomPresenter = { leaveRoomState },
        roomListDataSource = RoomListDataSource(
            roomListService = client.roomListService,
            roomListRoomSummaryFactory = aRoomListRoomSummaryFactory(
                dateFormatter = dateFormatter,
                roomLatestEventFormatter = roomLatestEventFormatter,
            ),
            coroutineDispatchers = testCoroutineDispatchers(),
            notificationSettingsService = client.notificationSettingsService,
            sessionCoroutineScope = backgroundScope,
            dateTimeObserver = FakeDateTimeObserver(),
            analyticsService = FakeAnalyticsService(),
        ),
        searchPresenter = searchPresenter,
        globalSearchPresenter = { aGlobalSearchState() },
        filtersPresenter = filtersPresenter,
        spaceFiltersPresenter = spaceFiltersPresenter,
        analyticsService = analyticsService,
        acceptDeclineInvitePresenter = acceptDeclineInvitePresenter,
        fullScreenIntentPermissionsPresenter = { aFullScreenIntentPermissionsState() },
        batteryOptimizationPresenter = { aBatteryOptimizationState() },
        markRoomAsRead = markRoomAsRead ?: createTestMarkRoomAsRead(
            client = client,
            notificationCleaner = notificationCleaner,
            sessionPreferencesStore = sessionPreferencesStore,
        ),
        seenInvitesStore = seenInvitesStore,
        announcementService = announcementService,
        coldStartWatcher = FakeAnalyticsColdStartWatcher(),
        featureFlagService = featureFlagService,
        sessionStore = sessionStore,
        voiceChannelsDataSource = VoiceChannelsDataSource(
            client = client,
            featureFlagService = featureFlagService,
            callLiveStateProvider = callLiveStateProvider,
            currentCallService = currentCallService,
        ),
        elementCallEntryPoint = elementCallEntryPoint,
        spaceRailPresenter = spaceRailPresenter,
    )
}
