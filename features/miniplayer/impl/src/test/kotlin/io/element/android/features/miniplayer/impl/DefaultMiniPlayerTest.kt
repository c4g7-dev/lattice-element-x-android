/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.MiniPlayerSource
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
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

    private fun TestScope.createMiniPlayer(client: FakeMatrixClient = FakeMatrixClient()) = DefaultMiniPlayer(
        matrixClient = client,
        sessionCoroutineScope = backgroundScope,
    ).also { runCurrent() }
}
