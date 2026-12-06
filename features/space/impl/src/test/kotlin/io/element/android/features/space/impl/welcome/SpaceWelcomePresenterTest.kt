/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.welcome

import app.cash.turbine.TurbineTestContext
import com.google.common.truth.Truth.assertThat
import io.element.android.features.call.api.CallData
import io.element.android.features.call.test.FakeElementCallEntryPoint
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.api.room.join.JoinRoom
import io.element.android.libraries.matrix.api.welcome.LatticeWelcome
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeChannel
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.join.FakeJoinRoom
import io.element.android.libraries.matrix.test.spaces.FakeSpaceRoomList
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import io.element.android.libraries.matrix.ui.welcome.LatticeWelcomeSeen
import io.element.android.libraries.previewutils.room.aSpaceRoom
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import im.vector.app.features.analytics.plan.JoinedRoom as AnalyticsJoinedRoom

class SpaceWelcomePresenterTest {
    @Test
    fun `the first time, the welcome screen opens by itself and is marked as seen`() = runTest {
        val welcomeSeen = FakeLatticeWelcomeSeen(shouldShow = true)
        val presenter = createSpaceWelcomePresenter(welcomeSeen = welcomeSeen)
        presenter.test {
            val initial = awaitItem()
            assertThat(initial.welcome).isNull()
            assertThat(initial.isShown).isFalse()
            val shown = awaitUntil { it.isShown }
            assertThat(shown.welcome?.description).isEqualTo("Say hi, then show us yours.")
            assertThat(shown.welcome?.channels?.map { it.title }).containsExactly("Read the rules", "Say hello", "Hang out").inOrder()
            assertThat(shown.channelToOpen).isNull()
            advanceUntilIdle()
            assertThat(welcomeSeen.marked).containsExactly(SPACE_ID)
        }
    }

    @Test
    fun `seen already, it does not open by itself, and the menu opens it`() = runTest {
        val welcomeSeen = FakeLatticeWelcomeSeen(shouldShow = false)
        val presenter = createSpaceWelcomePresenter(welcomeSeen = welcomeSeen)
        presenter.test {
            val loaded = awaitUntil { it.welcome != null }
            assertThat(loaded.isShown).isFalse()
            loaded.eventSink(SpaceWelcomeEvent.Show)
            assertThat(awaitItem().isShown).isTrue()
            advanceUntilIdle()
            // Opened from the menu, it was seen already.
            assertThat(welcomeSeen.marked).isEmpty()
        }
    }

    @Test
    fun `while a call rings or a dialog is open, it does not open, and is not marked, so it opens next time`() = runTest {
        val welcomeSeen = FakeLatticeWelcomeSeen(shouldShow = true)
        val presenter = createSpaceWelcomePresenter(welcomeSeen = welcomeSeen, isInterrupted = true)
        presenter.test {
            val loaded = awaitUntil { it.welcome != null }
            assertThat(loaded.isShown).isFalse()
            advanceUntilIdle()
            expectNoEvents()
            assertThat(welcomeSeen.marked).isEmpty()
        }
    }

    @Test
    fun `without a welcome screen, nothing is shown, the menu has nothing to open, and nothing is marked`() = runTest {
        val welcomeSeen = FakeLatticeWelcomeSeen(shouldShow = true)
        val presenter = createSpaceWelcomePresenter(welcome = Result.success(null), welcomeSeen = welcomeSeen)
        presenter.test {
            val state = awaitItem()
            state.eventSink(SpaceWelcomeEvent.Show)
            advanceUntilIdle()
            expectNoEvents()
            assertThat(state.welcome).isNull()
            assertThat(state.isShown).isFalse()
            assertThat(welcomeSeen.shouldShowCalls).isEqualTo(0)
            assertThat(welcomeSeen.marked).isEmpty()
        }
    }

    @Test
    fun `a welcome screen that cannot be read is not shown, and not marked`() = runTest {
        val welcomeSeen = FakeLatticeWelcomeSeen(shouldShow = true)
        val presenter = createSpaceWelcomePresenter(welcome = Result.failure(IOException("Offline")), welcomeSeen = welcomeSeen)
        presenter.test {
            val state = awaitItem()
            advanceUntilIdle()
            expectNoEvents()
            assertThat(state.welcome).isNull()
            assertThat(welcomeSeen.marked).isEmpty()
        }
    }

