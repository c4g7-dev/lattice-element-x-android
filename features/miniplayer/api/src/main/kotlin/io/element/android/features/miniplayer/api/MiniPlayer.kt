/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.api

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.coroutines.flow.StateFlow

/**
 * Lattice: the video that plays in the small floating window, above every screen of the session, as in Discord: it
 * keeps playing while the user scrolls away from its message or opens another chat. One video at a time.
 */
interface MiniPlayer {
    val state: StateFlow<MiniPlayerState>

    /** Plays [video], in place of the one that played: in the small window, or [isFullScreen] over the whole screen. */
    fun play(video: MiniPlayerVideo, isFullScreen: Boolean = false)

    /** Shows the video over the whole screen, or back in the small window. */
    fun setFullScreen(isFullScreen: Boolean)

    /** Stops the video and closes the window. */
    fun close()
}

sealed interface MiniPlayerState {
    data object Closed : MiniPlayerState

    data class Playing(
        val video: MiniPlayerVideo,
        val isFullScreen: Boolean,
    ) : MiniPlayerState
}

/**
 * A video, and the message it comes from.
 *
 * @property source what plays.
 * @property title shown in the window's bar: the page's title, or the file's name.
 * @property roomId the room of the message; leaving it closes the window.
 * @property eventId the message, for "Back to the message", if it is known.
 */
data class MiniPlayerVideo(
    val source: MiniPlayerSource,
    val title: String?,
    val roomId: RoomId,
    val eventId: EventId?,
) {
    /** Whether it is made to be watched upright (YouTube's Shorts): the window is upright too. */
    val isPortrait: Boolean get() = (source as? MiniPlayerSource.Embed)?.embed?.isPortrait == true
}

sealed interface MiniPlayerSource {
    /** A video from a link: an embedded site's player, or a file on the web. */
    data class Embed(val embed: VideoEmbed) : MiniPlayerSource

    /** A video sent in the room (`m.video`), loaded from the homeserver, also when it is encrypted. */
    data class Media(
        val mediaSource: MediaSource,
        val mimeType: String?,
        val filename: String,
    ) : MiniPlayerSource
}

/**
 * Draws the mini player, above the session's screens.
 */
interface MiniPlayerHost {
    /**
     * @param onOpenMessage "Back to the message": opens the room, at the message if it is known.
     * @param modifier the modifier of the area the window moves in.
     */
    @Composable
    fun Render(
        onOpenMessage: (RoomId, EventId?) -> Unit,
        modifier: Modifier,
    )
}
