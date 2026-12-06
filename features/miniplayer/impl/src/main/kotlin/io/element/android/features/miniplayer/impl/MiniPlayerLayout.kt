/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/** Lattice: the corners of the screen the mini player rests in. */
enum class MiniPlayerCorner {
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,
}

/**
 * Lattice: where the mini player may rest: the content area, less what it must stay clear of, the composer at the
 * bottom and the top bar of the screens at the top. In pixels.
 */
data class MiniPlayerArea(
    val size: IntSize,
    val margin: Int,
    val topClearance: Int,
    val bottomClearance: Int,
)

/** The position of a window of [windowSize] resting in [corner] of [area], measured from the left. */
fun cornerOffset(corner: MiniPlayerCorner, windowSize: IntSize, area: MiniPlayerArea): IntOffset {
    val left = area.margin
    val right = (area.size.width - windowSize.width - area.margin).coerceAtLeast(left)
    val top = area.topClearance + area.margin
    val bottom = (area.size.height - windowSize.height - area.bottomClearance - area.margin).coerceAtLeast(top)
    return when (corner) {
        MiniPlayerCorner.TopLeft -> IntOffset(left, top)
        MiniPlayerCorner.TopRight -> IntOffset(right, top)
        MiniPlayerCorner.BottomLeft -> IntOffset(left, bottom)
        MiniPlayerCorner.BottomRight -> IntOffset(right, bottom)
    }
}

/** The corner nearest to the centre of a window of [windowSize] dropped at [position]: where it snaps to. */
fun nearestCorner(position: IntOffset, windowSize: IntSize, area: MiniPlayerArea): MiniPlayerCorner {
    val centreX = position.x + windowSize.width / 2
    val centreY = position.y + windowSize.height / 2
    val isLeft = centreX < area.size.width / 2
    val isTop = centreY < area.size.height / 2
    return when {
        isTop && isLeft -> MiniPlayerCorner.TopLeft
        isTop -> MiniPlayerCorner.TopRight
        isLeft -> MiniPlayerCorner.BottomLeft
        else -> MiniPlayerCorner.BottomRight
    }
}
