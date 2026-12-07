/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.runtime.Immutable
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.matrix.api.media.MediaSource
import java.net.URI
import java.net.URISyntaxException

/** Lattice: a picture is shown across the card from this width on, if it is wider than high. */
const val LINK_PREVIEW_LARGE_IMAGE_MIN_WIDTH = 400

/**
 * Lattice: a link of a message, which may show a preview card: its [url], and the preview the sender's app sent with
 * the message (MSC4095), if any.
 */
@Immutable
data class TimelineItemLinkPreview(
    val url: String,
    val bundled: LinkPreview?,
)

/**
 * The picture of a preview, from the homeserver's media; [source] holds what decrypts it, for a bundled one of an
 * encrypted room.
 */
@Immutable
data class LinkPreviewImage(
    val source: MediaSource,
    val width: Int?,
    val height: Int?,
    val mimeType: String?,
    val size: Long?,
) {
    val isEncrypted: Boolean get() = source.json != null
}

/**
 * Lattice: what a link's preview card shows. [video] is set for a video that plays in the app, by the URL rules
 * shared with the desktop app.
 */
@Immutable
data class LinkPreview(
    val url: String,
    val siteName: String?,
    val title: String?,
    val description: String?,
    val image: LinkPreviewImage?,
    val themeColor: Int?,
    val video: VideoEmbed?,
) {
    /** The site's name, otherwise the link's host. */
    val displaySiteName: String?
        get() = siteName?.takeIf { it.isNotBlank() } ?: hostOf(url)

    /** The site's name as the card shows it, small above the title: none when it only repeats the title. */
    val siteLabel: String?
        get() = displaySiteName?.takeUnless { GenericLinkPreviews.repeatsTitle(it, title) }

    /**
     * The description as the card shows it: none on a video site's card, which shows its title and its video, as
     * Discord's does (a video's description is long and says little), nor when it only repeats the title.
     */
    val cardDescription: String?
        get() = description?.takeUnless { video is VideoEmbed.YouTube || video is VideoEmbed.Vimeo || it == title }

    /** Whether there is something to show: a title, a description, a picture, or a video to play. */
    val hasContent: Boolean
        get() = !title.isNullOrBlank() || !description.isNullOrBlank() || image != null || video != null

    val layout: LinkPreviewLayout
        get() {
            val image = image
            return when {
                video != null -> LinkPreviewLayout.LargeImage
                image == null -> LinkPreviewLayout.TextOnly
                image.isLarge() -> LinkPreviewLayout.LargeImage
                else -> LinkPreviewLayout.Thumbnail
            }
        }

    private fun LinkPreviewImage.isLarge(): Boolean {
        val width = width ?: return false
        val height = height
        return width >= LINK_PREVIEW_LARGE_IMAGE_MIN_WIDTH && (height == null || width > height)
    }

    private companion object {
        fun hostOf(url: String): String? = try {
            URI(url).host?.removePrefix("www.")
        } catch (_: URISyntaxException) {
            null
        }
    }
}

enum class LinkPreviewLayout {
    /** No picture: the text only. */
    TextOnly,

    /** A small picture, on the right of the text. */
    Thumbnail,

    /** A wide picture, across the card under the text; videos have their ▶ on it. */
    LargeImage,
}