    @Test
    fun `the channels' names and kinds come from the space's rooms`() = runTest {
        val presenter = createSpaceWelcomePresenter(spaceRoomList = aSpaceRoomListWithTheLounge(), voiceChannelsEnabled = true)
        presenter.test {
            val channels = awaitUntil { it.welcome != null }.welcome!!.channels
            // Not in the space's list (yet): no name, a text channel.
            assertThat(channels[0].name).isNull()
            assertThat(channels[0].kind).isEqualTo(ChannelKind.Text)
            assertThat(channels[0].emoji).isEqualTo("📜")
            assertThat(channels[1].name).isEqualTo("hello")
            assertThat(channels[1].kind).isEqualTo(ChannelKind.Text)
            assertThat(channels[2].name).isEqualTo("Lounge")
            assertThat(channels[2].kind).isEqualTo(ChannelKind.Voice)
            assertThat(channels[1].via).containsExactly("example.org", "example.net").inOrder()
            assertThat(channels.map { it.joinAction }.toSet()).containsExactly(AsyncAction.Uninitialized)
        }
    }

    @Test
    fun `without the voice channels of Labs, a call room is a text channel, and its row opens its chat`() = runTest {
        val joinRoom = FakeJoinRoom { _, _, _ -> Result.success(Unit) }
        val presenter = createSpaceWelcomePresenter(
            spaceRoomList = aSpaceRoomListWithTheLounge(),
            voiceChannelsEnabled = false,
            joinRoom = joinRoom,
            elementCallEntryPoint = FakeElementCallEntryPoint(startCallResult = { error("Should not join the call") }),
        )
        presenter.test {
            val shown = awaitUntil { state -> state.isShown && state.welcome!!.channels[2].name != null }
            assertThat(shown.welcome!!.channels[2].kind).isEqualTo(ChannelKind.Text)
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(LOUNGE))
            val opening = awaitUntil { it.channelToOpen != null }
            assertThat(opening.channelToOpen?.roomId).isEqualTo(LOUNGE)
        }
    }

    @Test
    fun `with the voice channels of Labs, a voice channel's row joins its call, and the sheet closes on the space`() = runTest {
        val calls = mutableListOf<CallData>()
        val client = FakeMatrixClient().apply {
            getRoomInfoLambda = { roomId ->
                Result.success(aRoomInfo(id = roomId, currentUserMembership = CurrentUserMembership.JOINED))
            }
        }
        val presenter = createSpaceWelcomePresenter(
            spaceRoomList = aSpaceRoomListWithTheLounge(),
            voiceChannelsEnabled = true,
            client = client,
            joinRoom = FakeJoinRoom { _, _, _ -> error("Should not join") },
            elementCallEntryPoint = FakeElementCallEntryPoint(startCallResult = { calls += it }),
        )
        presenter.test {
            val shown = awaitUntil { state -> state.isShown && state.welcome!!.channels[2].kind == ChannelKind.Voice }
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(LOUNGE))
            val closed = awaitUntil { !it.isShown }
            assertThat(closed.channelToOpen).isNull()
            assertThat(calls).containsExactly(
                CallData(sessionId = client.sessionId, roomId = LOUNGE, isAudioCall = true, isVoiceChannel = true)
            )
        }
    }

    @Test
    fun `a voice channel the user is not in is joined first, then its call`() = runTest {
        val calls = mutableListOf<CallData>()
        val joins = mutableListOf<RoomIdOrAlias>()
        val presenter = createSpaceWelcomePresenter(
            spaceRoomList = aSpaceRoomListWithTheLounge(),
            voiceChannelsEnabled = true,
            joinRoom = FakeJoinRoom { roomIdOrAlias, _, _ ->
                joins += roomIdOrAlias
                Result.success(Unit)
            },
            elementCallEntryPoint = FakeElementCallEntryPoint(startCallResult = { calls += it }),
        )
        presenter.test {
            val shown = awaitUntil { state -> state.isShown && state.welcome!!.channels[2].kind == ChannelKind.Voice }
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(LOUNGE))
            val closed = awaitUntil { !it.isShown }
            assertThat(closed.channelToOpen).isNull()
            assertThat(joins).containsExactly(LOUNGE.toRoomIdOrAlias())
            assertThat(calls.map { it.roomId }).containsExactly(LOUNGE)
        }
    }

    @Test
    fun `a channel the user is in opens at once, without joining, and the sheet closes`() = runTest {
        val client = FakeMatrixClient().apply {
            getRoomInfoLambda = { roomId ->
                Result.success(aRoomInfo(id = roomId, currentUserMembership = CurrentUserMembership.JOINED))
            }
        }
        val joinRoom = FakeJoinRoom { _, _, _ -> error("Should not join") }
        val presenter = createSpaceWelcomePresenter(client = client, joinRoom = joinRoom)
        presenter.test {
            val shown = awaitUntil { it.isShown }
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(RULES))
            val opening = awaitUntil { it.channelToOpen != null }
            assertThat(opening.channelToOpen?.roomId).isEqualTo(RULES)
            assertThat(opening.channelToOpen?.via).containsExactly("example.org")
            opening.eventSink(SpaceWelcomeEvent.ChannelOpened)
            val closed = awaitUntil { !it.isShown }
            assertThat(closed.channelToOpen).isNull()
        }
    }

    @Test
    fun `a channel the user is not in is joined through the space's via, with a spinner in its row, then opened`() = runTest {
        val joins = mutableListOf<Triple<RoomIdOrAlias, List<String>, AnalyticsJoinedRoom.Trigger>>()
        val joinRoom = FakeJoinRoom { roomIdOrAlias, serverNames, trigger ->
            joins += Triple(roomIdOrAlias, serverNames, trigger)
            Result.success(Unit)
        }
        val presenter = createSpaceWelcomePresenter(joinRoom = joinRoom)
        presenter.test {
            val shown = awaitUntil { it.isShown }
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(HELLO))
            val joining = awaitUntil { state -> state.welcome!!.channels.any { it.joinAction == AsyncAction.Loading } }
            assertThat(joining.welcome!!.channels.single { it.joinAction == AsyncAction.Loading }.roomId).isEqualTo(HELLO)
            // A second tap while it is joined does nothing.
            joining.eventSink(SpaceWelcomeEvent.OpenChannel(HELLO))
            val opening = awaitUntil { it.channelToOpen != null }
            assertThat(opening.channelToOpen?.roomId).isEqualTo(HELLO)
            assertThat(opening.channelToOpen?.joinAction).isEqualTo(AsyncAction.Uninitialized)
            assertThat(opening.isShown).isTrue()
            assertThat(joins).containsExactly(
                Triple(HELLO.toRoomIdOrAlias(), listOf("example.org", "example.net"), AnalyticsJoinedRoom.Trigger.SpaceHierarchy)
            )
            opening.eventSink(SpaceWelcomeEvent.ChannelOpened)
            val closed = awaitUntil { !it.isShown }
            assertThat(closed.channelToOpen).isNull()
        }
    }

    @Test
    fun `a failed join leaves the error under its row and the sheet open, and a tap tries again`() = runTest {
        var result: Result<Unit> = Result.failure(AN_EXCEPTION)
        val joinRoom = FakeJoinRoom { _, _, _ -> result }
        val presenter = createSpaceWelcomePresenter(joinRoom = joinRoom)
        presenter.test {
            val shown = awaitUntil { it.isShown }
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(HELLO))
            val failed = awaitUntil { state -> state.welcome!!.channels.any { it.joinAction is AsyncAction.Failure } }
            val hello = failed.welcome!!.channels.single { it.roomId == HELLO }
            assertThat(hello.joinAction).isEqualTo(AsyncAction.Failure(AN_EXCEPTION))
            assertThat(failed.isShown).isTrue()
            assertThat(failed.channelToOpen).isNull()
            // The other rows are untouched.
            assertThat(failed.welcome!!.channels.filter { it.roomId != HELLO }.map { it.joinAction }.toSet())
                .containsExactly(AsyncAction.Uninitialized)

            result = Result.success(Unit)
            failed.eventSink(SpaceWelcomeEvent.OpenChannel(HELLO))
            val opening = awaitUntil { it.channelToOpen != null }
            assertThat(opening.channelToOpen?.roomId).isEqualTo(HELLO)
        }
    }

    @Test
    fun `Got it closes the sheet and takes the errors with it, and the menu opens it again`() = runTest {
        val joinRoom = FakeJoinRoom { _, _, _ -> Result.failure(AN_EXCEPTION) }
        val presenter = createSpaceWelcomePresenter(joinRoom = joinRoom)
        presenter.test {
            val shown = awaitUntil { it.isShown }
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(HELLO))
            val failed = awaitUntil { state -> state.welcome!!.channels.any { it.joinAction is AsyncAction.Failure } }
            failed.eventSink(SpaceWelcomeEvent.Dismiss)
            // Closed, and no error is left.
            val closed = awaitUntil { state -> !state.isShown && state.welcome!!.channels.none { it.joinAction is AsyncAction.Failure } }
            assertThat(closed.welcome!!.channels.map { it.joinAction }.toSet()).containsExactly(AsyncAction.Uninitialized)
            closed.eventSink(SpaceWelcomeEvent.Show)
            assertThat(awaitItem().isShown).isTrue()
        }
    }

    @Test
    fun `a channel joined after the sheet was closed is not opened`() = runTest {
        val joinRoom = FakeJoinRoom { _, _, _ -> Result.success(Unit) }
        val presenter = createSpaceWelcomePresenter(joinRoom = joinRoom)
        presenter.test {
            val shown = awaitUntil { it.isShown }
            shown.eventSink(SpaceWelcomeEvent.OpenChannel(HELLO))
            val joining = awaitUntil { state -> state.welcome!!.channels.any { it.joinAction == AsyncAction.Loading } }
            joining.eventSink(SpaceWelcomeEvent.Dismiss)
            val closed = awaitUntil { state -> state.welcome!!.channels.none { it.joinAction == AsyncAction.Loading } }
            assertThat(closed.isShown).isFalse()
            assertThat(closed.channelToOpen).isNull()
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    private suspend fun TurbineTestContext<SpaceWelcomeState>.awaitUntil(predicate: (SpaceWelcomeState) -> Boolean): SpaceWelcomeState {
        return consumeItemsUntilPredicate(predicate = predicate).last()
    }

    private fun TestScope.createSpaceWelcomePresenter(
        welcome: Result<LatticeWelcome?> = Result.success(aWelcome()),
        welcomeSeen: FakeLatticeWelcomeSeen = FakeLatticeWelcomeSeen(shouldShow = true),
        isInterrupted: Boolean = false,
        spaceRoomList: FakeSpaceRoomList = FakeSpaceRoomList(spaceId = SPACE_ID),
        client: FakeMatrixClient = FakeMatrixClient(),
        joinRoom: JoinRoom = FakeJoinRoom { _, _, _ -> Result.success(Unit) },
        voiceChannelsEnabled: Boolean = false,
        elementCallEntryPoint: FakeElementCallEntryPoint = FakeElementCallEntryPoint(),
    ) = SpaceWelcomePresenter(
        spaceRoomList = spaceRoomList,
        client = client,
        welcomeSource = { spaceId ->
            assertThat(spaceId).isEqualTo(SPACE_ID)
            welcome
        },
        welcomeSeen = welcomeSeen,
        interruptions = { isInterrupted },
        joinRoom = joinRoom,
        featureFlagService = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.VoiceChannels.key to voiceChannelsEnabled)),
        elementCallEntryPoint = elementCallEntryPoint,
        sessionCoroutineScope = this,
    )
}

