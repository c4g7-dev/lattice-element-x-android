/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRoles

/**
 * Lattice: the roles that apply to the room on screen, for the composables that colour a member's name at render time,
 * as the timeline's sender names do. [LatticeRoles.NONE] outside a room, and where no roles apply.
 */
val LocalLatticeRoles = compositionLocalOf { LatticeRoles.NONE }

/**
 * The colour of [userId]'s name in the room on screen: that of their highest role with a colour, made readable on the
 * theme's background; null where their roles give them none, and the caller keeps its own colour.
 */
@Composable
fun latticeRoleColorOf(userId: UserId, roles: LatticeRoles = LocalLatticeRoles.current): Color? = rememberReadableRoleColor(roles.colorOf(userId))

/** A role's colour, `0xRRGGBB`, made readable on the theme's background (see [RoleColors]); null for null. */
@Composable
fun rememberReadableRoleColor(color: Int?): Color? {
    val background = ElementTheme.colors.bgCanvasDefault
    val isLightTheme = ElementTheme.isLightTheme
    return remember(color, background, isLightTheme) {
        color?.let { Color(RoleColors.readable(color = it, background = background.toArgb(), isLightTheme = isLightTheme)) }
    }
}
