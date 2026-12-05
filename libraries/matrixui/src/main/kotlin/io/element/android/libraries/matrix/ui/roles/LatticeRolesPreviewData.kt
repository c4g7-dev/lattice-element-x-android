/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRole
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf

/**
 * Lattice: the roles of a made-up space on example.org, for previews: Admin and Moderator shown as groups of their own,
 * Regulars and Night owls (too dark for the dark theme, so made lighter there) not, and Bots, which nobody has. Ada is an
 * admin, Bruno and Chiara moderators, Bruno, Dmitri and Hana regulars, Elif a night owl; Fiona has no role.
 */
fun aLatticeRolesPreview() = LatticeRoles(
    roles = persistentListOf(
        LatticeRole(id = "admin", name = "Admin", color = 0xe5484d, hoist = true),
        LatticeRole(id = "mod", name = "Moderator", color = 0x30a46c, hoist = true),
        LatticeRole(id = "reg", name = "Regulars", color = 0x6875f5, hoist = false),
        LatticeRole(id = "owls", name = "Night owls", color = 0x1a1a40, hoist = false),
        LatticeRole(id = "bots", name = "Bots", color = null, hoist = true),
    ),
    memberRoleIds = persistentMapOf(
        UserId("@ada:example.org") to persistentListOf("admin", "reg"),
        UserId("@bruno:example.org") to persistentListOf("reg", "mod"),
        UserId("@chiara:example.org") to persistentListOf("mod"),
        UserId("@dmitri:example.org") to persistentListOf("reg"),
        UserId("@elif:example.org") to persistentListOf("owls"),
        UserId("@hana:example.org") to persistentListOf("reg"),
    ),
    sourceRoomId = RoomId("!space:example.org"),
)
