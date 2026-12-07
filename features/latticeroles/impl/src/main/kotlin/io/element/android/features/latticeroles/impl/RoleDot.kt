/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.matrix.ui.roles.rememberReadableRoleColor

/** A role's dot: its colour made readable on the theme's background, or the tertiary icon colour for a role without one. */
@Composable
internal fun RoleDot(
    color: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(rememberReadableRoleColor(color) ?: ElementTheme.colors.iconTertiary, CircleShape)
    )
}
