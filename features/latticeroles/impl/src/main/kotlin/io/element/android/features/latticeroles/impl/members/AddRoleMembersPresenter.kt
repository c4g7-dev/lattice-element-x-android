/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.members

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.features.latticeroles.impl.holdersOf
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import io.element.android.libraries.matrix.api.roles.latticeRolesPermissions
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.api.room.toMatrixUser
import io.element.android.libraries.matrix.ui.roles.LatticeRolesEditor
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.launch

/**
 * Gives the role [roleId] of the room in scope to members chosen among its joined members who do not have it yet, one
 * `io.lattice.member_roles` each, as on the desktop.
 */
@AssistedInject
class AddRoleMembersPresenter(
    @Assisted private val roleId: String,
    private val room: JoinedRoom,
    private val editor: LatticeRolesEditor,
) : Presenter<AddRoleMembersState> {
    @AssistedFactory
    fun interface Factory {
        fun create(roleId: String): AddRoleMembersPresenter
    }

    @Composable
    override fun present(): AddRoleMembersState {
        val coroutineScope = rememberCoroutineScope()
        val searchQuery = rememberTextFieldState()
        val permissions by room.permissionsAsState(LatticeRolesPermissions.NONE) { it.latticeRolesPermissions() }
        val membersState by room.membersStateFlow.collectAsState()
        var server by remember { mutableStateOf<LatticeRoles?>(null) }
        val selected = remember { mutableStateListOf<UserId>() }
        var addAction by remember { mutableStateOf<AsyncAction<Unit>>(AsyncAction.Uninitialized) }
        var isDone by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) { room.updateMembers() }
        LaunchedEffect(Unit) {
            editor.ownRolesFlow(room.roomId).collect { result -> result.onSuccess { server = it } }
        }

        val everyone = remember(server, membersState) {
            val roles = server ?: return@remember null
            val roomMembers = membersState.roomMembers() ?: return@remember null
            val holders = roles.holdersOf(roleId, roomMembers.associateBy { it.userId })
            roomMembers
                .filter { it.membership == RoomMembershipState.JOIN && it.userId !in holders }
                .map { it.toMatrixUser() }
                .sortedWith(compareBy({ (it.displayName ?: it.userId.value).lowercase() }, { it.userId.value }))
        }
        val query = searchQuery.text.toString().trim().lowercase()
        val candidates = remember(everyone, query) {
            val all = everyone ?: return@remember AsyncData.Loading()
            AsyncData.Success(
                all.filter { query.isEmpty() || it.displayName.orEmpty().lowercase().contains(query) || it.userId.value.lowercase().contains(query) }
                    .toImmutableList()
            )
        }

        fun add() {
            val chosen = selected.toList()
            if (chosen.isEmpty() || addAction.isLoading()) return
            addAction = AsyncAction.Loading
            coroutineScope.launch {
                val failed = chosen.filter { userId -> editor.setMemberRole(room.roomId, userId, roleId, assigned = true).isFailure }
                selected.retainAll(failed)
                if (failed.isEmpty()) {
                    addAction = AsyncAction.Uninitialized
                    isDone = true
                } else {
                    addAction = AsyncAction.Failure(IllegalStateException("${failed.size} of ${chosen.size} could not be given the role"))
                }
            }
        }

        fun handleEvent(event: AddRoleMembersEvent) {
            when (event) {
                is AddRoleMembersEvent.ToggleMember -> if (!selected.remove(event.userId)) selected.add(event.userId)
                AddRoleMembersEvent.Add -> add()
                AddRoleMembersEvent.DismissError -> addAction = AsyncAction.Uninitialized
            }
        }

        return AddRoleMembersState(
            searchQuery = searchQuery,
            candidates = candidates,
            hasCandidates = everyone?.isNotEmpty() ?: true,
            selected = selected.toImmutableSet(),
            canAdd = permissions.canAssignRoles && selected.isNotEmpty() && !addAction.isLoading(),
            addAction = addAction,
            isDone = isDone,
            eventSink = ::handleEvent,
        )
    }
}
