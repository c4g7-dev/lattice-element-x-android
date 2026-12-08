/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.miniplayer.api.MiniPlayer
import io.element.android.features.miniplayer.api.MiniPlayerPlace
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.PlayerReport
import io.element.android.features.miniplayer.api.VideoPosition
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

/** Lattice: how many videos' positions are kept, the latest stopped. */
internal const val MAX_KEPT_POSITIONS = 50

/** A video stopped before this, in seconds, starts from the beginning again. */
private const val MIN_KEPT_SECONDS = 1.0

/**
 * Lattice: the session's mini player. One video at a time, in its card or in the window: playing another replaces it,
 * keeping where the first one was. Leaving the video's room closes it, and so does leaving the account, with which this
 * goes.
 *
 * Whether a video plays is what its player says ([report]); a player that has said nothing is not known to play, and is
 * never put in the window on its own.
 */
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultMiniPlayer(
    matrixClient: MatrixClient,
    sessionPreferencesStore: SessionPreferencesStore,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) : MiniPlayer {
    private val mutableState = MutableStateFlow<MiniPlayerState>(MiniPlayerState.Closed)
    override val state: StateFlow<MiniPlayerState> = mutableState.asStateFlow()

    private val mutablePositions = MutableStateFlow<Map<String, VideoPosition>>(emptyMap())
    override val positions: StateFlow<Map<String, VideoPosition>> = mutablePositions.asStateFlow()

    /** What the player of the video playing said last, wherever it plays; null until it says something. */
    private var lastReport: PlayerReport? = null

    /** The setting "Pop out a playing video when I leave the chat": off by default. */
    private var popOutOnLeave = false

    init {
        matrixClient.roomMembershipObserver.updates
            .filter { !it.isUserInRoom }
            .onEach { update -> closeIfFrom(update.roomId) }
            .launchIn(sessionCoroutineScope)
        sessionPreferencesStore.getLinkPreviewSettings()
            .onEach { popOutOnLeave = it.popOutPlayingVideoOnLeave }
            .launchIn(sessionCoroutineScope)
    }

    override fun play(video: MiniPlayerVideo, isFullScreen: Boolean) {
        start(video, MiniPlayerPlace.Window, isFullScreen)
    }

    override fun playInCard(video: MiniPlayerVideo) {
        if (video.canPlayInCard) start(video, MiniPlayerPlace.Card, isFullScreen = false)
    }

    override fun popOut(video: MiniPlayerVideo) {
        val playing = playing()
        if (playing?.video?.key == video.key && playing.place == MiniPlayerPlace.Card) {
            mutableState.value = playing.copy(place = MiniPlayerPlace.Window, isFullScreen = false, startSeconds = whereNow(playing))
        } else {
            play(video)
        }
    }

    override fun bringBack() {
        val playing = playing() ?: return
        if (playing.place != MiniPlayerPlace.Window || !playing.video.canPlayInCard) return
        mutableState.value = playing.copy(place = MiniPlayerPlace.Card, isFullScreen = false, startSeconds = whereNow(playing))
    }

    override fun setFullScreen(isFullScreen: Boolean) {
        mutableState.update { state ->
            if (state is MiniPlayerState.Playing && state.place == MiniPlayerPlace.Window) state.copy(isFullScreen = isFullScreen) else state
        }
    }

    override fun close() {
        playing()?.let(::keepPosition)
        stop()
    }

    override fun report(key: String, report: PlayerReport) {
        val playing = playing() ?: return
        if (playing.video.key != key) return
        // A link's video played to its end: its card shows its picture and its play button again, from the start. A video
        // sent in the room stays at its end in the window, as before, to be played again or closed.
        if (report.hasEnded && playing.video.canPlayInCard) {
            mutablePositions.update { it - key }
            stop()
            return
        }
        // A player started further on says it is at the beginning while it loads: that is not where the video is
        val startSeconds = playing.startSeconds ?: 0.0
        if (startSeconds >= MIN_KEPT_SECONDS && report.seconds < MIN_KEPT_SECONDS && !report.isPlaying) return
        lastReport = report
    }

    override fun leaveCard(key: String, hasLeftChat: Boolean) {
        val playing = playing() ?: return
        if (playing.place != MiniPlayerPlace.Card || playing.video.key != key) return
        if (hasLeftChat && popOutOnLeave && lastReport?.isPlaying == true) {
            mutableState.value = playing.copy(place = MiniPlayerPlace.Window, startSeconds = whereNow(playing))
        } else {
            keepPosition(playing)
            stop()
        }
    }

    private fun playing(): MiniPlayerState.Playing? = mutableState.value as? MiniPlayerState.Playing

    /** Plays [video] at [place], from where it is if it is the one playing, or else from where it was left. */
    private fun start(video: MiniPlayerVideo, place: MiniPlayerPlace, isFullScreen: Boolean) {
        val playing = playing()
        val startSeconds = if (playing?.video?.key == video.key) {
            whereNow(playing)
        } else {
            playing?.let(::keepPosition)
            lastReport = null
            mutablePositions.value[video.key]?.seconds
        }
        mutableState.value = MiniPlayerState.Playing(video = video, isFullScreen = isFullScreen, place = place, startSeconds = startSeconds)
    }

    /** Where the video playing is: as its player said last, or else where it started. */
    private fun whereNow(playing: MiniPlayerState.Playing): Double? = lastReport?.seconds ?: playing.startSeconds

    /** Keeps where a link's video is, for when it plays again; one stopped at its beginning starts there again. */
    private fun keepPosition(playing: MiniPlayerState.Playing) {
        if (!playing.video.canPlayInCard) return
        val key = playing.video.key
        val seconds = whereNow(playing)
        mutablePositions.update { positions ->
            val others = positions - key
            if (seconds == null || seconds < MIN_KEPT_SECONDS) {
                others
            } else {
                val duration = lastReport?.durationSeconds ?: positions[key]?.durationSeconds
                // The latest last, so that the oldest go first
                (others + (key to VideoPosition(seconds, duration))).entries.toList().takeLast(MAX_KEPT_POSITIONS).associate { it.toPair() }
            }
        }
    }

    private fun stop() {
        lastReport = null
        mutableState.value = MiniPlayerState.Closed
    }

    private fun closeIfFrom(roomId: RoomId) {
        if (playing()?.video?.roomId == roomId) stop()
    }
}
