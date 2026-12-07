/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MiniPlayerLayoutTest {
    private val area = MiniPlayerArea(size = IntSize(1000, 2000), margin = 10, topClearance = 100, bottomClearance = 200)
    private val window = IntSize(600, 400)

    @Test
    fun `each corner keeps clear of the top bar and of the composer`() {
        assertThat(cornerOffset(MiniPlayerCorner.TopLeft, window, area)).isEqualTo(IntOffset(10, 110))
        assertThat(cornerOffset(MiniPlayerCorner.TopRight, window, area)).isEqualTo(IntOffset(390, 110))
        assertThat(cornerOffset(MiniPlayerCorner.BottomLeft, window, area)).isEqualTo(IntOffset(10, 1390))
        assertThat(cornerOffset(MiniPlayerCorner.BottomRight, window, area)).isEqualTo(IntOffset(390, 1390))
    }

    @Test
    fun `a window dropped snaps to the nearest corner`() {
        assertThat(nearestCorner(IntOffset(0, 0), window, area)).isEqualTo(MiniPlayerCorner.TopLeft)
        assertThat(nearestCorner(IntOffset(300, 500), window, area)).isEqualTo(MiniPlayerCorner.TopRight)
        assertThat(nearestCorner(IntOffset(-100, 1500), window, area)).isEqualTo(MiniPlayerCorner.BottomLeft)
        assertThat(nearestCorner(IntOffset(500, 1700), window, area)).isEqualTo(MiniPlayerCorner.BottomRight)
    }

    @Test
    fun `a wide video has a 16-9 window of the landscape width`() {
        val size = miniPlayerWindowSize(false, landscapeWidth = 640, area = area, barHeight = 120, minBarWidth = 400, minVideoHeight = 250)
        assertThat(size).isEqualTo(MiniPlayerWindowSize(width = 640, videoHeight = 360))
    }

    @Test
    fun `an upright video has the landscape window turned upright`() {
        val size = miniPlayerWindowSize(true, landscapeWidth = 1280, area = area, barHeight = 120, minBarWidth = 400, minVideoHeight = 250)
        assertThat(size).isEqualTo(MiniPlayerWindowSize(width = 720, videoHeight = 1280))
    }

    @Test
    fun `an upright window is as wide as its bar needs, its video 9-16 still`() {
        // A phone: 246 dp wide windows, 3 buttons of 48 dp and 8 dp of padding in the bar
        val phone = MiniPlayerArea(size = IntSize(411, 728), margin = 12, topClearance = 64, bottomClearance = 96)
        val size = miniPlayerWindowSize(true, landscapeWidth = 246, area = phone, barHeight = 44, minBarWidth = 152, minVideoHeight = 120)
        assertThat(size).isEqualTo(MiniPlayerWindowSize(width = 152, videoHeight = 270))
        // It fits: under the top bar, over the composer
        assertThat(64 + 12 + size.videoHeight + 44 + 12 + 96).isAtMost(728)
    }

    @Test
    fun `an upright window too high for the area is lowered to fit, keeping its bar's width`() {
        // The keyboard is open: the area is short
        val short = MiniPlayerArea(size = IntSize(411, 420), margin = 12, topClearance = 64, bottomClearance = 96)
        val size = miniPlayerWindowSize(true, landscapeWidth = 246, area = short, barHeight = 44, minBarWidth = 152, minVideoHeight = 120)
        assertThat(size).isEqualTo(MiniPlayerWindowSize(width = 152, videoHeight = 420 - 64 - 96 - 24 - 44))
        val tiny = short.copy(size = IntSize(411, 250))
        assertThat(miniPlayerWindowSize(true, 246, tiny, 44, 152, 120).videoHeight).isEqualTo(120)
    }

    @Test
    fun `in a small area the window stays in it`() {
        val small = area.copy(size = IntSize(500, 600))
        val offset = cornerOffset(MiniPlayerCorner.BottomRight, window, small)
        assertThat(offset.x).isAtLeast(small.margin)
        assertThat(offset.y).isAtLeast(small.topClearance + small.margin)
    }
}
