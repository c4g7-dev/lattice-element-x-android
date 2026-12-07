/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.miniplayer.api.MiniPlayer
import io.element.android.features.miniplayer.api.MiniPlayerSource
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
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

    /** Plays a video of a card in the mini player: in its window, or [isFullScreen] over the whole screen. */
    fun play(video: VideoEmbed, title: String?, eventId: EventId?, isFullScreen: Boolean = false)
}

val LocalTimelineLinkPreviews = staticCompositionLocalOf<TimelineLinkPreviews?> { null }

@ContributesBinding(RoomScope::class)
class DefaultTimelineLinkPreviews(
    private val room: BaseRoom,
    private val repository: LinkPreviewRepository,
    private val miniPlayer: MiniPlayer,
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

    override fun play(video: VideoEmbed, title: String?, eventId: EventId?, isFullScreen: Boolean) {
        miniPlayer.play(
            MiniPlayerVideo(
                source = MiniPlayerSource.Embed(video),
                title = title,
                roomId = room.roomId,
                eventId = eventId,
            ),
            isFullScreen = isFullScreen,
        )
    }
}
