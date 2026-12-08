/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.runtime.Immutable
import io.element.android.features.miniplayer.api.MiniPlayerPlace
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.VideoPosition

/**
 * Lattice: where the video of a card is, as the desktop app's cards show it.
 */
@Immutable
sealed interface LinkCardVideoState {
    /** Not playing: its picture and its ▶; [resumeAt] where it was left, from which it goes on. */
    data class Idle(val resumeAt: VideoPosition? = null) : LinkCardVideoState

    /** Playing in its card. */
    data object InCard : LinkCardVideoState

    /** Playing in the mini player: its card shows its picture dimmed, and "Bring back". */
    data object InMiniPlayer : LinkCardVideoState
}

/** Where the video of [key] is, from the mini player's [player] and the [positions] of the videos left. */
internal fun linkCardVideoState(
    key: String,
    player: MiniPlayerState,
    positions: Map<String, VideoPosition>,
): LinkCardVideoState {
    val playing = player as? MiniPlayerState.Playing
    if (playing?.video?.key == key) {
        return when (playing.place) {
            MiniPlayerPlace.Card -> LinkCardVideoState.InCard
            MiniPlayerPlace.Window -> LinkCardVideoState.InMiniPlayer
        }
    }
    return LinkCardVideoState.Idle(resumeAt = positions[key])
}

private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600

/** A time in a video, as players write it: `1:23`, or `1:02:03` past an hour. */
internal fun formatVideoTime(seconds: Double): String {
    val total = seconds.toInt().coerceAtLeast(0)
    val hours = total / SECONDS_PER_HOUR
    val minutes = total % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val rest = total % SECONDS_PER_MINUTE
    fun twoDigits(value: Int) = value.toString().padStart(2, '0')
    return if (hours > 0) "$hours:${twoDigits(minutes)}:${twoDigits(rest)}" else "$minutes:${twoDigits(rest)}"
}
