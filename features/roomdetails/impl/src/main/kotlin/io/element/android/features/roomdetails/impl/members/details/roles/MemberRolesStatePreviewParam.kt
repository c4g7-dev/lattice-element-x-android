/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.members.details.roles

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.roles.aLatticeRolesPreview
import kotlinx.collections.immutable.toImmutableList

class MemberRolesStatePreviewParam : PreviewParameterProvider<MemberRolesState> {
    override val values: Sequence<MemberRolesState>
        get() = sequenceOf(
            aMemberRolesState(),
            aMemberRolesState(pendingRoleId = "owls"),
        )
}

/** Bruno's roles in the made-up space of the previews ([aLatticeRolesPreview]): Moderator and Regulars. */
internal fun aMemberRolesState(pendingRoleId: String? = null): MemberRolesState {
    val roles = aLatticeRolesPreview()
    val theirs = roles.rolesOf(UserId("@bruno:example.org"))
    return MemberRolesState(
        canAssign = true,
        options = roles.roles.map { role ->
            MemberRoleOption(role = role, isAssigned = role in theirs || role.id == pendingRoleId, isPending = role.id == pendingRoleId)
        }.toImmutableList(),
        failed = false,
        eventSink = {},
    )
}
