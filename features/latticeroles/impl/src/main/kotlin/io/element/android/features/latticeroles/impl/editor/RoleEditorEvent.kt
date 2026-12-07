/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.editor

import io.element.android.libraries.matrix.api.core.UserId

sealed interface RoleEditorEvent {
    data class SetName(val name: String) : RoleEditorEvent

    /** A colour of the palette, `0xRRGGBB`, or null for no colour. */
    data class SetColor(val color: Int?) : RoleEditorEvent

    /** The custom colour field as typed: the colour is taken as soon as it is one, and cleared with the field. */
    data class SetCustomHex(val text: String) : RoleEditorEvent

    data class SetHoist(val hoist: Boolean) : RoleEditorEvent

    data object Save : RoleEditorEvent

    data class RemoveMember(val userId: UserId) : RoleEditorEvent

    data object AskDelete : RoleEditorEvent

    data object CancelDelete : RoleEditorEvent

    data object ConfirmDelete : RoleEditorEvent

    data object DismissError : RoleEditorEvent
}
