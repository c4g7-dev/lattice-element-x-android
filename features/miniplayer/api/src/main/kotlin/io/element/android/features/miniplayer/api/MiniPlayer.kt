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
 * Lattice: the video that plays, in its card or in the small floating window above every screen of the session (the
 * mini player). One video at a time, wherever it is: playing another one stops it, keeping where it was.
 *
 * A video in its card stays there: leaving its chat pauses it (or, with the setting "Pop out a playing video when I
 * leave the chat", a playing one goes on in the window), and it goes on from the same moment when played again. Only
 * the pop-out button, or that setting, puts it in the window; there it stays, across chats, until it is brought back
 * into its card or closed.
 */
interface MiniPlayer {
    val state: StateFlow<MiniPlayerState>

    /**
     * Where the videos of link cards were when they stopped before their end, by [MiniPlayerVideo.key]: played again,
     * they go on from there.
     */
    val positions: StateFlow<Map<String, VideoPosition>>

    /** Plays [video] in the small window, or [isFullScreen] over the whole screen, from where it was. */
    fun play(video: MiniPlayerVideo, isFullScreen: Boolean = false)

    /** Plays [video] in its card, from where it was: a link's video only. */
    fun playInCard(video: MiniPlayerVideo)

    /**
     * The pop-out button of [video]'s card: playing there, it goes on in the window from where it is; otherwise it
     * plays in the window from where it was.
     */
    fun popOut(video: MiniPlayerVideo)

    /** The video in the window goes back into its card, from where it is: a link's video only. */
    fun bringBack()

    /** Shows the video over the whole screen, or back in the small window. */
    fun setFullScreen(isFullScreen: Boolean)

    /** Stops the video and closes the window; a link's video keeps where it was. */
    fun close()

    /** What the player of the video of [key] says of itself, as it plays. A video that has ended stops. */
    fun report(key: String, report: PlayerReport)

    /**
     * The player in the card of the video of [key] is gone: [hasLeftChat] when the user left its chat (for another
     * one, home, the settings), otherwise when its card went out of the timeline (scrolled away). It stops and keeps
     * where it was; with the setting on, a video known to be playing goes on in the window instead, but only when its
     * chat was left.
     */
    fun leaveCard(key: String, hasLeftChat: Boolean)
}

sealed interface MiniPlayerState {
    data object Closed : MiniPlayerState

    /**
     * @property video what plays.
     * @property isFullScreen over the whole screen (in the window only).
     * @property place in its card, or in the window.
     * @property startSeconds where its player starts; null from the start (or the link's own start time).
     */
    data class Playing(
        val video: MiniPlayerVideo,
        val isFullScreen: Boolean,
        val place: MiniPlayerPlace = MiniPlayerPlace.Window,
        val startSeconds: Double? = null,
    ) : MiniPlayerState
}

/** Where the video plays: in its card in the timeline, or in the mini player's window. */
enum class MiniPlayerPlace {
    Card,
    Window,
}

/** Where a video stopped, in seconds, and how long it is, if that is known. */
data class VideoPosition(
    val seconds: Double,
    val durationSeconds: Double?,
)

/**
 * What a player says of itself: where it is, how long the video is (if known), whether it plays, whether it has ended.
 * A player that cannot tell sends nothing: its state is then unknown.
 */
data class PlayerReport(
    val seconds: Double,
    val durationSeconds: Double?,
    val isPlaying: Boolean,
    val hasEnded: Boolean = false,
)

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

    /** Whether it can play in a card: a link's video. A video sent in the room plays in the window only. */
    val canPlayInCard: Boolean get() = source is MiniPlayerSource.Embed

    /** What tells it apart from other videos: its message, and its link's video. */
    val key: String
        get() = when (source) {
            is MiniPlayerSource.Embed -> keyOf(eventId, source.embed)
            is MiniPlayerSource.Media -> "${eventId?.value} ${source.mediaSource.safeUrl}"
        }

    companion object {
        /** The [key] of the video of a link card: its message, and the video. */
        fun keyOf(eventId: EventId?, embed: VideoEmbed): String = "${eventId?.value} ${embed.id}"
    }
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
 * Draws the mini player, above the session's screens, and the players of videos in their cards.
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

    /**
     * The player of [video] in its card, while it plays there; nothing otherwise. It tells when it goes: its chat
     * left, or its card scrolled away (see [MiniPlayer.leaveCard]).
     */
    @Composable
    fun CardPlayer(
        video: MiniPlayerVideo,
        modifier: Modifier,
    )
}
