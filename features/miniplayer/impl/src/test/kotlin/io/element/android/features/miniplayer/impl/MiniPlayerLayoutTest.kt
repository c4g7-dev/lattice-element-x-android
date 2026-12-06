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
    fun `in a small area the window stays in it`() {
        val small = area.copy(size = IntSize(500, 600))
        val offset = cornerOffset(MiniPlayerCorner.BottomRight, window, small)
        assertThat(offset.x).isAtLeast(small.margin)
        assertThat(offset.y).isAtLeast(small.topClearance + small.margin)
    }
}
