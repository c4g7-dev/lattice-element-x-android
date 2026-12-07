/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.list

sealed interface RolesListEvent {
    /** Moves the role [roleId] one place up (towards the highest rank) or down. */
    data class Move(val roleId: String, val up: Boolean) : RolesListEvent

    data object DismissError : RolesListEvent
}
