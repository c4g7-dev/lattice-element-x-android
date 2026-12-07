/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.members.details.roles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.ui.roles.LatticeRolesEditor
import io.element.android.libraries.matrix.ui.roles.LatticeRolesSource
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * Lattice: gives the member [userId] the roles that apply to the room, or takes them away, as the desktop's member info
 * does. The roles and the permission are those of the room that holds the roles (the space, mostly). A change is shown at
 * once and kept until the homeserver agrees, or taken back where it fails.
 */
@AssistedInject
class MemberRolesPresenter(
    @Assisted private val userId: UserId,
    private val room: JoinedRoom,
    private val rolesSource: LatticeRolesSource,
    private val editor: LatticeRolesEditor,
) : Presenter<MemberRolesState> {
    @AssistedFactory
    fun interface Factory {
        fun create(userId: UserId): MemberRolesPresenter
    }

    @Composable
    override fun present(): MemberRolesState {
        val coroutineScope = rememberCoroutineScope()
        val roles by remember { rolesSource.rolesFlow(room.roomId) }.collectAsState(LatticeRoles.NONE)
        val latestRoles by rememberUpdatedState(roles)
        val sourceRoomId = roles.sourceRoomId
        val permissions by produceState(LatticeRolesPermissions.NONE, sourceRoomId) {
            value = LatticeRolesPermissions.NONE
            if (sourceRoomId != null) editor.permissionsFlow(sourceRoomId).collect { value = it }
        }
        // Per role, what the user asked for and the homeserver has not echoed yet
        val pending = remember { mutableStateMapOf<String, Boolean>() }
        // The roles whose change is still on its way
        val inFlight = remember { mutableStateMapOf<String, Unit>() }
        var failed by remember { mutableStateOf(false) }

        fun prune() {
            val theirs = latestRoles.rolesOf(userId).map { it.id }.toSet()
            pending.keys
                .filter { roleId -> roleId !in inFlight && pending[roleId] == theirs.contains(roleId) }
                .forEach { pending.remove(it) }
        }

        LaunchedEffect(roles) { prune() }

        fun setRole(roleId: String, assigned: Boolean) {
            val source = sourceRoomId ?: return
            if (roleId in inFlight) return
            pending[roleId] = assigned
            inFlight[roleId] = Unit
            failed = false
            coroutineScope.launch {
                editor.setMemberRole(source, userId, roleId, assigned)
                    .onSuccess {
                        inFlight.remove(roleId)
                        prune()
                        // Should the echo never come, the checkbox goes back to what the room says
                        delay(PENDING_ECHO_TIMEOUT)
                        if (roleId !in inFlight && pending[roleId] == assigned) pending.remove(roleId)
                    }
                    .onFailure {
                        inFlight.remove(roleId)
                        pending.remove(roleId)
                        failed = true
                    }
            }
        }

        fun handleEvent(event: MemberRolesEvent) {
            when (event) {
                is MemberRolesEvent.SetRole -> setRole(event.roleId, event.assigned)
                MemberRolesEvent.DismissError -> failed = false
            }
        }

        val canAssign = permissions.canAssignRoles && !roles.isEmpty
        val theirs = roles.rolesOf(userId)
        val options = if (canAssign) {
            roles.roles.map { role ->
                MemberRoleOption(
                    role = role,
                    isAssigned = pending[role.id] ?: (role in theirs),
                    isPending = role.id in pending,
                )
            }.toImmutableList()
        } else {
            persistentListOf()
        }
        return MemberRolesState(
            canAssign = canAssign,
            options = options,
            failed = failed,
            eventSink = ::handleEvent,
        )
    }

    companion object {
        /** How long a change that went through waits for the homeserver's echo before it is let go of, as on the desktop. */
        val PENDING_ECHO_TIMEOUT = 20.seconds
    }
}
