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
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

/**
 * Lattice: the session's mini player. One video at a time: playing another replaces it. Leaving the video's room
 * closes it, and so does leaving the account, with which this goes.
 */
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultMiniPlayer(
    matrixClient: MatrixClient,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) : MiniPlayer {
    private val mutableState = MutableStateFlow<MiniPlayerState>(MiniPlayerState.Closed)
    override val state: StateFlow<MiniPlayerState> = mutableState.asStateFlow()

    init {
        matrixClient.roomMembershipObserver.updates
            .filter { !it.isUserInRoom }
            .onEach { update -> closeIfFrom(update.roomId) }
            .launchIn(sessionCoroutineScope)
    }

    override fun play(video: MiniPlayerVideo, isFullScreen: Boolean) {
        mutableState.value = MiniPlayerState.Playing(video = video, isFullScreen = isFullScreen)
    }

    override fun setFullScreen(isFullScreen: Boolean) {
        mutableState.update { state ->
            if (state is MiniPlayerState.Playing) state.copy(isFullScreen = isFullScreen) else state
        }
    }

    override fun close() {
        mutableState.value = MiniPlayerState.Closed
    }

    private fun closeIfFrom(roomId: RoomId) {
        mutableState.update { state ->
            if (state is MiniPlayerState.Playing && state.video.roomId == roomId) MiniPlayerState.Closed else state
        }
    }
}
