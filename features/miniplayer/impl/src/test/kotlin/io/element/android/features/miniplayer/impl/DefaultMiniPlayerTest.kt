/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.MiniPlayerPlace
import io.element.android.features.miniplayer.api.MiniPlayerSource
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.PlayerReport
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.features.miniplayer.api.VideoPosition
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultMiniPlayerTest {
    private val aVideo = MiniPlayerVideo(
        source = MiniPlayerSource.Embed(VideoEmbed.YouTube("aBc_12-xYz9", 0)),
        title = "Making bread at home",
        roomId = A_ROOM_ID,
        eventId = AN_EVENT_ID,
    )
    private val anotherVideo = aVideo.copy(source = MiniPlayerSource.Embed(VideoEmbed.Vimeo("123456", null)), roomId = A_ROOM_ID_2)
    private val aSentVideo = aVideo.copy(source = MiniPlayerSource.Media(MediaSource("mxc://example.org/harbour"), "video/mp4", "harbour.mp4"))

    @Test
    fun `it starts closed, and plays a video`() = runTest {
        val miniPlayer = createMiniPlayer()
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        miniPlayer.play(aVideo)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Playing(aVideo, isFullScreen = false))
    }

    @Test
    fun `one video at a time - starting another replaces the first`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.play(aVideo)
        miniPlayer.setFullScreen(true)
        miniPlayer.play(anotherVideo)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Playing(anotherVideo, isFullScreen = false))
    }

    @Test
    fun `a video can start over the whole screen, from its card's full screen button`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.play(aVideo, isFullScreen = true)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Playing(aVideo, isFullScreen = true))
        miniPlayer.setFullScreen(false)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Playing(aVideo, isFullScreen = false))
    }

    @Test
    fun `a Short is upright, other videos are not`() {
        val short = aVideo.copy(source = MiniPlayerSource.Embed(VideoEmbed.YouTube("aBc_12-xYz9", 0, isShort = true)))
        assertThat(short.isPortrait).isTrue()
        assertThat(aVideo.isPortrait).isFalse()
        assertThat(anotherVideo.isPortrait).isFalse()
    }

    @Test
    fun `full screen and back, and close`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.setFullScreen(true)
        // Nothing plays: nothing to show.
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        miniPlayer.play(aVideo)
        miniPlayer.setFullScreen(true)
        assertThat((miniPlayer.state.value as MiniPlayerState.Playing).isFullScreen).isTrue()
        miniPlayer.setFullScreen(false)
        assertThat((miniPlayer.state.value as MiniPlayerState.Playing).isFullScreen).isFalse()
        miniPlayer.close()
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
    }

    @Test
    fun `leaving the video's room closes it, leaving another room does not`() = runTest {
        val client = FakeMatrixClient()
        val miniPlayer = createMiniPlayer(client)
        miniPlayer.state.test {
            assertThat(awaitItem()).isEqualTo(MiniPlayerState.Closed)
            miniPlayer.play(aVideo)
            assertThat(awaitItem()).isInstanceOf(MiniPlayerState.Playing::class.java)
            client.roomMembershipObserver.notifyUserLeftRoom(A_ROOM_ID_2, isSpace = false, membershipBeforeLeft = CurrentUserMembership.JOINED)
            runCurrent()
            expectNoEvents()
            client.roomMembershipObserver.notifyUserLeftRoom(A_ROOM_ID, isSpace = false, membershipBeforeLeft = CurrentUserMembership.JOINED)
            assertThat(awaitItem()).isEqualTo(MiniPlayerState.Closed)
        }
    }

    @Test
    fun `back to the message knows the room and the message`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.play(aVideo)
        val video = (miniPlayer.state.value as MiniPlayerState.Playing).video
        assertThat(video.roomId).isEqualTo(A_ROOM_ID)
        assertThat(video.eventId).isEqualTo(AN_EVENT_ID)
    }

    @Test
    fun `a card's video plays in its card, and its pop-out button puts it in the window from where it is`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aVideo)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Playing(aVideo, isFullScreen = false, place = MiniPlayerPlace.Card))
        miniPlayer.playingAt(42.5)
        miniPlayer.popOut(aVideo)
        assertThat(miniPlayer.state.value).isEqualTo(
            MiniPlayerState.Playing(aVideo, isFullScreen = false, place = MiniPlayerPlace.Window, startSeconds = 42.5)
        )
        // Gone from its card as it goes to the window: nothing more happens
        miniPlayer.leaveCard(aVideo.key, hasLeftChat = false)
        assertThat(miniPlayer.playing().place).isEqualTo(MiniPlayerPlace.Window)
    }

    @Test
    fun `the pop-out button of a card whose video does not play plays it in the window, from where it was left`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.popOut(aVideo)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Playing(aVideo, isFullScreen = false, place = MiniPlayerPlace.Window))
        miniPlayer.pausedAt(75.0)
        miniPlayer.close()
        miniPlayer.popOut(aVideo)
        assertThat(miniPlayer.playing().startSeconds).isEqualTo(75.0)
    }

    @Test
    fun `bring back puts the video in the window back in its card, from where it is`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aVideo)
        miniPlayer.popOut(aVideo)
        miniPlayer.setFullScreen(true)
        miniPlayer.playingAt(130.0)
        miniPlayer.bringBack()
        assertThat(miniPlayer.state.value).isEqualTo(
            MiniPlayerState.Playing(aVideo, isFullScreen = false, place = MiniPlayerPlace.Card, startSeconds = 130.0)
        )
        // In its card, it is not full screen nor in the window
        miniPlayer.setFullScreen(true)
        miniPlayer.bringBack()
        assertThat(miniPlayer.playing().isFullScreen).isFalse()
        assertThat(miniPlayer.playing().place).isEqualTo(MiniPlayerPlace.Card)
    }

    @Test
    fun `a video sent in the room stays in the window - no card plays it`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aSentVideo)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        miniPlayer.play(aSentVideo)
        miniPlayer.bringBack()
        assertThat(miniPlayer.playing().place).isEqualTo(MiniPlayerPlace.Window)
        miniPlayer.report(aSentVideo.key, PlayerReport(seconds = 30.0, durationSeconds = 60.0, isPlaying = false))
        // At its end, it stays in the window, as before
        miniPlayer.report(aSentVideo.key, PlayerReport(seconds = 60.0, durationSeconds = 60.0, isPlaying = false, hasEnded = true))
        assertThat(miniPlayer.playing().video).isEqualTo(aSentVideo)
        miniPlayer.close()
        assertThat(miniPlayer.positions.value).isEmpty()
    }

    @Test
    fun `leaving the chat of a playing video pauses it - it stops, and keeps where it was`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aVideo)
        miniPlayer.playingAt(61.2, durationSeconds = 300.0)
        miniPlayer.leaveCard(aVideo.key, hasLeftChat = true)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        assertThat(miniPlayer.positions.value).isEqualTo(mapOf(aVideo.key to VideoPosition(61.2, 300.0)))
        // Played again, it goes on from there
        miniPlayer.playInCard(aVideo)
        assertThat(miniPlayer.playing().startSeconds).isEqualTo(61.2)
    }

    @Test
    fun `leaving the chat of a paused video only keeps where it was, also with the setting on`() = runTest {
        for (popOutOnLeave in listOf(false, true)) {
            val miniPlayer = createMiniPlayer(popOutOnLeave = popOutOnLeave)
            miniPlayer.playInCard(aVideo)
            miniPlayer.pausedAt(12.0)
            miniPlayer.leaveCard(aVideo.key, hasLeftChat = true)
            assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
            assertThat(miniPlayer.positions.value[aVideo.key]?.seconds).isEqualTo(12.0)
        }
    }

    @Test
    fun `with the setting on, leaving the chat of a playing video puts it in the window, where it stays`() = runTest {
        val miniPlayer = createMiniPlayer(popOutOnLeave = true)
        miniPlayer.playInCard(aVideo)
        miniPlayer.playingAt(90.0)
        miniPlayer.leaveCard(aVideo.key, hasLeftChat = true)
        assertThat(miniPlayer.state.value).isEqualTo(
            MiniPlayerState.Playing(aVideo, isFullScreen = false, place = MiniPlayerPlace.Window, startSeconds = 90.0)
        )
        // No card has it any more: back in its chat, it stays in the window until brought back
        miniPlayer.leaveCard(aVideo.key, hasLeftChat = false)
        assertThat(miniPlayer.playing().place).isEqualTo(MiniPlayerPlace.Window)
    }

    @Test
    fun `with the setting on, a video whose player has said nothing never goes to the window`() = runTest {
        val miniPlayer = createMiniPlayer(popOutOnLeave = true)
        miniPlayer.playInCard(aVideo)
        miniPlayer.leaveCard(aVideo.key, hasLeftChat = true)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        // Not known to have gone anywhere: nothing kept
        assertThat(miniPlayer.positions.value).isEmpty()
    }

    @Test
    fun `with the setting on, a playing video scrolled out of the timeline stops - only leaving its chat pops it out`() = runTest {
        val miniPlayer = createMiniPlayer(popOutOnLeave = true)
        miniPlayer.playInCard(aVideo)
        miniPlayer.playingAt(33.0)
        miniPlayer.leaveCard(aVideo.key, hasLeftChat = false)
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        assertThat(miniPlayer.positions.value[aVideo.key]?.seconds).isEqualTo(33.0)
    }

    @Test
    fun `closing the window keeps where the video was, for its card`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aVideo)
        miniPlayer.popOut(aVideo)
        miniPlayer.playingAt(200.0, durationSeconds = 640.0)
        miniPlayer.close()
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        assertThat(miniPlayer.positions.value).isEqualTo(mapOf(aVideo.key to VideoPosition(200.0, 640.0)))
    }

    @Test
    fun `a video played to its end stops, and starts from the beginning next time`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aVideo)
        miniPlayer.playingAt(50.0)
        miniPlayer.close()
        miniPlayer.playInCard(aVideo)
        miniPlayer.report(aVideo.key, PlayerReport(seconds = 600.0, durationSeconds = 600.0, isPlaying = false, hasEnded = true))
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
        assertThat(miniPlayer.positions.value).isEmpty()
    }

    @Test
    fun `another video replaces the one playing, which keeps where it was`() = runTest {
        val miniPlayer = createMiniPlayer()
        val second = aVideo.copy(eventId = AN_EVENT_ID_2)
        miniPlayer.playInCard(aVideo)
        miniPlayer.playingAt(20.0)
        miniPlayer.playInCard(second)
        assertThat(miniPlayer.playing().video).isEqualTo(second)
        assertThat(miniPlayer.playing().startSeconds).isNull()
        assertThat(miniPlayer.positions.value.keys).containsExactly(aVideo.key)
        // What the first one's player still says is not the second one's
        miniPlayer.playingAt(25.0)
        miniPlayer.leaveCard(second.key, hasLeftChat = true)
        assertThat(miniPlayer.positions.value.keys).containsExactly(aVideo.key)
        assertThat(miniPlayer.positions.value[aVideo.key]?.seconds).isEqualTo(20.0)
    }

    @Test
    fun `a player started further on is not taken at its word while it loads`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aVideo)
        miniPlayer.pausedAt(80.0)
        miniPlayer.popOut(aVideo)
        // The window's player, loading: at 0, not playing yet
        miniPlayer.pausedAt(0.0)
        miniPlayer.bringBack()
        assertThat(miniPlayer.playing().startSeconds).isEqualTo(80.0)
    }

    @Test
    fun `the card's full screen button goes on over the whole screen from where its video is`() = runTest {
        val miniPlayer = createMiniPlayer()
        miniPlayer.playInCard(aVideo)
        miniPlayer.playingAt(15.0)
        miniPlayer.play(aVideo, isFullScreen = true)
        assertThat(miniPlayer.state.value).isEqualTo(
            MiniPlayerState.Playing(aVideo, isFullScreen = true, place = MiniPlayerPlace.Window, startSeconds = 15.0)
        )
    }

    @Test
    fun `only the latest positions are kept`() = runTest {
        val miniPlayer = createMiniPlayer()
        val videos = (0..MAX_KEPT_POSITIONS).map { aVideo.copy(eventId = EventId("\$event$it")) }
        for (video in videos) {
            miniPlayer.playInCard(video)
            miniPlayer.playingAt(10.0, video = video)
            miniPlayer.close()
        }
        assertThat(miniPlayer.positions.value).hasSize(MAX_KEPT_POSITIONS)
        assertThat(miniPlayer.positions.value).doesNotContainKey(videos.first().key)
        assertThat(miniPlayer.positions.value).containsKey(videos.last().key)
    }

    @Test
    fun `leaving the video's room closes it, also in its card`() = runTest {
        val client = FakeMatrixClient()
        val miniPlayer = createMiniPlayer(client)
        miniPlayer.playInCard(aVideo)
        client.roomMembershipObserver.notifyUserLeftRoom(A_ROOM_ID, isSpace = false, membershipBeforeLeft = CurrentUserMembership.JOINED)
        runCurrent()
        assertThat(miniPlayer.state.value).isEqualTo(MiniPlayerState.Closed)
    }

    @Test
    fun `the keys of videos tell their messages and their videos apart`() {
        assertThat(aVideo.key).isEqualTo(MiniPlayerVideo.keyOf(AN_EVENT_ID, VideoEmbed.YouTube("aBc_12-xYz9", 0)))
        // The same video from another start time is the same video
        assertThat(aVideo.key).isEqualTo(MiniPlayerVideo.keyOf(AN_EVENT_ID, VideoEmbed.YouTube("aBc_12-xYz9", 90)))
        assertThat(aVideo.key).isNotEqualTo(aVideo.copy(eventId = AN_EVENT_ID_2).key)
        assertThat(aVideo.key).isNotEqualTo(anotherVideo.key)
        assertThat(aSentVideo.key).isNotEqualTo(aVideo.key)
    }

    private fun TestScope.createMiniPlayer(
        client: FakeMatrixClient = FakeMatrixClient(),
        popOutOnLeave: Boolean = false,
    ) = DefaultMiniPlayer(
        matrixClient = client,
        sessionPreferencesStore = InMemorySessionPreferencesStore(
            linkPreviewSettings = LinkPreviewSettings(popOutPlayingVideoOnLeave = popOutOnLeave),
        ),
        sessionCoroutineScope = backgroundScope,
    ).also { runCurrent() }

    private fun DefaultMiniPlayer.playing() = state.value as MiniPlayerState.Playing

    private fun DefaultMiniPlayer.playingAt(seconds: Double, durationSeconds: Double? = 600.0, video: MiniPlayerVideo = aVideo) =
        report(video.key, PlayerReport(seconds = seconds, durationSeconds = durationSeconds, isPlaying = true))

    private fun DefaultMiniPlayer.pausedAt(seconds: Double, durationSeconds: Double? = 600.0, video: MiniPlayerVideo = aVideo) =
        report(video.key, PlayerReport(seconds = seconds, durationSeconds = durationSeconds, isPlaying = false))
}
