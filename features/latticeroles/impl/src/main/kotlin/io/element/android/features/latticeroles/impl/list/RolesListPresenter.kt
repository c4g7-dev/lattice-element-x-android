/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.latticeroles.impl.holdersOf
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import io.element.android.libraries.matrix.api.roles.LatticeRolesWriter
import io.element.android.libraries.matrix.api.roles.latticeRolesPermissions
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.ui.roles.LatticeRolesEditor
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * The Roles settings of the room in scope: its own roles (not those of a parent) and how many members have each. A move
 * is shown at once, and a run of moves is sent once, as the order it ends in ([REORDER_DELAY]), as on the desktop; the list
 * follows the homeserver again once it has answered.
 */
@Inject
class RolesListPresenter(
    private val room: JoinedRoom,
    private val editor: LatticeRolesEditor,
) : Presenter<RolesListState> {
    @Composable
    override fun present(): RolesListState {
        val coroutineScope = rememberCoroutineScope()
        val permissions by room.permissionsAsState(LatticeRolesPermissions.NONE) { it.latticeRolesPermissions() }
        val membersState by room.membersStateFlow.collectAsState()
        var server by remember { mutableStateOf<AsyncData<LatticeRoles>>(AsyncData.Loading()) }
        // The order the user's moves leave the roles in, until the homeserver has it
        var expectedOrder by remember { mutableStateOf<List<String>?>(null) }
        var writes by remember { mutableIntStateOf(0) }
        var reorderJob by remember { mutableStateOf<Job?>(null) }
        var saveFailed by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) { room.updateMembers() }
        LaunchedEffect(Unit) {
            editor.ownRolesFlow(room.roomId).collect { result ->
                result
                    .onSuccess {
                        server = AsyncData.Success(it)
                        if (writes == 0 && reorderJob == null) expectedOrder = null
                    }
                    .onFailure { if (!server.isSuccess()) server = AsyncData.Failure(it) }
            }
        }

        val members = remember(membersState) { membersState.roomMembers().orEmpty().associateBy { it.userId } }
        val shown = remember(server, expectedOrder, members) {
            server.map { roles ->
                val order = expectedOrder
                val ranked = if (order == null) roles.roles else LatticeRolesWriter.withRoleOrder(roles.roles, order)
                ranked.map { RoleRow(role = it, memberCount = roles.holdersOf(it.id, members).size) }.toImmutableList()
            }
        }

        fun move(roleId: String, up: Boolean) {
            // From the state as it is now, not as the screen last drew it, so that quick taps add up
            val roles = server.dataOrNull()?.roles ?: return
            val order = (expectedOrder?.let { LatticeRolesWriter.withRoleOrder(roles, it) } ?: roles).map { it.id }.toMutableList()
            val from = order.indexOf(roleId)
            val to = if (up) from - 1 else from + 1
            if (from < 0 || to !in order.indices) return
            order.add(to, order.removeAt(from))
            expectedOrder = order
            reorderJob?.cancel()
            reorderJob = coroutineScope.launch {
                delay(REORDER_DELAY)
                reorderJob = null
                val finalOrder = expectedOrder ?: return@launch
                writes++
                saveFailed = false
                editor.changeRoles(room.roomId) { roles -> LatticeRolesWriter.withRoleOrder(roles, finalOrder) }
                    .onFailure {
                        // The list goes back to what the homeserver has, then says why
                        expectedOrder = null
                        saveFailed = true
                    }
                writes--
            }
        }

        fun handleEvent(event: RolesListEvent) {
            when (event) {
                is RolesListEvent.Move -> move(event.roleId, event.up)
                RolesListEvent.DismissError -> saveFailed = false
            }
        }

        return RolesListState(
            roles = shown,
            canEdit = permissions.canEditRoles,
            saveFailed = saveFailed,
            eventSink = ::handleEvent,
        )
    }

    companion object {
        /** How long the order waits after the last move before it is sent, so that a run of moves is one change. */
        val REORDER_DELAY = 400.milliseconds
    }
}

private fun <T, R> AsyncData<T>.map(transform: (T) -> R): AsyncData<R> = when (this) {
    is AsyncData.Success -> AsyncData.Success(transform(data))
    is AsyncData.Failure -> AsyncData.Failure(error)
    is AsyncData.Loading -> AsyncData.Loading()
    AsyncData.Uninitialized -> AsyncData.Uninitialized
}
