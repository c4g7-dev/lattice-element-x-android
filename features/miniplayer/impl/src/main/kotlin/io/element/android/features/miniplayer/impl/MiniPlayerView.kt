/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings

/** The window's bar under the video. */
internal val MINI_PLAYER_BAR_HEIGHT = 44.dp

/**
 * Play and pause, for a video the app's own player plays; an embedded site's player shows its own.
 */
data class MiniPlayerPlayback(
    val isPlaying: Boolean,
    val onTogglePlay: () -> Unit,
)

/**
 * Lattice: the mini player's window: the video, and under it its bar: play or pause, "Back to the message", full
 * screen and close. Over the whole screen, the bar is at the top, with the video's title, and the video fills the rest.
 *
 * The video is always drawn at the same place, so that it keeps playing when the window grows to the whole screen. In
 * the small window, the video's width over its height is `videoAspectRatio`: 16:9, or 9:16 for an upright video.
 */
@Composable
fun MiniPlayerView(
    title: String?,
    isFullScreen: Boolean,
    playback: MiniPlayerPlayback?,
    onOpenMessage: () -> Unit,
    onFullScreenChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    videoAspectRatio: Float = 16f / 9f,
    video: @Composable (Modifier) -> Unit,
) {
    val shape = if (isFullScreen) RectangleShape else RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .then(if (isFullScreen) Modifier else Modifier.shadow(elevation = 8.dp, shape = shape))
            .clip(shape)
            .background(if (isFullScreen) Color.Black else ElementTheme.colors.bgCanvasDefault)
    ) {
        Column(modifier = if (isFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            Box(
                modifier = if (isFullScreen) {
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = MINI_PLAYER_BAR_HEIGHT)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(videoAspectRatio)
                }
                    .background(Color.Black)
            ) {
                video(Modifier.fillMaxSize())
            }
            if (!isFullScreen) {
                MiniPlayerBar(
                    title = title,
                    isFullScreen = false,
                    playback = playback,
                    onOpenMessage = onOpenMessage,
                    onFullScreenChange = onFullScreenChange,
                    onClose = onClose,
                )
            }
        }
        if (isFullScreen) {
            MiniPlayerBar(
                title = title,
                isFullScreen = true,
                playback = playback,
                onOpenMessage = onOpenMessage,
                onFullScreenChange = onFullScreenChange,
                onClose = onClose,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding(),
            )
        }
    }
}

@Composable
private fun MiniPlayerBar(
    title: String?,
    isFullScreen: Boolean,
    playback: MiniPlayerPlayback?,
    onOpenMessage: () -> Unit,
    onFullScreenChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (isFullScreen) Color.White else ElementTheme.colors.iconSecondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(MINI_PLAYER_BAR_HEIGHT)
            .padding(horizontal = 4.dp),
        // The small window has room for its buttons only; the title shows over the whole screen.
        horizontalArrangement = if (isFullScreen) Arrangement.Start else Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (playback != null) {
            BarButton(
                icon = if (playback.isPlaying) CompoundIcons.PauseSolid() else CompoundIcons.PlaySolid(),
                contentDescription = stringResource(if (playback.isPlaying) CommonStrings.a11y_pause else CommonStrings.a11y_play),
                tint = tint,
                onClick = playback.onTogglePlay,
            )
        }
        if (isFullScreen) {
            Text(
                text = title.orEmpty(),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                style = ElementTheme.typography.fontBodySmMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BarButton(
            icon = CompoundIcons.Chat(),
            contentDescription = stringResource(R.string.screen_mini_player_back_to_message),
            tint = tint,
            onClick = onOpenMessage,
        )
        BarButton(
            icon = if (isFullScreen) CompoundIcons.Collapse() else CompoundIcons.Expand(),
            contentDescription = stringResource(
                if (isFullScreen) R.string.screen_mini_player_exit_full_screen else R.string.screen_mini_player_full_screen
            ),
            tint = tint,
            onClick = { onFullScreenChange(!isFullScreen) },
        )
        BarButton(
            icon = CompoundIcons.Close(),
            contentDescription = stringResource(CommonStrings.action_close),
            tint = tint,
            onClick = onClose,
        )
    }
}

@Composable
private fun BarButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(imageVector = icon, contentDescription = contentDescription, tint = tint)
    }
}

/** A made-up picture in place of a video, for the previews. */
@Composable
private fun PreviewVideo(modifier: Modifier = Modifier) {
    Box(modifier = modifier.background(Color(0xFF2E3A59)), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = CompoundIcons.PlaySolid(),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.6f),
        )
    }
}

@PreviewsDayNight
@Composable
internal fun MiniPlayerViewPreview() = ElementPreview {
    Box(modifier = Modifier.padding(16.dp)) {
        MiniPlayerView(
            title = "A walk along the harbour, example.org",
            isFullScreen = false,
            playback = MiniPlayerPlayback(isPlaying = true, onTogglePlay = {}),
            onOpenMessage = {},
            onFullScreenChange = {},
            onClose = {},
            modifier = Modifier.width(240.dp),
            video = { PreviewVideo(it) },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun MiniPlayerViewEmbedPreview() = ElementPreview {
    Box(modifier = Modifier.padding(16.dp)) {
        MiniPlayerView(
            title = "Making bread at home",
            isFullScreen = false,
            playback = null,
            onOpenMessage = {},
            onFullScreenChange = {},
            onClose = {},
            modifier = Modifier.width(240.dp),
            video = { PreviewVideo(it) },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun MiniPlayerViewUprightPreview() = ElementPreview {
    Box(modifier = Modifier.padding(16.dp)) {
        MiniPlayerView(
            title = "Three knots every sailor should know",
            isFullScreen = false,
            playback = null,
            onOpenMessage = {},
            onFullScreenChange = {},
            onClose = {},
            modifier = Modifier.width(152.dp),
            videoAspectRatio = 9f / 16f,
            video = { PreviewVideo(it) },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun MiniPlayerViewFullScreenPreview() = ElementPreview {
    MiniPlayerView(
        title = "A walk along the harbour, example.org",
        isFullScreen = true,
        playback = MiniPlayerPlayback(isPlaying = false, onTogglePlay = {}),
        onOpenMessage = {},
        onFullScreenChange = {},
        onClose = {},
        modifier = Modifier.fillMaxSize(),
        video = { PreviewVideo(it) },
    )
}
