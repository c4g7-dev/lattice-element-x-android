/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.PlayerReport
import org.junit.Test

class PlayerReportsTest {
    @Test
    fun `the state of the page's video, as the web view hands it over`() {
        // Playing
        assertThat(parseVideoState("\"0,0,61.25,300.5\"")).isEqualTo(PlayerReport(61.25, 300.5, isPlaying = true))
        // Paused, its length not known yet
        assertThat(parseVideoState("\"1,0,12,-1\"")).isEqualTo(PlayerReport(12.0, null, isPlaying = false))
        // Ended
        assertThat(parseVideoState("\"1,1,300.5,300.5\"")).isEqualTo(PlayerReport(300.5, 300.5, isPlaying = false, hasEnded = true))
    }

    @Test
    fun `a page that cannot tell tells nothing`() {
        // No video yet, an ad, or no answer
        assertThat(parseVideoState("null")).isNull()
        assertThat(parseVideoState(null)).isNull()
        assertThat(parseVideoState("")).isNull()
        assertThat(parseVideoState("\"0,0,abc,1\"")).isNull()
        assertThat(parseVideoState("\"0,0,NaN,1\"")).isNull()
        assertThat(parseVideoState("\"1,0\"")).isNull()
    }

    @Test
    fun `the scripts read and pause the page's own video, and nothing else of the page`() {
        assertThat(READ_VIDEO_SCRIPT).contains("document.querySelector('video')")
        assertThat(READ_VIDEO_SCRIPT).contains("ad-showing")
        assertThat(PAUSE_VIDEO_SCRIPT).contains("v.pause()")
    }
}
