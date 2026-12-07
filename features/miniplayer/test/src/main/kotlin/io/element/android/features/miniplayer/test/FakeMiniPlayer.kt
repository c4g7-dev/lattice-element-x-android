/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.test

import io.element.android.features.miniplayer.api.MiniPlayer
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeMiniPlayer : MiniPlayer {
    private val mutableState = MutableStateFlow<MiniPlayerState>(MiniPlayerState.Closed)
    override val state: StateFlow<MiniPlayerState> = mutableState

    val played = mutableListOf<MiniPlayerVideo>()

    override fun play(video: MiniPlayerVideo, isFullScreen: Boolean) {
        played += video
        mutableState.value = MiniPlayerState.Playing(video, isFullScreen = isFullScreen)
    }

    override fun setFullScreen(isFullScreen: Boolean) {
        val playing = mutableState.value as? MiniPlayerState.Playing ?: return
        mutableState.value = playing.copy(isFullScreen = isFullScreen)
    }

    override fun close() {
        mutableState.value = MiniPlayerState.Closed
    }
}
