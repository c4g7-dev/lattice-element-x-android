/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.VideoEmbed
import org.junit.Test

class LinkPreviewCardTest {
    @Test
    fun `no bar, but in a site's own colour`() {
        assertThat(aLinkPreview(themeColor = null).accentBarColor).isNull()
        assertThat(aLinkPreview(themeColor = 0xFFE8743B.toInt()).accentBarColor).isEqualTo(Color(0xFFE8743B))
    }

    @Test
    fun `a Short's frame is upright, other videos' wide, a picture's its own`() {
        val short = aLinkPreview(image = aLinkPreviewImage(480, 360), video = VideoEmbed.YouTube("aBc_12-xYz9", 0, isShort = true))
        assertThat(pictureAspectRatio(short)).isEqualTo(9f / 16f)
        assertThat(pictureAspectRatio(short.copy(video = VideoEmbed.YouTube("aBc_12-xYz9", 0)))).isEqualTo(16f / 9f)
        assertThat(pictureAspectRatio(short.copy(video = VideoEmbed.Vimeo("76979871", null)))).isEqualTo(16f / 9f)
        assertThat(pictureAspectRatio(aLinkPreview(image = aLinkPreviewImage(1200, 600)))).isEqualTo(2f)
    }

    @Test
    fun `a Short's frame is 340 dp high, but less than half of a small phone's height`() {
        assertThat(portraitVideoHeight(915.dp)).isEqualTo(340.dp)
        assertThat(portraitVideoHeight(640.dp)).isEqualTo(288.dp)
        // Not known (a preview): the full height
        assertThat(portraitVideoHeight(0.dp)).isEqualTo(340.dp)
    }
}
