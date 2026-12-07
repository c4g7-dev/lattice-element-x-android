/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import dev.zacsweers.metro.ContributesBinding
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.miniplayer.api.MiniPlayer
import io.element.android.features.miniplayer.api.MiniPlayerHost
import io.element.android.features.miniplayer.api.MiniPlayerSource
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.MediaFile
import kotlinx.coroutines.launch
import java.io.File

/** Lattice: the window takes this much of the screen's width, as Discord's does; an upright one is that turned upright. */
private const val MINI_PLAYER_WIDTH_FRACTION = 0.6f

/** What the bar under the video needs: a button of this width each, and its padding. */
private val MINI_PLAYER_BUTTON_WIDTH = 48.dp
private val MINI_PLAYER_BAR_PADDING = 8.dp

/** An upright window lowered for a short area keeps a video at least this high. */
private val MINI_PLAYER_MIN_VIDEO_HEIGHT = 120.dp

@ContributesBinding(SessionScope::class)
class DefaultMiniPlayerHost(
    private val miniPlayer: MiniPlayer,
    private val matrixClient: MatrixClient,
    private val buildMeta: BuildMeta,
) : MiniPlayerHost {
    @Composable
    override fun Render(
        onOpenMessage: (RoomId, EventId?) -> Unit,
        modifier: Modifier,
    ) {
        val state by miniPlayer.state.collectAsState()
        val playing = state as? MiniPlayerState.Playing ?: return
        BackHandler(enabled = playing.isFullScreen) { miniPlayer.setFullScreen(false) }
        // A new video, a new player.
        key(playing.video) {
            FloatingMiniPlayer(
                isFullScreen = playing.isFullScreen,
                isPortrait = playing.video.isPortrait,
                // Back to the message, full screen and close; and play or pause for a file the app plays itself
                buttonCount = if (playing.video.source.isPlayedByApp()) 4 else 3,
                modifier = modifier,
            ) { windowModifier, videoAspectRatio ->
                MiniPlayerContent(
                    playing = playing,
                    videoAspectRatio = videoAspectRatio,
                    onOpenMessage = {
                        miniPlayer.setFullScreen(false)
                        onOpenMessage(playing.video.roomId, playing.video.eventId)
                    },
                    modifier = windowModifier,
                )
            }
        }
    }

    @Composable
    private fun MiniPlayerContent(
        playing: MiniPlayerState.Playing,
        videoAspectRatio: Float,
        onOpenMessage: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val video = playing.video
        when (val source = video.source) {
            is MiniPlayerSource.Embed -> when (val embed = source.embed) {
                is VideoEmbed.File -> FileWindow(Uri.parse(embed.url), playing, videoAspectRatio, onOpenMessage, modifier)
                else -> MiniPlayerView(
                    title = video.title,
                    isFullScreen = playing.isFullScreen,
                    playback = null,
                    onOpenMessage = onOpenMessage,
                    onFullScreenChange = miniPlayer::setFullScreen,
                    onClose = miniPlayer::close,
                    modifier = modifier,
                    videoAspectRatio = videoAspectRatio,
                ) { videoModifier ->
                    EmbedWebPlayer(
                        playerUrl = embed.playerUrl.orEmpty(),
                        referer = "https://${buildMeta.applicationId}",
                        isFullScreen = playing.isFullScreen,
                        onFullScreenChange = miniPlayer::setFullScreen,
                        modifier = videoModifier,
                    )
                }
            }
            is MiniPlayerSource.Media -> {
                // Loaded from the homeserver, and decrypted, into a file of the app's own, deleted once closed.
                val file by produceState<Result<MediaFile>?>(null, source) {
                    val result = matrixClient.matrixMediaLoader.downloadMediaFile(source.mediaSource, source.mimeType, source.filename)
                    value = result
                    awaitDispose { result.getOrNull()?.close() }
                }
                val mediaFile = file?.getOrNull()
                if (mediaFile != null) {
                    FileWindow(Uri.fromFile(File(mediaFile.path())), playing, videoAspectRatio, onOpenMessage, modifier)
                } else {
                    MiniPlayerView(
                        title = video.title,
                        isFullScreen = playing.isFullScreen,
                        playback = null,
                        onOpenMessage = onOpenMessage,
                        onFullScreenChange = miniPlayer::setFullScreen,
                        onClose = miniPlayer::close,
                        modifier = modifier,
                        videoAspectRatio = videoAspectRatio,
                    ) { videoModifier ->
                        if (file?.isFailure == true) VideoError(videoModifier) else Box(videoModifier)
                    }
                }
            }
        }
    }

    @Composable
    private fun FileWindow(
        uri: Uri,
        playing: MiniPlayerState.Playing,
        videoAspectRatio: Float,
        onOpenMessage: () -> Unit,
        modifier: Modifier = Modifier,
    ) {
        val playback = rememberFileVideoPlayback(uri)
        MiniPlayerView(
            title = playing.video.title,
            isFullScreen = playing.isFullScreen,
            playback = MiniPlayerPlayback(isPlaying = playback.isPlaying, onTogglePlay = playback::togglePlay),
            onOpenMessage = onOpenMessage,
            onFullScreenChange = miniPlayer::setFullScreen,
            onClose = miniPlayer::close,
            modifier = modifier,
            videoAspectRatio = videoAspectRatio,
        ) { videoModifier ->
            if (playback.hasFailed) VideoError(videoModifier) else FileVideoPlayer(playback, videoModifier)
        }
    }
}

