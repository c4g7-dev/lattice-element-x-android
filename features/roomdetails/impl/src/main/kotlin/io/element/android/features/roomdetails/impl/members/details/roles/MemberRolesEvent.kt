/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.members.details.roles

sealed interface MemberRolesEvent {
    data class SetRole(val roleId: String, val assigned: Boolean) : MemberRolesEvent

    data object DismissError : MemberRolesEvent
}
