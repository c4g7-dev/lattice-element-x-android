/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.space.impl.root

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.createroom.api.CreateRoomEntryPoint
import io.element.android.features.space.impl.R
import io.element.android.features.space.impl.welcome.SpaceWelcomeEvent
import io.element.android.features.space.impl.welcome.aSpaceWelcomeChannel
import io.element.android.features.space.impl.welcome.aSpaceWelcomeState
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.api.spaces.SpaceRoom
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_NAME
import io.element.android.libraries.matrix.test.A_ROOM_TOPIC
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelsState
import io.element.android.libraries.matrix.ui.components.channels.aVoiceChannelParticipant
import io.element.android.libraries.previewutils.room.aSpaceRoom
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EnsureNeverCalledWithTwoParams
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.ensureCalledOnceWithParam
import io.element.android.tests.testutils.ensureCalledOnceWithTwoParams
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.pressBack
import io.element.android.tests.testutils.pressBackKey
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Test
import org.robolectric.annotation.Config

class SpaceViewTest : RobolectricTest() {
    @Test
    fun `clicking on back invokes the expected callback`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<SpaceEvent>(expectEvents = false)
        ensureCalledOnce {
            setSpaceView(
                aSpaceState(
                    hasMoreToLoad = false,
                    eventSink = eventsRecorder,
                ),
                onBackClick = it,
            )
            pressBack()
        }
    }

    @Test
    fun `clicking on a room name invokes the expected callback`() = runAndroidComposeUiTest {
        val aSpaceRoom = aSpaceRoom(roomId = A_ROOM_ID, displayName = A_ROOM_NAME)
        val eventsRecorder = EventsRecorder<SpaceEvent>(expectEvents = false)
        ensureCalledOnceWithParam(aSpaceRoom) {
            setSpaceView(
                aSpaceState(
                    children = listOf(aSpaceRoom),
                    hasMoreToLoad = false,
                    eventSink = eventsRecorder,
                ),
                onRoomClick = it,
            )
            onNodeWithText(A_ROOM_NAME).performClick()
        }
    }

    @Test
    fun `clicking on Join room emits the expected Event`() = runAndroidComposeUiTest {
        val aSpaceRoom = aSpaceRoom(roomId = A_ROOM_ID, state = null)
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                children = listOf(aSpaceRoom),
                hasMoreToLoad = false,
                eventSink = eventsRecorder,
            ),
        )
        clickOn(CommonStrings.action_join)
        eventsRecorder.assertSingle(SpaceEvent.Join(aSpaceRoom))
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `clicking on accept invite emits the expected Event`() = runAndroidComposeUiTest {
        val aSpaceRoom = aSpaceRoom(roomId = A_ROOM_ID, state = CurrentUserMembership.INVITED)
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                hasMoreToLoad = false,
                children = listOf(aSpaceRoom),
                eventSink = eventsRecorder,
            ),
        )
        clickOn(CommonStrings.action_accept)
        eventsRecorder.assertSingle(SpaceEvent.AcceptInvite(aSpaceRoom))
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `clicking on decline invite emits the expected Event`() = runAndroidComposeUiTest {
        val aSpaceRoom = aSpaceRoom(roomId = A_ROOM_ID, state = CurrentUserMembership.INVITED)
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                hasMoreToLoad = false,
                children = listOf(aSpaceRoom),
                eventSink = eventsRecorder,
            ),
        )
        clickOn(CommonStrings.action_decline)
        eventsRecorder.assertSingle(SpaceEvent.DeclineInvite(aSpaceRoom))
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `clicking on topic emits the expected Event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                spaceInfo = aRoomInfo(topic = A_ROOM_TOPIC),
                hasMoreToLoad = false,
                eventSink = eventsRecorder,
            )
        )
        onNodeWithText(A_ROOM_TOPIC).performClick()
        eventsRecorder.assertSingle(SpaceEvent.ShowTopicViewer(A_ROOM_TOPIC))
    }

    @Test
    fun `clicking back in manage mode emits ExitManageMode event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                hasMoreToLoad = false,
                isManageMode = true,
                eventSink = eventsRecorder,
            )
        )
        pressBackKey()
        eventsRecorder.assertSingle(SpaceEvent.ExitManageMode)
    }

    @Test
    fun `clicking on room in manage mode emits ToggleRoomSelection event`() = runAndroidComposeUiTest {
        val aSpaceRoom = aSpaceRoom(roomId = A_ROOM_ID, displayName = A_ROOM_NAME)
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                children = listOf(aSpaceRoom),
                hasMoreToLoad = false,
                isManageMode = true,
                eventSink = eventsRecorder,
            )
        )
        onNodeWithText(A_ROOM_NAME).performClick()
        eventsRecorder.assertSingle(SpaceEvent.ToggleRoomSelection(A_ROOM_ID))
    }

    @Test
    fun `clicking remove button emits RemoveSelectedRooms event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                children = listOf(aSpaceRoom(roomId = A_ROOM_ID)),
                hasMoreToLoad = false,
                isManageMode = true,
                selectedRoomIds = setOf(A_ROOM_ID),
                eventSink = eventsRecorder,
            )
        )
        clickOn(CommonStrings.action_remove)
        eventsRecorder.assertSingle(SpaceEvent.RemoveSelectedRooms)
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `clicking confirm in removal dialog emits ConfirmRoomRemoval event`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                children = listOf(aSpaceRoom(roomId = A_ROOM_ID)),
                hasMoreToLoad = false,
                isManageMode = true,
                selectedRoomIds = setOf(A_ROOM_ID),
                removeRoomsAction = AsyncAction.ConfirmingNoParams,
                eventSink = eventsRecorder,
            )
        )
        // Click on the Remove button in the confirmation dialog
        clickOn(CommonStrings.action_remove, inDialog = true)
        eventsRecorder.assertSingle(SpaceEvent.ConfirmRoomRemoval)
    }

    @Test
    fun `clicking create room button calls the expected callback`() = runAndroidComposeUiTest {
        val onCreateRoomClick = lambdaRecorder<Unit> { }
        setSpaceView(
            aSpaceState(
                children = emptyList(),
                hasMoreToLoad = false,
                isManageMode = true,
                canManageRooms = true,
            ),
            onCreateRoomClick = onCreateRoomClick,
        )
        clickOn(CommonStrings.action_create_room)
        onCreateRoomClick.assertions().isCalledOnce()
    }

    @Test
    fun `a tap on a joined voice channel joins its call, a long press opens its chat`() = runAndroidComposeUiTest {
        val lounge = aSpaceRoom(
            roomId = A_ROOM_ID,
            displayName = "Lounge",
            roomType = RoomType.Other(RoomType.CALL),
            state = CurrentUserMembership.JOINED,
        )
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        ensureCalledOnceWithParam(lounge) {
            setSpaceView(
                aSpaceState(
                    children = listOf(lounge),
                    hasMoreToLoad = false,
                    showChannels = true,
                    eventSink = eventsRecorder,
                ),
                onRoomClick = it,
            )
            onNodeWithText("Voice channels").assertExists()
            onNodeWithText("Lounge").performClick()
            onNodeWithText("Lounge").performTouchInput { longClick() }
        }
        eventsRecorder.assertSingle(SpaceEvent.JoinVoiceChannel(A_ROOM_ID))
    }

    @Test
    fun `who is in a voice channel's call is listed under it, as in the room list`() = runAndroidComposeUiTest {
        val lounge = aSpaceRoom(
            roomId = A_ROOM_ID,
            displayName = "Lounge",
            roomType = RoomType.Other(RoomType.CALL),
            state = CurrentUserMembership.JOINED,
        )
        val music = aSpaceRoom(
            roomId = A_ROOM_ID_2,
            displayName = "Music",
            roomType = RoomType.Other(RoomType.CALL),
            state = CurrentUserMembership.JOINED,
        )
        val eventsRecorder = EventsRecorder<SpaceEvent>()
        setSpaceView(
            aSpaceState(
                children = listOf(lounge, music),
                hasMoreToLoad = false,
                showChannels = true,
                voiceChannels = VoiceChannelsState(
                    isEnabled = true,
                    showSections = false,
                    connectedRoomId = null,
                    participants = persistentMapOf(
                        A_ROOM_ID to persistentListOf(
                            aVoiceChannelParticipant("@ada:example.org", "Ada"),
                            aVoiceChannelParticipant("@bob:example.org", "Bob", isMuted = true),
                        ),
                    ),
                ),
                eventSink = eventsRecorder,
            ),
        )
        onNodeWithContentDescription("Ada").assertExists()
        onNodeWithContentDescription("Bob", substring = true).assertExists()
        // A tap on the people joins the channel, as one on its name.
        onNodeWithContentDescription("Ada").performClick()
        eventsRecorder.assertSingle(SpaceEvent.JoinVoiceChannel(A_ROOM_ID))
    }

    @Test
    fun `without the voice channels of Labs, a tap on a call room opens it`() = runAndroidComposeUiTest {
        val lounge = aSpaceRoom(
            roomId = A_ROOM_ID,
            displayName = "Lounge",
            roomType = RoomType.Other(RoomType.CALL),
            state = CurrentUserMembership.JOINED,
        )
        val eventsRecorder = EventsRecorder<SpaceEvent>(expectEvents = false)
        ensureCalledOnceWithParam(lounge) {
            setSpaceView(
                aSpaceState(
                    children = listOf(lounge),
                    hasMoreToLoad = false,
                    eventSink = eventsRecorder,
                ),
                onRoomClick = it,
            )
            onNodeWithText("Voice channels").assertDoesNotExist()
            onNodeWithText("Lounge").performClick()
        }
    }

    @Test
    fun `clicking add existing room button calls the expected callback`() = runAndroidComposeUiTest {
        val onAddRoomClick = lambdaRecorder<Unit> { }
        setSpaceView(
            aSpaceState(
                children = emptyList(),
                hasMoreToLoad = false,
                isManageMode = true,
                canManageRooms = true,
            ),
            onAddRoomClick = onAddRoomClick,
        )
        clickOn(CommonStrings.action_add_existing_rooms)
        onAddRoomClick.assertions().isCalledOnce()
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `Lattice - the welcome screen lists its channels, a tap on one opens it, Got it closes it`() = runAndroidComposeUiTest {
        val welcomeEvents = EventsRecorder<SpaceWelcomeEvent>()
        setSpaceView(
            aSpaceState(
                hasMoreToLoad = false,
                welcomeState = aSpaceWelcomeState(eventSink = welcomeEvents),
            ),
        )
        onNodeWithText("Welcome to A Space!").assertExists()
        onNodeWithText("Say hello").performClick()
        clickOn(R.string.lattice_space_welcome_got_it)
        // The sheet slides away first.
        waitForIdle()
        welcomeEvents.assertList(
            listOf(
                SpaceWelcomeEvent.OpenChannel(RoomId("!hello:example.org")),
                SpaceWelcomeEvent.Dismiss,
            )
        )
    }

    @Test
    fun `Lattice - a channel joined from the welcome screen is opened, and the welcome screen told so`() = runAndroidComposeUiTest {
        val welcomeEvents = EventsRecorder<SpaceWelcomeEvent>()
        val channel = aSpaceWelcomeChannel()
        ensureCalledOnceWithTwoParams<RoomId, List<String>>(channel.roomId, listOf("example.org")) {
            setSpaceView(
                aSpaceState(
                    hasMoreToLoad = false,
                    welcomeState = aSpaceWelcomeState(isShown = false, channelToOpen = channel, eventSink = welcomeEvents),
                ),
                onWelcomeChannelClick = it,
            )
        }
        welcomeEvents.assertSingle(SpaceWelcomeEvent.ChannelOpened)
    }
}

