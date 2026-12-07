/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.room.RoomMember
import io.element.android.libraries.matrix.api.room.RoomMembersState
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.powerlevels.FakeRoomPermissions
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import io.element.android.libraries.matrix.ui.roles.DefaultLatticeRolesEditor
import io.element.android.libraries.matrix.ui.roles.LatticeRolesSource
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.Json

/** The made-up space of the tests, with the desktop's fixture as its roles: fields no app knows, a colour in upper case. */
internal val A_SPACE_ID = RoomId("!space:example.org")
internal val ADA = UserId("@ada:example.org")
internal val BEN = UserId("@ben:example.org")
internal val CHIARA = UserId("@chiara:example.org")
internal val DMITRI = UserId("@dmitri:example.org")

internal val ROLES_JSON = """
    {"org.example.top": "kept", "roles": [
      {"id": "admin", "name": "Admin", "color": "#E5484D", "hoist": true, "org.example.icon": "crown"},
      {"id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true},
      {"id": "bots", "name": "Bots"}
    ]}
""".trimIndent()

internal fun rolesEvent(json: String = ROLES_JSON) = RawStateEvent(ROLES_EVENT_TYPE, "", json)

internal fun memberRolesEvent(userId: UserId, vararg ids: String) =
    RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_${userId.value}", """{"roles": [${ids.joinToString(",") { "\"$it\"" }}]}""")

/** Ada is an Admin, Ben and Chiara are Moderators, Dmitri has no role; Elif had Moderator and left. */
internal fun aSpaceState() = listOf(
    rolesEvent(),
    memberRolesEvent(ADA, "admin"),
    memberRolesEvent(BEN, "mod"),
    memberRolesEvent(CHIARA, "mod"),
    memberRolesEvent(UserId("@elif:example.org"), "mod"),
)

internal fun aSpaceMembers(): List<RoomMember> = listOf(
    aRoomMember(userId = ADA, displayName = "Ada"),
    aRoomMember(userId = BEN, displayName = "Ben"),
    aRoomMember(userId = CHIARA, displayName = "Chiara"),
    aRoomMember(userId = DMITRI, displayName = "Dmitri"),
    aRoomMember(userId = UserId("@elif:example.org"), displayName = "Elif", membership = RoomMembershipState.LEAVE),
)

/** A space where the user may edit the roles ([canEdit]) and give them ([canAssign]), with [members]. */
internal fun aSpaceRoom(
    canEdit: Boolean = true,
    canAssign: Boolean = true,
    members: List<RoomMember> = aSpaceMembers(),
) = FakeJoinedRoom(
    baseRoom = FakeBaseRoom(
        roomId = A_SPACE_ID,
        roomPermissions = FakeRoomPermissions(
            canSendState = { type ->
                when (type) {
                    StateEventType.Custom(ROLES_EVENT_TYPE) -> canEdit
                    StateEventType.Custom(MEMBER_ROLES_EVENT_TYPE) -> canAssign
                    else -> false
                }
            },
        ),
        updateMembersResult = {},
    ).apply {
        givenRoomMembersState(RoomMembersState.Ready(members.toImmutableList()))
    },
)

/** The editor that the app uses, on the homeserver of [reader], so that the tests see what is sent. */
internal fun TestScope.aRolesEditor(reader: FakeRoomStateReader) = DefaultLatticeRolesEditor(
    client = FakeMatrixClient(roomStateReader = reader),
    rolesSource = LatticeRolesSource { flowOf(LatticeRoles.NONE) },
    timeSource = testScheduler.timeSource,
)

internal fun json(text: String?) = text?.let(Json::parseToJsonElement)
