/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.features.latticeroles.impl.RolePalette
import io.element.android.features.latticeroles.impl.holdersOf
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import io.element.android.libraries.matrix.api.roles.LatticeRolesWriter
import io.element.android.libraries.matrix.api.roles.latticeRolesPermissions
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.api.room.toMatrixUser
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.roles.LatticeRolesEditor
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

/**
 * The editor of the role [initialRoleId] of the room in scope, or of a new role for null, as on the desktop: the name (1 to
 * 32 characters, trimmed), a colour of the palette, of one's own or none, and whether it is displayed separately; who has
 * it, to take it from them; and deleting it. Saving a role that existed closes the editor; a new role stays open as itself,
 * so that members can be given it at once.
 */
@AssistedInject
class RoleEditorPresenter(
    @Assisted private val initialRoleId: String?,
    private val room: JoinedRoom,
    private val editor: LatticeRolesEditor,
) : Presenter<RoleEditorState> {
    @AssistedFactory
    fun interface Factory {
        fun create(initialRoleId: String?): RoleEditorPresenter
    }

    @Composable
    override fun present(): RoleEditorState {
        val coroutineScope = rememberCoroutineScope()
        val permissions by room.permissionsAsState(LatticeRolesPermissions.NONE) { it.latticeRolesPermissions() }
        val membersState by room.membersStateFlow.collectAsState()

        var roleId by remember { mutableStateOf(initialRoleId) }
        var server by remember { mutableStateOf<LatticeRoles?>(null) }
        // The fields of a role that exists are taken from it once, when it is first read
        var draftLoaded by remember { mutableStateOf(initialRoleId == null) }
        var seenOnServer by remember { mutableStateOf(false) }
        var name by remember { mutableStateOf("") }
        var nameTouched by remember { mutableStateOf(false) }
        var color by remember { mutableStateOf<Int?>(null) }
        var customHex by remember { mutableStateOf("") }
        var hoist by remember { mutableStateOf(false) }
        var saveAction by remember { mutableStateOf<AsyncAction<Unit>>(AsyncAction.Uninitialized) }
        var askingDelete by remember { mutableStateOf(false) }
        var memberChangeFailed by remember { mutableStateOf(false) }
        var isDone by remember { mutableStateOf(false) }
        // The members the role is being taken from, until the homeserver has it
        val pendingRemovals = remember { mutableStateMapOf<UserId, Unit>() }

        LaunchedEffect(Unit) { room.updateMembers() }
        LaunchedEffect(Unit) {
            editor.ownRolesFlow(room.roomId).collect { result ->
                val roles = result.getOrNull() ?: return@collect
                server = roles
                val id = roleId ?: return@collect
                val role = roles.roles.firstOrNull { it.id == id }
                if (role != null) {
                    seenOnServer = true
                    if (!draftLoaded) {
                        name = role.name
                        color = role.color
                        customHex = role.color?.let(LatticeRolesWriter::formatColor).orEmpty()
                        hoist = role.hoist
                        draftLoaded = true
                    }
                } else if (seenOnServer && !saveAction.isLoading()) {
                    // Deleted elsewhere: there is nothing left to edit
                    isDone = true
                }
                // What the homeserver now says is what was asked for: the change is done
                pendingRemovals.keys.filter { userId -> roles.rolesOf(userId).none { it.id == id } }.forEach(pendingRemovals::remove)
            }
        }

        val nameProblem = remember(name) { nameError(name) }
        val customHexInvalid = customHex.isNotBlank() && RolePalette.readHex(customHex) == null
        val canSave = nameProblem == null && !customHexInvalid && permissions.canEditRoles && draftLoaded && !saveAction.isLoading()

        val removing = pendingRemovals.keys.toSet()
        val members = remember(server, roleId, membersState, removing) {
            val id = roleId
            val roles = server
            if (id == null || roles == null) return@remember emptyList<RoleMemberItem>().toImmutableList()
            val roomMembers = membersState.roomMembers().orEmpty().associateBy { it.userId }
            roles.holdersOf(id, roomMembers)
                .map { userId ->
                    RoleMemberItem(
                        user = roomMembers[userId]?.toMatrixUser() ?: MatrixUser(userId),
                        isPending = userId in removing,
                    )
                }
                .sortedWith(compareBy({ it.user.bestName().lowercase() }, { it.user.userId.value }))
                .toImmutableList()
        }

        fun fields() = LatticeRolesWriter.RoleFields(name = name.trim(), color = color, hoist = hoist)

        fun save() {
            if (!canSave) {
                nameTouched = true
                return
            }
            val fields = fields()
            saveAction = AsyncAction.Loading
            coroutineScope.launch {
                val id = roleId
                if (id != null) {
                    editor.changeRoles(room.roomId) { roles -> LatticeRolesWriter.withEditedRole(roles, id, fields) }
                        .onSuccess {
                            saveAction = AsyncAction.Uninitialized
                            isDone = true
                        }
                        .onFailure { saveAction = AsyncAction.Failure(it) }
                } else {
                    var createdId: String? = null
                    editor.changeRoles(room.roomId) { roles ->
                        val newId = LatticeRolesWriter.newRoleId(roles.map { it.id } + server?.roles.orEmpty().map { it.id })
                        createdId = newId
                        LatticeRolesWriter.withNewRole(roles, newId, fields)
                    }
                        .onSuccess {
                            // The new role stays open as itself, so that members can be given it at once
                            roleId = createdId
                            nameTouched = false
                            saveAction = AsyncAction.Uninitialized
                        }
                        .onFailure { saveAction = AsyncAction.Failure(it) }
                }
            }
        }

        fun delete() {
            val id = roleId ?: return
            askingDelete = false
            saveAction = AsyncAction.Loading
            coroutineScope.launch {
                editor.changeRoles(room.roomId) { roles -> LatticeRolesWriter.withoutRole(roles, id) }
                    .onSuccess {
                        saveAction = AsyncAction.Uninitialized
                        isDone = true
                    }
                    .onFailure { saveAction = AsyncAction.Failure(it) }
            }
        }

        fun removeMember(userId: UserId) {
            val id = roleId ?: return
            if (pendingRemovals.containsKey(userId)) return
            pendingRemovals[userId] = Unit
            memberChangeFailed = false
            coroutineScope.launch {
                editor.setMemberRole(room.roomId, userId, id, assigned = false)
                    .onFailure {
                        pendingRemovals.remove(userId)
                        memberChangeFailed = true
                    }
            }
        }

        fun handleEvent(event: RoleEditorEvent) {
            when (event) {
                is RoleEditorEvent.SetName -> {
                    name = event.name
                    nameTouched = true
                }
                is RoleEditorEvent.SetColor -> {
                    color = event.color
                    customHex = event.color?.let(LatticeRolesWriter::formatColor).orEmpty()
                }
                is RoleEditorEvent.SetCustomHex -> {
                    customHex = event.text
                    // A colour of one's own is taken as soon as it is a whole colour; clearing the field is no colour
                    color = RolePalette.readHex(event.text) ?: if (event.text.isBlank()) null else color
                }
                is RoleEditorEvent.SetHoist -> hoist = event.hoist
                RoleEditorEvent.Save -> save()
                is RoleEditorEvent.RemoveMember -> removeMember(event.userId)
                RoleEditorEvent.AskDelete -> askingDelete = roleId != null
                RoleEditorEvent.CancelDelete -> askingDelete = false
                RoleEditorEvent.ConfirmDelete -> delete()
                RoleEditorEvent.DismissError -> {
                    saveAction = AsyncAction.Uninitialized
                    memberChangeFailed = false
                }
            }
        }

        return RoleEditorState(
            roleId = roleId,
            isLoading = !draftLoaded,
            name = name,
            nameError = nameProblem?.takeIf { nameTouched },
            color = color,
            customHex = customHex,
            customHexInvalid = customHexInvalid,
            hoist = hoist,
            palette = RolePalette.colors,
            canSave = canSave,
            canEdit = permissions.canEditRoles,
            canAssign = permissions.canAssignRoles,
            members = members,
            saveAction = saveAction,
            deleteConfirmation = if (askingDelete) {
                DeleteConfirmation(name = server?.roles?.firstOrNull { it.id == roleId }?.name ?: name.trim(), memberCount = members.size)
            } else {
                null
            },
            memberChangeFailed = memberChangeFailed,
            isDone = isDone,
            eventSink = ::handleEvent,
        )
    }
}

/** What is wrong with a role's name as typed, or null where it is fine. */
internal fun nameError(name: String): RoleNameError? {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> RoleNameError.Empty
        trimmed.length > LatticeRolesParser.MAX_NAME_LENGTH -> RoleNameError.TooLong
        else -> null
    }
}

private fun MatrixUser.bestName(): String = displayName?.takeIf { it.isNotBlank() } ?: userId.value
