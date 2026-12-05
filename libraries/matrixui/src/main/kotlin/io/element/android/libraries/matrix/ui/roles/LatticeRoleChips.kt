/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.roles.LatticeRole
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Lattice: a member's roles on their profile, as on the desktop: a small chip per role, highest first, each with a dot in
 * the role's colour (made readable on the theme's background) and the role's name. A role without a colour has a grey dot.
 * Nothing is drawn for no roles.
 */
@Composable
fun LatticeRoleChips(
    roles: ImmutableList<LatticeRole>,
    modifier: Modifier = Modifier,
) {
    if (roles.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        roles.forEach { role -> LatticeRoleChip(role) }
    }
}

@Composable
private fun LatticeRoleChip(role: LatticeRole) {
    val dotColor = rememberReadableRoleColor(role.color) ?: ElementTheme.colors.iconTertiary
    Row(
        modifier = Modifier
            .background(ElementTheme.colors.bgSubtleSecondary, RoundedCornerShape(8.dp))
            .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(dotColor, CircleShape)
        )
        Text(
            modifier = Modifier.padding(start = 6.dp),
            text = role.name,
            style = ElementTheme.typography.fontBodySmMedium,
            color = ElementTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun LatticeRoleChipsPreview() = ElementPreview {
    LatticeRoleChips(
        modifier = Modifier.padding(16.dp),
        roles = persistentListOf(
            LatticeRole(id = "admin", name = "Admin", color = 0xe5484d, hoist = true),
            LatticeRole(id = "mod", name = "Moderator", color = 0x30a46c, hoist = true),
            LatticeRole(id = "sun", name = "Sunshine", color = 0xffee00, hoist = false),
            LatticeRole(id = "night", name = "Night owls", color = 0x1a1a40, hoist = false),
            LatticeRole(id = "bots", name = "Bots", color = null, hoist = true),
        ),
    )
}
