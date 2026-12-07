/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRole
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import io.element.android.libraries.matrix.ui.roles.LatticeRolesEditor
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** A [LatticeRolesEditor] for the screens that only ask whether roles can be edited. */
class FakeLatticeRolesEditor(
    private val offersRolesSettingsResult: (RoomId) -> Boolean = { false },
    private val permissions: LatticeRolesPermissions = LatticeRolesPermissions.NONE,
) : LatticeRolesEditor {
    override fun ownRolesFlow(roomId: RoomId): Flow<Result<LatticeRoles>> = lambdaError()

    override fun permissionsFlow(roomId: RoomId): Flow<LatticeRolesPermissions> = flowOf(permissions)

    override suspend fun offersRolesSettings(roomId: RoomId): Boolean = offersRolesSettingsResult(roomId)

    override suspend fun changeRoles(roomId: RoomId, change: (List<LatticeRole>) -> List<LatticeRole>): Result<Unit> = lambdaError()

    override suspend fun setMemberRole(roomId: RoomId, userId: UserId, roleId: String, assigned: Boolean): Result<Unit> = lambdaError()
}
