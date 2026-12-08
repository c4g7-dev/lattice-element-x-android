/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.MiniPlayerHost
import io.element.android.features.miniplayer.api.MiniPlayerPlace
import io.element.android.features.miniplayer.api.MiniPlayerSource
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.features.miniplayer.api.VideoPosition
import io.element.android.features.miniplayer.test.FakeMiniPlayer
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TimelineLinkPreviewsTest {
    private val defaults = LinkPreviewSettings()
    private val bundled = aLinkPreview(url = "https://example.org/a", title = "Bundled")
    private val fromServer = """{"og:title":"From the server"}"""

    @Test
    fun `the privacy rules`() {
        val off = defaults.copy(showPreviews = false)
        val serverInEncrypted = defaults.copy(onlySenderPreviewsInEncryptedRooms = false)
        assertThat(linkPreviewSource(off, isEncrypted = false, hasBundle = true)).isEqualTo(LinkPreviewSource.None)
        assertThat(linkPreviewSource(defaults, isEncrypted = true, hasBundle = true)).isEqualTo(LinkPreviewSource.Bundled)
        assertThat(linkPreviewSource(defaults, isEncrypted = false, hasBundle = true)).isEqualTo(LinkPreviewSource.Bundled)
        assertThat(linkPreviewSource(defaults, isEncrypted = false, hasBundle = false)).isEqualTo(LinkPreviewSource.Homeserver)
        // By default, no server learns the links of an encrypted chat.
        assertThat(linkPreviewSource(defaults, isEncrypted = true, hasBundle = false)).isEqualTo(LinkPreviewSource.None)
        assertThat(linkPreviewSource(serverInEncrypted, isEncrypted = true, hasBundle = false)).isEqualTo(LinkPreviewSource.Homeserver)
    }

    @Test
    fun `in an encrypted room, only the bundled preview, and the homeserver is never asked`() = runTest {
        val client = FakeMatrixClient().apply { getUrlPreviewLambda = { error("The homeserver must not be asked") } }
        val previews = createPreviews(client, isEncrypted = true)
        assertThat(previews.load(TimelineItemLinkPreview("https://example.org/a", bundled), defaults)).isEqualTo(bundled)
        assertThat(previews.load(TimelineItemLinkPreview("https://example.org/b", null), defaults)).isNull()
        assertThat(previews.cached(TimelineItemLinkPreview("https://example.org/a", bundled), defaults)).isEqualTo(bundled)
    }

    @Test
    fun `in an unencrypted room, the homeserver's preview, fetched once`() = runTest {
        var calls = 0
        val client = FakeMatrixClient().apply {
            getUrlPreviewLambda = {
                calls++
                Result.success(fromServer)
            }
        }
        val previews = createPreviews(client, isEncrypted = false)
        val link = TimelineItemLinkPreview("https://example.org/b", null)
        assertThat(previews.cached(link, defaults)).isNull()
        assertThat(previews.load(link, defaults)?.title).isEqualTo("From the server")
        assertThat(previews.load(link, defaults)?.title).isEqualTo("From the server")
        assertThat(previews.cached(link, defaults)?.title).isEqualTo("From the server")
        assertThat(calls).isEqualTo(1)
    }

    @Test
    fun `a failure is tried again`() = runTest {
        var result = Result.failure<String?>(IllegalStateException("offline"))
        val client = FakeMatrixClient().apply { getUrlPreviewLambda = { result } }
        val previews = createPreviews(client, isEncrypted = false)
        val link = TimelineItemLinkPreview("https://example.org/b", null)
        assertThat(previews.load(link, defaults)).isNull()
        result = Result.success(fromServer)
        assertThat(previews.load(link, defaults)?.title).isEqualTo("From the server")
    }

    @Test
    fun `with the setting, the homeserver makes previews in an encrypted room too`() = runTest {
        val client = FakeMatrixClient().apply { getUrlPreviewLambda = { Result.success(fromServer) } }
        val previews = createPreviews(client, isEncrypted = true)
        val settings = defaults.copy(onlySenderPreviewsInEncryptedRooms = false)
        assertThat(previews.load(TimelineItemLinkPreview("https://example.org/b", null), settings)?.title).isEqualTo("From the server")
    }

    @Test
    fun `previews off, nothing`() = runTest {
        val previews = createPreviews(FakeMatrixClient(), isEncrypted = false)
        val off = defaults.copy(showPreviews = false)
        assertThat(previews.load(TimelineItemLinkPreview("https://example.org/a", bundled), off)).isNull()
    }

    @Test
    fun `hiding the cards of a message, and playing a video in the mini player`() = runTest {
        val miniPlayer = FakeMiniPlayer()
        val previews = createPreviews(FakeMatrixClient(), isEncrypted = false, miniPlayer = miniPlayer)
        previews.hide(AN_EVENT_ID)
        assertThat(previews.hiddenEventIds.value).containsExactly(AN_EVENT_ID)
        val video = VideoEmbed.YouTube("aBc_12-xYz9", 0)
        previews.play(video, "Bread", AN_EVENT_ID)
        val played = miniPlayer.played.single()
        assertThat(played.source).isEqualTo(MiniPlayerSource.Embed(video))
        assertThat(played.roomId).isEqualTo(A_ROOM_ID)
        assertThat(played.eventId).isEqualTo(AN_EVENT_ID)
        assertThat(miniPlayer.state.value).isInstanceOf(MiniPlayerState.Playing::class.java)
        assertThat((miniPlayer.state.value as MiniPlayerState.Playing).isFullScreen).isFalse()
    }

    @Test
    fun `a card's full screen button plays its video over the whole screen at once`() = runTest {
        val miniPlayer = FakeMiniPlayer()
        val previews = createPreviews(FakeMatrixClient(), isEncrypted = false, miniPlayer = miniPlayer)
        val short = VideoEmbed.YouTube("aBc_12-xYz9", 0, isShort = true)
        previews.play(short, "Three knots", AN_EVENT_ID, isFullScreen = true)
        val playing = miniPlayer.state.value as MiniPlayerState.Playing
        assertThat(playing.isFullScreen).isTrue()
        assertThat(playing.video.isPortrait).isTrue()
    }

    @Test
    fun `a card's video plays in the card, pops out into the mini player, and comes back`() = runTest {
        val miniPlayer = FakeMiniPlayer()
        val previews = createPreviews(FakeMatrixClient(), isEncrypted = false, miniPlayer = miniPlayer)
        val video = VideoEmbed.YouTube("aBc_12-xYz9", 0)
        previews.playInCard(video, "Bread", AN_EVENT_ID)
        val inCard = previews.player.value as MiniPlayerState.Playing
        assertThat(inCard.place).isEqualTo(MiniPlayerPlace.Card)
        assertThat(inCard.video.key).isEqualTo(MiniPlayerVideo.keyOf(AN_EVENT_ID, video))
        assertThat(inCard.video.roomId).isEqualTo(A_ROOM_ID)
        previews.popOut(video, "Bread", AN_EVENT_ID)
        assertThat(miniPlayer.poppedOut.single().key).isEqualTo(inCard.video.key)
        assertThat((previews.player.value as MiniPlayerState.Playing).place).isEqualTo(MiniPlayerPlace.Window)
        previews.bringBack()
        assertThat(miniPlayer.broughtBack).isEqualTo(1)
        assertThat((previews.player.value as MiniPlayerState.Playing).place).isEqualTo(MiniPlayerPlace.Card)
        // The positions kept are the mini player's
        miniPlayer.mutablePositions.value = mapOf(inCard.video.key to VideoPosition(12.0, null))
        assertThat(previews.videoPositions.value).isEqualTo(miniPlayer.mutablePositions.value)
    }

    private fun TestScope.createPreviews(
        client: MatrixClient,
        isEncrypted: Boolean,
        miniPlayer: FakeMiniPlayer = FakeMiniPlayer(),
    ) = DefaultTimelineLinkPreviews(
        room = FakeBaseRoom(initialRoomInfo = aRoomInfo(isEncrypted = isEncrypted)),
        repository = LinkPreviewRepository(client, InMemorySessionPreferencesStore(), backgroundScope),
        miniPlayer = miniPlayer,
        miniPlayerHost = NoMiniPlayerHost,
    )
}

/** The cards' players are not drawn here. */
private object NoMiniPlayerHost : MiniPlayerHost {
    @Composable
    override fun Render(onOpenMessage: (RoomId, EventId?) -> Unit, modifier: Modifier) = Unit

    @Composable
    override fun CardPlayer(video: MiniPlayerVideo, modifier: Modifier) = Unit
}
