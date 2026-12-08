/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.features.miniplayer.api.VideoPosition
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.matrix.api.media.MediaSource

/** Made-up previews, with placeholder pictures. */
internal fun aLinkPreview(
    url: String = "https://example.org/articles/harbour-walk",
    siteName: String? = "Example Harbour News",
    title: String? = "A walk along the old harbour, from the lighthouse to the fish market",
    description: String? = "Seven kilometres of quays, bridges and cafés: the route, where to stop, and the best time of day " +
        "to see the boats come in.",
    image: LinkPreviewImage? = aLinkPreviewImage(width = 1200, height = 630),
    themeColor: Int? = null,
    video: VideoEmbed? = null,
) = LinkPreview(
    url = url,
    siteName = siteName,
    title = title,
    description = description,
    image = image,
    themeColor = themeColor,
    video = video,
)

internal fun aLinkPreviewImage(width: Int?, height: Int?) = LinkPreviewImage(
    source = MediaSource("mxc://example.org/placeholder"),
    width = width,
    height = height,
    mimeType = "image/jpeg",
    size = 120_000,
)

/** A placeholder in place of a picture. */
@Composable
private fun PlaceholderPicture(modifier: Modifier = Modifier) {
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF3B6E8F), Color(0xFF9CC5A1)))))
}

/** A made-up picture in place of a video playing in its card. */
@Composable
private fun StandInPlayer(modifier: Modifier = Modifier) {
    Box(modifier.background(Brush.verticalGradient(listOf(Color(0xFF1D2149), Color(0xFF7C88F7)))))
}

@Composable
private fun PreviewCard(
    preview: LinkPreview,
    onPlay: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
    videoState: LinkCardVideoState = LinkCardVideoState.Idle(),
) {
    LinkPreviewCard(
        preview = preview,
        onOpen = {},
        onPlay = onPlay,
        onHide = onHide,
        // A video's card has the full screen and pop-out buttons too
        onFullScreen = onPlay,
        onPopOut = onPlay,
        onBringBack = {},
        videoState = videoState,
        cardPlayer = { modifier -> StandInPlayer(modifier) },
        image = { _, modifier -> PlaceholderPicture(modifier) },
    )
}

/** A card as most are: no bar; and one whose site gives its own colour, with a bar in it. */
@PreviewsDayNight
@Composable
internal fun LinkPreviewCardLargePreview() = ElementPreview {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewCard(aLinkPreview())
        PreviewCard(aLinkPreview(themeColor = 0xFFE8743B.toInt()), onHide = {})
    }
}

@PreviewsDayNight
@Composable
internal fun LinkPreviewCardSmallPreview() = ElementPreview {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewCard(
            aLinkPreview(
                url = "https://docs.example.org/guide/setup",
                siteName = null,
                title = "Setting up your first project",
                description = "A short guide to the tools, the folders and the first build.",
                image = aLinkPreviewImage(width = 200, height = 200),
            )
        )
        PreviewCard(
            aLinkPreview(
                url = "https://example.org/notes",
                siteName = "Example Notes",
                title = "Notes from the meeting",
                description = null,
                image = null,
                themeColor = 0xFF5B8C5A.toInt(),
            ),
            onHide = {},
        )
    }
}

@PreviewsDayNight
@Composable
internal fun LinkPreviewCardVideoPreview() = ElementPreview {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewCard(
            aLinkPreview(
                url = "https://www.youtube.com/watch?v=aBc_12-xYz9",
                siteName = "YouTube",
                title = "Making bread at home: a slow sourdough, step by step",
                // Not shown: a video site's card shows its title and its video
                description = "An invented channel's video, with a placeholder picture.",
                image = aLinkPreviewImage(width = 1280, height = 720),
                video = VideoEmbed.YouTube("aBc_12-xYz9", 0),
            ),
            onPlay = {},
        )
        PreviewCard(
            aLinkPreview(
                url = "https://example.org/clips/harbour.mp4",
                siteName = null,
                title = "harbour.mp4",
                description = null,
                image = null,
                video = VideoEmbed.File("https://example.org/clips/harbour.mp4"),
            ),
            onPlay = {},
        )
    }
}

/** A YouTube Short: an upright frame, its picture's upright middle. */
@PreviewsDayNight
@Composable
internal fun LinkPreviewCardShortPreview() = ElementPreview {
    Column(Modifier.padding(16.dp)) {
        PreviewCard(
            aLinkPreview(
                url = "https://youtube.com/shorts/aBc_12-xYz9",
                siteName = "YouTube",
                title = "Three knots every sailor should know, in one minute",
                description = null,
                image = aLinkPreviewImage(width = 480, height = 360),
                video = VideoEmbed.YouTube("aBc_12-xYz9", 0, isShort = true),
            ),
            onPlay = {},
        )
    }
}

private val aVideoLinkPreview = aLinkPreview(
    url = "https://www.youtube.com/watch?v=aBc_12-xYz9",
    siteName = "YouTube",
    title = "Making bread at home: a slow sourdough, step by step",
    description = null,
    image = aLinkPreviewImage(width = 1280, height = 720),
    video = VideoEmbed.YouTube("aBc_12-xYz9", 0),
)

/** A video playing in its card, with its pop-out and full screen buttons. */
@PreviewsDayNight
@Composable
internal fun LinkPreviewCardVideoInCardPreview() = ElementPreview {
    Column(Modifier.padding(16.dp)) {
        PreviewCard(aVideoLinkPreview, onPlay = {}, videoState = LinkCardVideoState.InCard)
    }
}

/** A video stopped before its end, whose length is known, and one whose length is not: they go on from there. */
@PreviewsDayNight
@Composable
internal fun LinkPreviewCardVideoResumePreview() = ElementPreview {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PreviewCard(aVideoLinkPreview, onPlay = {}, videoState = LinkCardVideoState.Idle(VideoPosition(83.0, 312.0)))
        PreviewCard(
            aLinkPreview(
                url = "https://example.org/clips/harbour.mp4",
                siteName = null,
                title = "harbour.mp4",
                description = null,
                image = null,
                video = VideoEmbed.File("https://example.org/clips/harbour.mp4"),
            ),
            onPlay = {},
            videoState = LinkCardVideoState.Idle(VideoPosition(3723.0, null)),
        )
    }
}

/** A video in the mini player: its card shows its picture dimmed, and "Bring back". */
@PreviewsDayNight
@Composable
internal fun LinkPreviewCardVideoInMiniPlayerPreview() = ElementPreview {
    Column(Modifier.padding(16.dp)) {
        PreviewCard(aVideoLinkPreview, onPlay = {}, videoState = LinkCardVideoState.InMiniPlayer)
    }
}
