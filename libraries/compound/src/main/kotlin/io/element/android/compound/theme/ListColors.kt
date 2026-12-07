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
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import io.element.android.compound.tokens.generated.SemanticColors

/**
 * Lattice: the room list's own colours, around the screen that shows it. In the stepped style the list is a step
 * brighter than every other screen, and what sits on it (a field, a filter, a pressed row, a menu) a step brighter than
 * the list; in Midnight the list's greys are the timeline's but for those. Nothing changes in other themes.
 */
@Composable
fun ListColors(content: @Composable () -> Unit) = SurfaceColors(SemanticColors::forList, content)

/**
 * Lattice: the timeline's own colours, to give to the list of messages (not the composer) with its other composition
 * locals. Other people's messages, link cards and reactions take the quieter card step there, as the desktop's do,
 * rather than the composer's raised one. Nothing changes in other themes.
 */
@Composable
fun timelineColors(): ProvidedValue<SemanticColors> {
    val base = LocalCompoundColors.current
    val greys = LocalLatticeGreys.current
    val colors = remember(base, greys) { greys?.let { base.forTimeline(it) } ?: base }
    return LocalCompoundColors provides colors
}

@Composable
private fun SurfaceColors(
    colorsOf: SemanticColors.(LatticeDarkGreys) -> SemanticColors,
    content: @Composable () -> Unit,
) {
    val greys = LocalLatticeGreys.current
    if (greys == null) {
        content()
        return
    }
    val base = LocalCompoundColors.current
    val colors = remember(base, greys) { base.colorsOf(greys) }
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

internal fun SemanticColors.forList(greys: LatticeDarkGreys): SemanticColors = copy(
    bgCanvasDefault = greys.list,
    bgCanvasDefaultLevel1 = greys.float,
    bgCanvasDisabled = greys.listRaised,
    bgSubtleSecondary = greys.listRaised,
    bgSubtleSecondaryLevel0 = greys.list,
    bgSubtleTertiary = greys.listRaised,
    bgBadgeDefault = greys.list,
    bgActionSecondaryRest = greys.list,
    bgActionTertiaryRest = greys.list,
    bgActionTertiaryHovered = greys.listRaised,
    gradientCriticalStop2 = greys.list,
    gradientInfoStop2 = greys.list,
)

internal fun SemanticColors.forTimeline(greys: LatticeDarkGreys): SemanticColors = copy(
    bgSubtleSecondary = greys.card,
)