private fun AndroidComposeUiTest<ComponentActivity>.setSpaceView(
    state: SpaceState,
    onBackClick: () -> Unit = EnsureNeverCalled(),
    onRoomClick: (SpaceRoom) -> Unit = EnsureNeverCalledWithParam(),
    onShareSpace: () -> Unit = EnsureNeverCalled(),
    onLeaveSpaceClick: () -> Unit = EnsureNeverCalled(),
    onSettingsClick: () -> Unit = EnsureNeverCalled(),
    onViewMembersClick: () -> Unit = EnsureNeverCalled(),
    onCreateRoomClick: () -> Unit = EnsureNeverCalled(),
    onAddRoomClick: () -> Unit = EnsureNeverCalled(),
    onCreateChannelClick: (CreateRoomEntryPoint.Channel) -> Unit = EnsureNeverCalledWithParam(),
    onWelcomeChannelClick: (RoomId, List<String>) -> Unit = EnsureNeverCalledWithTwoParams(),
    onInvitePeopleClick: () -> Unit = EnsureNeverCalled(),
    acceptDeclineInviteView: @Composable () -> Unit = {},
) {
    setContent {
        SpaceView(
            state = state,
            onBackClick = onBackClick,
            onRoomClick = onRoomClick,
            onShareSpace = onShareSpace,
            onLeaveSpaceClick = onLeaveSpaceClick,
            onSettingsClick = onSettingsClick,
            onViewMembersClick = onViewMembersClick,
            onAddRoomClick = onAddRoomClick,
            acceptDeclineInviteView = acceptDeclineInviteView,
            onCreateRoomClick = onCreateRoomClick,
            onCreateChannelClick = onCreateChannelClick,
            onWelcomeChannelClick = onWelcomeChannelClick,
            onInvitePeopleClick = onInvitePeopleClick,
        )
    }
}
