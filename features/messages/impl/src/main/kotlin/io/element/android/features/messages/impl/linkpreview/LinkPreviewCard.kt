/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.miniplayer.api.VideoPosition
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrixmedia.api.MediaRequestData

/** Lattice: a card is at most this wide, as the desktop app's. */
val LINK_PREVIEW_CARD_MAX_WIDTH = 400.dp
private val THUMBNAIL_SIZE = 72.dp
private val ACCENT_BAR_WIDTH = 4.dp
private val CARD_SHAPE = RoundedCornerShape(8.dp)
private const val VIDEO_ASPECT_RATIO = 16f / 9f

/** An upright video's frame (YouTube's Shorts): 9:16, this high at most, and less than half of a phone's height. */
private const val PORTRAIT_VIDEO_ASPECT_RATIO = 9f / 16f
internal val PORTRAIT_VIDEO_HEIGHT = 340.dp
private const val PORTRAIT_VIDEO_SCREEN_FRACTION = 0.45f

/** The card's padding at its end, and at its start without a bar. */
private val CARD_PADDING = 12.dp

/** The height of an upright video's frame on a screen [screenHeight] high (0 when not known: the full height). */
internal fun portraitVideoHeight(screenHeight: Dp): Dp =
    if (screenHeight > 0.dp) min(PORTRAIT_VIDEO_HEIGHT, screenHeight * PORTRAIT_VIDEO_SCREEN_FRACTION) else PORTRAIT_VIDEO_HEIGHT

/**
 * Lattice: a link's preview card, as Discord's: a surface a step above the chat with a hairline all round and rounded
 * corners, and a bar on the left only in a site's own colour (`theme-color`); the site's name, a title and a
 * description; a small picture on the right, or a wide one under the text. A video's picture has one ▶, which plays it
 * in the card, and in its corner the buttons to pop it out into the mini player and to watch it full screen; an upright
 * one (a Short) has an upright frame. Nothing is loaded from a video site until then. While the mini player has it, the
 * card shows its picture dimmed, and "Bring back"; stopped before its end, the time it is at, from which it goes on.
 *
 * Its colours are the theme's: the card's surface ([linkCardSurface]) and the hairline ([linkCardBorder]).
 *
 * @param preview what the card shows.
 * @param onOpen opens the link.
 * @param onPlay plays the video, for a card of one.
 * @param onHide hides the cards of the message, for the user's own.
 * @param modifier the card's modifier.
 * @param onFullScreen plays the video over the whole screen, for a card of one: the button in its frame's corner.
 * @param onPopOut plays the video in the mini player, from where it is: the button beside full screen.
 * @param onBringBack brings the video back from the mini player into the card.
 * @param videoState where the video is: see [LinkCardVideoState].
 * @param cardPlayer draws the player in the card's frame, while the video plays there.
 * @param image draws a picture of the preview; the homeserver's media by default.
 */
@Composable
fun LinkPreviewCard(
    preview: LinkPreview,
    onOpen: () -> Unit,
    onPlay: (() -> Unit)?,
    onHide: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onFullScreen: (() -> Unit)? = null,
    onPopOut: (() -> Unit)? = null,
    onBringBack: (() -> Unit)? = null,
    videoState: LinkCardVideoState = LinkCardVideoState.Idle(),
    cardPlayer: @Composable (Modifier) -> Unit = {},
    image: @Composable (LinkPreviewImage, Modifier) -> Unit = { picture, pictureModifier -> LinkPreviewPicture(picture, pictureModifier) },
) {
    val accent = preview.accentBarColor
    val layout = preview.layout
    val startPadding = if (accent != null) ACCENT_BAR_WIDTH + CARD_PADDING else CARD_PADDING
    // An upright video's card hugs its frame, the text wrapping in it, rather than leaving empty space beside it
    val portraitHeight = portraitVideoHeight(LocalConfiguration.current.screenHeightDp.dp)
    val width = if (preview.video?.isPortrait == true && layout == LinkPreviewLayout.LargeImage) {
        Modifier.width(portraitHeight * PORTRAIT_VIDEO_ASPECT_RATIO + startPadding + CARD_PADDING)
    } else {
        Modifier.fillMaxWidth()
    }
    Column(
        modifier = modifier
            .widthIn(max = LINK_PREVIEW_CARD_MAX_WIDTH)
            .then(width)
            .clip(CARD_SHAPE)
            .background(linkCardSurface)
            .border(1.dp, linkCardBorder, CARD_SHAPE)
            .then(
                if (accent != null) {
                    Modifier.drawBehind { drawRect(accent, size = Size(ACCENT_BAR_WIDTH.toPx(), size.height)) }
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onOpen)
            .padding(start = startPadding, end = CARD_PADDING, top = 10.dp, bottom = 12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LinkPreviewText(preview = preview, modifier = Modifier.weight(1f))
            val picture = preview.image
            if (layout == LinkPreviewLayout.Thumbnail && picture != null) {
                image(
                    picture,
                    Modifier
                        .padding(top = 2.dp)
                        .size(THUMBNAIL_SIZE)
                        .clip(RoundedCornerShape(6.dp))
                )
            }
            if (onHide != null) {
                Icon(
                    imageVector = CompoundIcons.Close(),
                    contentDescription = stringResource(R.string.screen_room_link_preview_hide),
                    tint = ElementTheme.colors.iconTertiary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onHide)
                        .padding(2.dp)
                        .size(16.dp),
                )
            }
        }
        if (layout == LinkPreviewLayout.LargeImage) {
            Spacer(Modifier.height(10.dp))
            LargePicture(
                preview = preview,
                video = CardVideo(videoState, onPlay = onPlay, onFullScreen = onFullScreen, onPopOut = onPopOut, onBringBack = onBringBack),
                portraitHeight = portraitHeight,
                cardPlayer = cardPlayer,
                image = image,
            )
        }
    }
}

