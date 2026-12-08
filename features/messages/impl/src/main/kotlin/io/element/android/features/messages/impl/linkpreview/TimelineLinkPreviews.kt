/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.miniplayer.api.MiniPlayer
import io.element.android.features.miniplayer.api.MiniPlayerHost
import io.element.android.features.miniplayer.api.MiniPlayerSource
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.features.miniplayer.api.VideoPosition
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Lattice: the link preview cards of a room's timeline: which preview a link shows, by the privacy rules, and what
 * its card does. Provided by the room's screens; without it, no cards are shown.
 */
@Stable
interface TimelineLinkPreviews {
    /** The settings, or null until they are read. */
    val settings: StateFlow<LinkPreviewSettings?>
    val hiddenEventIds: StateFlow<Set<EventId>>

    /** The preview [link] shows at once, if it is known already. */
    fun cached(link: TimelineItemLinkPreview, settings: LinkPreviewSettings): LinkPreview?

    /** The preview [link] shows, fetched by the homeserver if the rules allow it; null if none. */
    suspend fun load(link: TimelineItemLinkPreview, settings: LinkPreviewSettings): LinkPreview?

    /** Hides the cards of one of the user's own messages. */
    fun hide(eventId: EventId)

    /** Where the cards' videos are: the one that plays, in its card or in the mini player. */
    val player: StateFlow<MiniPlayerState> get() = NO_PLAYER

    /** Where the cards' videos were when they stopped, by [MiniPlayerVideo.key]: they go on from there. */
    val videoPositions: StateFlow<Map<String, VideoPosition>> get() = NO_POSITIONS

    /** Plays a video of a card in the mini player: in its window, or [isFullScreen] over the whole screen. */
    fun play(video: VideoEmbed, title: String?, eventId: EventId?, isFullScreen: Boolean = false)

    /** Plays a video of a card in the card, from where it was. */
    fun playInCard(video: VideoEmbed, title: String?, eventId: EventId?) = play(video, title, eventId)

    /** The pop-out button of a video's card: the video goes on in the mini player, from where it is. */
    fun popOut(video: VideoEmbed, title: String?, eventId: EventId?) = play(video, title, eventId)

    /** "Bring back", on the card of the video in the mini player: it goes back into its card, from where it is. */
    fun bringBack() = Unit

    /** The player of a card's video, in the card's frame, while it plays there. */
    @Composable
    fun CardPlayer(video: VideoEmbed, title: String?, eventId: EventId?, modifier: Modifier)
}

private val NO_PLAYER: StateFlow<MiniPlayerState> = MutableStateFlow(MiniPlayerState.Closed)
private val NO_POSITIONS: StateFlow<Map<String, VideoPosition>> = MutableStateFlow(emptyMap())

val LocalTimelineLinkPreviews = staticCompositionLocalOf<TimelineLinkPreviews?> { null }

@ContributesBinding(RoomScope::class)
class DefaultTimelineLinkPreviews(
    private val room: BaseRoom,
    private val repository: LinkPreviewRepository,
    private val miniPlayer: MiniPlayer,
    private val miniPlayerHost: MiniPlayerHost,
) : TimelineLinkPreviews {
    override val settings: StateFlow<LinkPreviewSettings?> get() = repository.settings
    override val hiddenEventIds: StateFlow<Set<EventId>> get() = repository.hiddenEventIds

    // A room whose encryption is not known yet counts as encrypted.
    private val isEncrypted: Boolean get() = room.info().isEncrypted != false

    override fun cached(link: TimelineItemLinkPreview, settings: LinkPreviewSettings): LinkPreview? {
        return when (linkPreviewSource(settings, isEncrypted, hasBundle = link.bundled != null)) {
            LinkPreviewSource.None -> null
            LinkPreviewSource.Bundled -> link.bundled
            LinkPreviewSource.Homeserver -> repository.cached(link.url)
        }
    }

    override suspend fun load(link: TimelineItemLinkPreview, settings: LinkPreviewSettings): LinkPreview? {
        return when (linkPreviewSource(settings, isEncrypted, hasBundle = link.bundled != null)) {
            LinkPreviewSource.None -> null
            LinkPreviewSource.Bundled -> link.bundled
            LinkPreviewSource.Homeserver -> repository.fetch(link.url)
        }
    }

    override fun hide(eventId: EventId) = repository.hide(eventId)

    override val player: StateFlow<MiniPlayerState> get() = miniPlayer.state
    override val videoPositions: StateFlow<Map<String, VideoPosition>> get() = miniPlayer.positions

    override fun play(video: VideoEmbed, title: String?, eventId: EventId?, isFullScreen: Boolean) {
        miniPlayer.play(videoOf(video, title, eventId), isFullScreen = isFullScreen)
    }

    override fun playInCard(video: VideoEmbed, title: String?, eventId: EventId?) {
        miniPlayer.playInCard(videoOf(video, title, eventId))
    }

    override fun popOut(video: VideoEmbed, title: String?, eventId: EventId?) {
        miniPlayer.popOut(videoOf(video, title, eventId))
    }

    override fun bringBack() = miniPlayer.bringBack()

    @Composable
    override fun CardPlayer(video: VideoEmbed, title: String?, eventId: EventId?, modifier: Modifier) {
        miniPlayerHost.CardPlayer(video = videoOf(video, title, eventId), modifier = modifier)
    }

    private fun videoOf(video: VideoEmbed, title: String?, eventId: EventId?) = MiniPlayerVideo(
        source = MiniPlayerSource.Embed(video),
        title = title,
        roomId = room.roomId,
        eventId = eventId,
    )
}
