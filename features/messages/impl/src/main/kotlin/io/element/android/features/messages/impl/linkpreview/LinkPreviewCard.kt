/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrixmedia.api.MediaRequestData

/** Lattice: a card is at most this wide, as the desktop app's. */
val LINK_PREVIEW_CARD_MAX_WIDTH = 400.dp
private val THUMBNAIL_SIZE = 72.dp
private val ACCENT_BAR_WIDTH = 4.dp
private const val VIDEO_ASPECT_RATIO = 16f / 9f

/**
 * Lattice: a link's preview card, as Discord's: on a subtle surface, with a bar on the left in the site's colour; the
 * site's name, a title and a description; a small picture on the right, or a wide one under the text. A video's
 * picture has a ▶, which plays it in the mini player. Nothing is loaded from a video site until then.
 *
 * @param preview what the card shows.
 * @param onOpen opens the link.
 * @param onPlay plays the video, for a card of one.
 * @param onHide hides the cards of the message, for the user's own.
 * @param modifier the card's modifier.
 * @param image draws a picture of the preview; the homeserver's media by default.
 */
@Composable
fun LinkPreviewCard(
    preview: LinkPreview,
    onOpen: () -> Unit,
    onPlay: (() -> Unit)?,
    onHide: (() -> Unit)?,
    modifier: Modifier = Modifier,
    image: @Composable (LinkPreviewImage, Modifier) -> Unit = { picture, pictureModifier -> LinkPreviewPicture(picture, pictureModifier) },
) {
    val accent = preview.themeColor?.let(::Color) ?: ElementTheme.colors.bgAccentRest
    val layout = preview.layout
    Column(
        modifier = modifier
            .widthIn(max = LINK_PREVIEW_CARD_MAX_WIDTH)
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(ElementTheme.colors.bgSubtleSecondary)
            .drawBehind { drawRect(accent, size = Size(ACCENT_BAR_WIDTH.toPx(), size.height)) }
            .clickable(onClick = onOpen)
            .padding(start = ACCENT_BAR_WIDTH + 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp)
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
            LargePicture(preview = preview, onPlay = onPlay, image = image)
        }
    }
}

@Composable
private fun LinkPreviewText(preview: LinkPreview, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        preview.displaySiteName?.let {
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
        preview.description?.let {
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

@Composable
private fun LargePicture(
    preview: LinkPreview,
    onPlay: (() -> Unit)?,
    image: @Composable (LinkPreviewImage, Modifier) -> Unit,
) {
    val picture = preview.image
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatioOf(preview))
            .clip(RoundedCornerShape(6.dp))
            .background(if (preview.video != null) Color.Black else ElementTheme.colors.bgSubtlePrimary),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            image(picture, Modifier.fillMaxSize())
        }
        val video = preview.video
        if (video != null && onPlay != null) {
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
                    contentDescription = stringResource(R.string.screen_room_link_preview_play),
                    tint = Color.White,
                    modifier = Modifier.size(28.dp),
                )
            }
            providerName(video, preview)?.let { provider ->
                Text(
                    text = provider,
                    style = ElementTheme.typography.fontBodyXsMedium,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** The height is known from the picture's size before it is loaded: the timeline does not move when it comes. */
private fun aspectRatioOf(preview: LinkPreview): Float {
    if (preview.video != null) return VIDEO_ASPECT_RATIO
    val width = preview.image?.width ?: return VIDEO_ASPECT_RATIO
    val height = preview.image.height?.takeIf { it > 0 } ?: return VIDEO_ASPECT_RATIO
    return (width.toFloat() / height).coerceIn(1f, 3f)
}

private fun providerName(video: VideoEmbed, preview: LinkPreview): String? = when (video) {
    is VideoEmbed.YouTube -> "YouTube"
    is VideoEmbed.Vimeo -> "Vimeo"
    is VideoEmbed.File -> preview.displaySiteName
}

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
