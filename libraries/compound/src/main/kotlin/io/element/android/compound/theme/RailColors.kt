/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.compound.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

/**
 * Lattice: the rail of spaces' own colours, as the desktop's: in the dark styles the darkest surface, a shade under the
 * room list beside it (Midnight) or the step below it (Dark), with what sits on it (Home's and "+"'s discs) as on the
 * list; in Lattice's light theme the grey of the desktop's light rail. Other themes draw it as the room list.
 */
@Composable
fun RailColors(content: @Composable () -> Unit) {
    val greys = LocalLatticeGreys.current
    val base = LocalCompoundColors.current
    val colors = remember(base, greys) {
        when {
            greys != null -> base.forList(greys).copy(bgCanvasDefault = greys.rail)
            base.isLight && base.bgAccentRest == InterComPalette.lightAccent -> base.copy(
                bgCanvasDefault = InterComPalette.lightRail,
                bgSubtleSecondary = InterComPalette.lightSurface,
            )
            else -> null
        }
    }
    if (colors == null) {
        ListColors(content)
        return
    }
    val materialColors = remember(colors) { colors.toMaterialColorScheme() }
    CompositionLocalProvider(LocalCompoundColors provides colors) {
        MaterialTheme(
            colorScheme = materialColors,
            shapes = MaterialTheme.shapes,
            typography = MaterialTheme.typography,
            content = content,
        )
    }
}