@Composable
private fun LinkPreviewText(preview: LinkPreview, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        preview.siteLabel?.let {
            Text(
                text = it,
                style = ElementTheme.typography.fontBodyXsRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        preview.title?.let {
            Text(
                text = it,
                style = ElementTheme.typography.fontBodyMdMedium,
                color = ElementTheme.colors.textLinkExternal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        preview.cardDescription?.let {
            Text(
                text = it,
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** What the frame of a card's video shows, and what its buttons do. */
private class CardVideo(
    val state: LinkCardVideoState,
    val onPlay: (() -> Unit)?,
    val onFullScreen: (() -> Unit)?,
    val onPopOut: (() -> Unit)?,
    val onBringBack: (() -> Unit)?,
)

@Composable
private fun LargePicture(
    preview: LinkPreview,
    video: CardVideo,
    portraitHeight: Dp,
    cardPlayer: @Composable (Modifier) -> Unit,
    image: @Composable (LinkPreviewImage, Modifier) -> Unit,
) {
    val picture = preview.image
    val isVideo = preview.video != null
    val isPortrait = preview.video?.isPortrait == true
    val state = if (isVideo) video.state else LinkCardVideoState.Idle()
    // An upright frame is at the card's start, rather than across it with the clip in a narrow band in its middle
    val frame = if (isPortrait) Modifier.height(portraitHeight) else Modifier.fillMaxWidth()
    Box(
        modifier = frame
            .aspectRatio(pictureAspectRatio(preview), matchHeightConstraintsFirst = isPortrait)
            .clip(RoundedCornerShape(6.dp))
            .background(if (isVideo) Color.Black else ElementTheme.colors.bgSubtlePrimary),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null && state != LinkCardVideoState.InCard) {
            // Dimmed while the mini player has the video
            val pictureModifier = if (state == LinkCardVideoState.InMiniPlayer) Modifier.alpha(DIMMED_PICTURE_ALPHA) else Modifier
            image(picture, pictureModifier.fillMaxSize())
        }
        if (isVideo) {
            when (state) {
                is LinkCardVideoState.Idle -> {
                    // Before it plays, or stopped before its end: one ▶, and where it was left
                    state.resumeAt?.let { ResumeMarks(resumeAt = it, modifier = Modifier.matchParentSize()) }
                    video.onPlay?.let { PlayButton(resumeAt = state.resumeAt, onPlay = it) }
                }
                LinkCardVideoState.InCard -> cardPlayer(Modifier.fillMaxSize())
                LinkCardVideoState.InMiniPlayer -> InMiniPlayer(onBringBack = video.onBringBack)
            }
            // In the frame's corner: the video in the mini player, and over the whole screen
            Row(modifier = Modifier.align(Alignment.TopEnd)) {
                if (video.onPopOut != null && state != LinkCardVideoState.InMiniPlayer) {
                    CornerButton(
                        icon = CompoundIcons.PopOut(),
                        contentDescription = stringResource(R.string.screen_room_link_preview_pop_out),
                        onClick = video.onPopOut,
                    )
                }
                if (video.onFullScreen != null) {
                    CornerButton(
                        icon = CompoundIcons.Expand(),
                        contentDescription = stringResource(R.string.screen_room_link_preview_full_screen),
                        onClick = video.onFullScreen,
                    )
                }
            }
        }
    }
}

/** The ▶ of a video that does not play: from where it was left, if it was. */
@Composable
private fun PlayButton(resumeAt: VideoPosition?, onPlay: () -> Unit) {
    val time = resumeAt?.let { formatVideoTime(it.seconds) }
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onPlay),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CompoundIcons.PlaySolid(),
            contentDescription = if (time != null) {
                stringResource(R.string.screen_room_link_preview_play_from, time)
            } else {
                stringResource(R.string.screen_room_link_preview_play)
            },
            tint = Color.White,
            modifier = Modifier.size(28.dp),
        )
    }
}

/** A video stopped before its end: the time it is at, in the corner, and how far it had gone, if its length is known. */
@Composable
private fun ResumeMarks(resumeAt: VideoPosition, modifier: Modifier = Modifier) {
    val progress = resumeAt.durationSeconds?.let { (resumeAt.seconds / it).toFloat().coerceIn(0f, 1f) }
    Box(modifier = modifier) {
        Text(
            text = formatVideoTime(resumeAt.seconds),
            style = ElementTheme.typography.fontBodyXsMedium,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 6.dp, bottom = if (progress != null) 6.dp + RESUME_BAR_HEIGHT else 6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        if (progress != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(RESUME_BAR_HEIGHT)
                    .background(Color.White.copy(alpha = 0.3f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(Color.White)
                )
            }
        }
    }
}

/** While the mini player has the video: "Playing in the mini player", and the button that brings it back here. */
@Composable
private fun InMiniPlayer(onBringBack: (() -> Unit)?) {
    Column(
        modifier = Modifier.padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.screen_room_link_preview_playing_in_mini_player),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        if (onBringBack != null) {
            Text(
                text = stringResource(R.string.screen_room_link_preview_bring_back),
                style = ElementTheme.typography.fontBodySmMedium,
                color = Color.Black,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(role = Role.Button, onClick = onBringBack)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** A button in the frame's corner: a white icon on a dark disc, which reads over any picture or player. */
@Composable
private fun CornerButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** The picture of a video while the mini player has it. */
private const val DIMMED_PICTURE_ALPHA = 0.35f

/** The bar of how far a video stopped before its end had gone. */
private val RESUME_BAR_HEIGHT = 3.dp

/**
 * The wide picture's or the video's frame. The height is known from the picture's size before it is loaded: the
 * timeline does not move when it comes. A video's frame is 16:9, or 9:16 for an upright one (a Short).
 */
internal fun pictureAspectRatio(preview: LinkPreview): Float {
    val video = preview.video
    if (video != null) return if (video.isPortrait) PORTRAIT_VIDEO_ASPECT_RATIO else VIDEO_ASPECT_RATIO
    val width = preview.image?.width ?: return VIDEO_ASPECT_RATIO
    val height = preview.image.height?.takeIf { it > 0 } ?: return VIDEO_ASPECT_RATIO
    return (width.toFloat() / height).coerceIn(1f, 3f)
}

/** The bar down the card's left side: only in a site's own colour (`theme-color`), none otherwise. */
internal val LinkPreview.accentBarColor: Color?
    get() = themeColor?.let(::Color)

/**
 * The card's surface. In Lattice's dark styles it is the style's card step, a little above the chat, as the timeline
 * gives it (timelineColors); elsewhere the theme's raised step.
 */
private val linkCardSurface: Color
    @Composable get() = ElementTheme.colors.bgSubtleSecondary

/** The hairline round the card: the theme's line between surfaces. */
private val linkCardBorder: Color
    @Composable get() = ElementTheme.colors.separatorPrimary

/** The preview's picture, from the homeserver's media: decrypted for a bundled one of an encrypted room. */
@Composable
private fun LinkPreviewPicture(picture: LinkPreviewImage, modifier: Modifier = Modifier) {
    val kind = if (picture.isEncrypted) {
        MediaRequestData.Kind.Content
    } else {
        MediaRequestData.Kind.Thumbnail(width = 800, height = 800)
    }
    AsyncImage(
        model = MediaRequestData(picture.source, kind),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

/** The cards leave this much of the timeline's width free, on the side away from their message's sender. */
internal val LINK_PREVIEW_CARDS_END_MARGIN = 48.dp