@Composable
private fun VideoError(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.screen_mini_player_error),
            color = Color.White,
            style = ElementTheme.typography.fontBodySmRegular,
        )
    }
}

/** Whether the app's own player plays it, with a play button of the app's in the bar: a file, sent or linked. */
private fun MiniPlayerSource.isPlayedByApp(): Boolean = this is MiniPlayerSource.Media || (this as? MiniPlayerSource.Embed)?.embed is VideoEmbed.File

/**
 * The window, floating over the session's screens: dragged, it snaps to the nearest corner, clear of the composer at
 * the bottom and of the screens' top bar; or over the whole screen. For an upright video ([isPortrait]) it is upright
 * too (see [miniPlayerWindowSize]); [window] is given its modifier and its video's aspect ratio.
 */
@Composable
private fun FloatingMiniPlayer(
    isFullScreen: Boolean,
    isPortrait: Boolean,
    buttonCount: Int,
    modifier: Modifier = Modifier,
    window: @Composable (Modifier, Float) -> Unit,
) {
    // Out of the system's bars and the keyboard, unless over the whole screen.
    val insets = if (isFullScreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
    BoxWithConstraints(modifier = modifier.fillMaxSize().then(insets)) {
        val density = LocalDensity.current
        val area = with(density) {
            MiniPlayerArea(
                size = IntSize(maxWidth.roundToPx(), maxHeight.roundToPx()),
                margin = 12.dp.roundToPx(),
                topClearance = 64.dp.roundToPx(),
                bottomClearance = 96.dp.roundToPx(),
            )
        }
        val size = with(density) {
            miniPlayerWindowSize(
                isPortrait = isPortrait,
                landscapeWidth = min(maxWidth * MINI_PLAYER_WIDTH_FRACTION, 480.dp).roundToPx(),
                area = area,
                barHeight = MINI_PLAYER_BAR_HEIGHT.roundToPx(),
                minBarWidth = (MINI_PLAYER_BUTTON_WIDTH * buttonCount + MINI_PLAYER_BAR_PADDING).roundToPx(),
                minVideoHeight = MINI_PLAYER_MIN_VIDEO_HEIGHT.roundToPx(),
            )
        }
        val windowWidth = with(density) { size.width.toDp() }
        val videoAspectRatio = size.width.toFloat() / size.videoHeight
        val windowSize = IntSize(size.width, size.videoHeight + with(density) { MINI_PLAYER_BAR_HEIGHT.roundToPx() })
        var corner by rememberSaveable { mutableStateOf(MiniPlayerCorner.TopRight) }
        val position = remember { Animatable(cornerOffset(corner, windowSize, area), IntOffset.VectorConverter) }
        LaunchedEffect(corner, area, windowSize) {
            position.animateTo(cornerOffset(corner, windowSize, area))
        }
        val scope = rememberCoroutineScope()
        val windowModifier = if (isFullScreen) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .absoluteOffset { position.value }
                .width(windowWidth)
                .pointerInput(area, windowSize) {
                    detectDragGestures(
                        onDragEnd = {
                            val nearest = nearestCorner(position.value, windowSize, area)
                            if (nearest == corner) {
                                scope.launch { position.animateTo(cornerOffset(nearest, windowSize, area)) }
                            }
                            corner = nearest
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        scope.launch {
                            position.snapTo(position.value + IntOffset(dragAmount.x.toInt(), dragAmount.y.toInt()))
                        }
                    }
                }
        }
        window(windowModifier, videoAspectRatio)
    }
}
