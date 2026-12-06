/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import timber.log.Timber

/**
 * Lattice: a video file, in the app's own player: a file on the web, or one sent in a room, once loaded.
 */
internal class FileVideoPlayback(context: Context, uri: Uri) {
    val player: ExoPlayer = ExoPlayer.Builder(context).build()

    var isPlaying by mutableStateOf(false)
        private set

    var hasFailed by mutableStateOf(false)
        private set

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@FileVideoPlayback.isPlaying = isPlaying
        }

        override fun onPlayerError(error: PlaybackException) {
            Timber.w(error, "The video could not be played")
            hasFailed = true
        }
    }

    init {
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(uri))
        player.playWhenReady = true
        player.prepare()
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
    }

    fun release() {
        player.removeListener(listener)
        player.release()
    }
}

@Composable
internal fun rememberFileVideoPlayback(uri: Uri): FileVideoPlayback {
    val context = LocalContext.current
    val playback = remember(uri) { FileVideoPlayback(context, uri) }
    DisposableEffect(playback) {
        onDispose { playback.release() }
    }
    return playback
}

@OptIn(UnstableApi::class)
@Composable
internal fun FileVideoPlayer(
    playback: FileVideoPlayback,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        },
        update = { view -> view.player = playback.player },
        onRelease = { view -> view.player = null },
    )
}
