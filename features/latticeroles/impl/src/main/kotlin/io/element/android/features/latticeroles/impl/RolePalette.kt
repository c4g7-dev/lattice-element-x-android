/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl

import io.element.android.libraries.matrix.api.roles.LatticeRolesParser
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Lattice: the twelve colours offered for a role, the desktop's (`ROLE_PALETTE`): each has a contrast of 3:1 or more against
 * the backgrounds of both themes, so none of them is changed on screen. They are colours of the event, `0xRRGGBB`, not of the
 * theme.
 */
internal object RolePalette {
    val colors: ImmutableList<Int> = persistentListOf(
        // red
        0xe5484d,
        // orange
        0xe0662c,
        // amber
        0xb7791f,
        // green
        0x2d9d66,
        // teal
        0x119c8c,
        // cyan
        0x0797b9,
        // blue
        0x3b8af5,
        // Lattice's accent
        0x6875f5,
        // purple
        0x8e4ec6,
        // magenta
        0xc44fc8,
        // pink
        0xe93d82,
        // grey
        0x868e96,
    )

    /** `0xRRGGBB` for what is typed as a colour, with or without `#`, in either case; null where it is not one. */
    fun readHex(text: String): Int? {
        val trimmed = text.trim()
        return LatticeRolesParser.parseColor(if (trimmed.startsWith("#")) trimmed else "#$trimmed")
    }
}
