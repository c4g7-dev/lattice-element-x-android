/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.test

import io.element.android.features.miniplayer.api.MiniPlayer
import io.element.android.features.miniplayer.api.MiniPlayerPlace
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.PlayerReport
import io.element.android.features.miniplayer.api.VideoPosition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeMiniPlayer : MiniPlayer {
    private val mutableState = MutableStateFlow<MiniPlayerState>(MiniPlayerState.Closed)
    override val state: StateFlow<MiniPlayerState> = mutableState

    val mutablePositions = MutableStateFlow<Map<String, VideoPosition>>(emptyMap())
    override val positions: StateFlow<Map<String, VideoPosition>> = mutablePositions

    val played = mutableListOf<MiniPlayerVideo>()
    val poppedOut = mutableListOf<MiniPlayerVideo>()
    var broughtBack = 0
        private set
    val reports = mutableListOf<Pair<String, PlayerReport>>()
    val leftCards = mutableListOf<Pair<String, Boolean>>()

    override fun play(video: MiniPlayerVideo, isFullScreen: Boolean) {
        played += video
        mutableState.value = MiniPlayerState.Playing(video, isFullScreen = isFullScreen)
    }

    override fun playInCard(video: MiniPlayerVideo) {
        played += video
        mutableState.value = MiniPlayerState.Playing(video, isFullScreen = false, place = MiniPlayerPlace.Card)
    }

    override fun popOut(video: MiniPlayerVideo) {
        poppedOut += video
        mutableState.value = MiniPlayerState.Playing(video, isFullScreen = false, place = MiniPlayerPlace.Window)
    }

    override fun bringBack() {
        broughtBack++
        val playing = mutableState.value as? MiniPlayerState.Playing ?: return
        mutableState.value = playing.copy(place = MiniPlayerPlace.Card, isFullScreen = false)
    }

    override fun setFullScreen(isFullScreen: Boolean) {
        val playing = mutableState.value as? MiniPlayerState.Playing ?: return
        mutableState.value = playing.copy(isFullScreen = isFullScreen)
    }

    override fun close() {
        mutableState.value = MiniPlayerState.Closed
    }

    override fun report(key: String, report: PlayerReport) {
        reports += key to report
    }

    override fun leaveCard(key: String, hasLeftChat: Boolean) {
        leftCards += key to hasLeftChat
    }
}
