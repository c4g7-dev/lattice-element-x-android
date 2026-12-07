/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.compound.theme

import androidx.compose.runtime.staticCompositionLocalOf
import io.element.android.compound.tokens.generated.SemanticColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Lattice: the greys the app is drawn with whenever it is dark (the Dark theme, or the system's when it follows it), as
 * the desktop's two dark themes have them. Chosen in the settings; [Midnight] until then.
 */
enum class DarkStyle {
    /** Near-black, the room list and the timeline one surface: the desktop's Lattice Midnight. */
    Midnight,

    /** Stepped greys, the room list a step brighter than the timeline: the desktop's Lattice Dark. */
    Dark,
}

/** The greys of this style. */
val DarkStyle.greys: LatticeDarkGreys
    get() = when (this) {
        DarkStyle.Midnight -> InterComPalette.midnight
        DarkStyle.Dark -> InterComPalette.stepped
    }

/** The palette of this style. */
val DarkStyle.colors: SemanticColors
    get() = when (this) {
        DarkStyle.Midnight -> interComColorsDark
        DarkStyle.Dark -> interComColorsDarkStepped
    }

/** The stored name of a style, [DarkStyle.Midnight] for none or one this version does not know. */
fun Flow<String?>.mapToDarkStyle(): Flow<DarkStyle> = map { name ->
    DarkStyle.entries.firstOrNull { it.name == name } ?: DarkStyle.Midnight
}

/** The dark style chosen in the settings, given by [ElementTheme]. */
internal val LocalDarkStyle = staticCompositionLocalOf { DarkStyle.Midnight }

/**
 * The greys the screen is drawn with, given by [ElementTheme]: null when it is not drawn with one of Lattice's dark
 * styles (the light theme, black, another palette), and then [ListColors] and [timelineColors] change nothing.
 */
internal val LocalLatticeGreys = staticCompositionLocalOf<LatticeDarkGreys?> { null }