/** The space's list: `hello`, a room, and `Lounge`, a call room. */
private fun aSpaceRoomListWithTheLounge() = FakeSpaceRoomList(
    spaceId = SPACE_ID,
    initialSpaceRoomsValue = listOf(
        aSpaceRoom(roomId = HELLO, displayName = "hello", roomType = RoomType.Room),
        aSpaceRoom(roomId = LOUNGE, displayName = "Lounge", roomType = RoomType.Other(RoomType.CALL)),
    ),
)

private val SPACE_ID = RoomId("!harbour:example.org")
private val RULES = RoomId("!rules:example.org")
private val HELLO = RoomId("!hello:example.org")
private val LOUNGE = RoomId("!lounge:example.org")

private fun aWelcome() = LatticeWelcome(
    description = "Say hi, then show us yours.",
    channels = listOf(
        LatticeWelcomeChannel(roomId = RULES, title = "Read the rules", emoji = "📜", via = listOf("example.org")),
        LatticeWelcomeChannel(roomId = HELLO, title = "Say hello", emoji = null, via = listOf("example.org", "example.net")),
        LatticeWelcomeChannel(roomId = LOUNGE, title = "Hang out", emoji = null, via = listOf("example.org")),
    ),
)

private class FakeLatticeWelcomeSeen(
    private val shouldShow: Boolean,
) : LatticeWelcomeSeen {
    val marked = mutableListOf<RoomId>()
    var shouldShowCalls = 0
        private set

    override suspend fun markJoinedSpacesOnFirstStart() = Unit

    override suspend fun shouldShow(spaceId: RoomId): Boolean {
        shouldShowCalls++
        return shouldShow
    }

    override suspend fun markSeen(spaceId: RoomId) {
        marked += spaceId
    }
}
