/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.members

import io.element.android.libraries.matrix.api.core.UserId

sealed interface AddRoleMembersEvent {
    data class ToggleMember(val userId: UserId) : AddRoleMembersEvent

    data object Add : AddRoleMembersEvent

    data object DismissError : AddRoleMembersEvent
}
