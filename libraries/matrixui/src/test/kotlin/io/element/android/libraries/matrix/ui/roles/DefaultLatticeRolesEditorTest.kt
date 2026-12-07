/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRole
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution.SPACE_CHILD_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution.SPACE_PARENT_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesWriter
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.powerlevels.FakeRoomPermissions
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.previewutils.room.aSpaceRoom
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultLatticeRolesEditorTest {
    private val room = RoomId("!general:example.org")
    private val space = RoomId("!space:example.org")
    private val ada = UserId("@ada:example.org")
    private val ben = UserId("@ben:example.org")

    // The roles of the desktop's fixture, with fields no app knows
    private val rolesJson = """
        {"org.example.top": "kept", "roles": [
          {"id": "admin", "name": "Admin", "color": "#E5484D", "hoist": true, "org.example.icon": "crown"},
          {"id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true}
        ]}
    """.trimIndent()

    private val rolesEvent = RawStateEvent(ROLES_EVENT_TYPE, "", rolesJson)

    private fun memberRoles(userId: UserId, json: String) = RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_${userId.value}", json)

    private fun TestScope.createEditor(
        reader: FakeRoomStateReader,
        joinedParents: List<RoomId> = emptyList(),
        spaces: Set<RoomId> = emptySet(),
        source: LatticeRolesSource = LatticeRolesSource { throw AssertionError("Not read") },
        client: FakeMatrixClient = FakeMatrixClient(
            roomStateReader = reader,
            spaceService = FakeSpaceService(joinedParentsResult = { Result.success(joinedParents.map { aSpaceRoom(roomId = it) }) }),
        ).apply {
            getRoomInfoLambda = { roomId -> Result.success(if (roomId in spaces) aRoomInfo(id = roomId, isSpace = true) else null) }
        },
    ) = DefaultLatticeRolesEditor(client = client, rolesSource = source, timeSource = testScheduler.timeSource)

    private fun json(text: String?) = text?.let(Json::parseToJsonElement)

    @Test
    fun `a change reads the roles the homeserver has and sends them changed, keeping what it does not know`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent)))
        val invalidated = mutableListOf<RoomId>()
        val source = object : LatticeRolesSource {
            override fun rolesFlow(roomId: RoomId) = throw AssertionError("Not read")
            override fun invalidate(roomId: RoomId) {
                invalidated += roomId
            }
        }
        val editor = createEditor(reader, source = source)

        val result = editor.changeRoles(space) { roles ->
            LatticeRolesWriter.withNewRole(roles, "bots", LatticeRolesWriter.RoleFields(name = "Bots", color = null, hoist = false))
        }

        assertThat(result.isSuccess).isTrue()
        val (roomId, sent) = reader.sentEvents.single()
        assertThat(roomId).isEqualTo(space)
        assertThat(sent.type).isEqualTo(ROLES_EVENT_TYPE)
        assertThat(sent.stateKey).isEmpty()
        assertThat(json(sent.contentJson)).isEqualTo(
            json(
                """
                {"org.example.top": "kept", "roles": [
                  {"id": "admin", "name": "Admin", "color": "#e5484d", "hoist": true, "org.example.icon": "crown"},
                  {"id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true},
                  {"id": "bots", "name": "Bots", "hoist": false}
                ]}
                """.trimIndent()
            )
        )
        assertThat(reader.requests).containsExactly("$space $ROLES_EVENT_TYPE/")
        // The timeline, the member list and the profiles read them again at once
        assertThat(invalidated).containsExactly(space)
    }

    @Test
    fun `the first roles of a room are made from nothing`() = runTest {
        val reader = FakeRoomStateReader()
        val editor = createEditor(reader)
        editor.changeRoles(space) { roles ->
            LatticeRolesWriter.withNewRole(roles, "k3n9x0aa", LatticeRolesWriter.RoleFields(name = "Regulars", color = 0x6875f5, hoist = true))
        }
        assertThat(json(reader.sentEvents.single().second.contentJson))
            .isEqualTo(json("""{"roles": [{"id": "k3n9x0aa", "name": "Regulars", "color": "#6875f5", "hoist": true}]}"""))
    }

    @Test
    fun `a member's roles are sent with the user id after an underscore as the state key`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent, memberRoles(ada, """{"roles": ["mod", "gone"], "org.example": 1}"""))))
        val editor = createEditor(reader)

        assertThat(editor.setMemberRole(space, ada, "mod", assigned = false).isSuccess).isTrue()
        assertThat(editor.setMemberRole(space, ben, "admin", assigned = true).isSuccess).isTrue()

        val (first, second) = reader.sentEvents
        assertThat(first.second.type).isEqualTo(MEMBER_ROLES_EVENT_TYPE)
        assertThat(first.second.stateKey).isEqualTo("_@ada:example.org")
        assertThat(json(first.second.contentJson)).isEqualTo(json("""{"roles": ["gone"], "org.example": 1}"""))
        assertThat(second.second.stateKey).isEqualTo("_@ben:example.org")
        assertThat(json(second.second.contentJson)).isEqualTo(json("""{"roles": ["admin"]}"""))
    }

    @Test
    fun `a change that cannot be read or sent fails, and nothing is read again`() = runTest {
        val invalidated = mutableListOf<RoomId>()
        val source = object : LatticeRolesSource {
            override fun rolesFlow(roomId: RoomId) = throw AssertionError("Not read")
            override fun invalidate(roomId: RoomId) {
                invalidated += roomId
            }
        }
        val refused = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent)), sendFailure = { _, _ -> IOException("M_FORBIDDEN") })
        assertThat(createEditor(refused, source = source).changeRoles(space) { it }.isFailure).isTrue()
        assertThat(createEditor(refused, source = source).setMemberRole(space, ada, "mod", assigned = true).isFailure).isTrue()
        val unreachable = FakeRoomStateReader(fetchFailure = { IOException("offline") })
        assertThat(createEditor(unreachable, source = source).changeRoles(space) { it }.isFailure).isTrue()
        assertThat(unreachable.sentEvents).isEmpty()
        assertThat(invalidated).isEmpty()
    }

    @Test
    fun `a change that breaks the format fails and sends nothing`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent)))
        val result = createEditor(reader).changeRoles(space) { roles ->
            LatticeRolesWriter.withNewRole(roles, "mod", LatticeRolesWriter.RoleFields(name = "Taken", color = null, hoist = false))
        }
        assertThat(result.isFailure).isTrue()
        assertThat(reader.sentEvents).isEmpty()
    }

    @Test
    fun `the room's own roles are read, and read again after a change sent from here`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent, memberRoles(ada, """{"roles": ["admin"]}"""))))
        val editor = createEditor(reader)
        editor.ownRolesFlow(space).test {
            val first = awaitItem().getOrThrow()
            assertThat(first.roles.map { it.id }).containsExactly("admin", "mod").inOrder()
            assertThat(first.rolesOf(ada).map { it.id }).containsExactly("admin")

            editor.setMemberRole(space, ben, "mod", assigned = true)
            val second = awaitItem().getOrThrow()
            assertThat(second.rolesOf(ben)).containsExactly(LatticeRole(id = "mod", name = "Moderator", color = 0x30a46c, hoist = true))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the own roles are read again when the sync brings a change, and a failure is tried again`() = runTest {
        var failing = true
        val reader = FakeRoomStateReader(
            remoteState = mapOf(space to listOf(rolesEvent)),
            fetchFailure = { if (failing) IOException("offline") else null },
        )
        val editor = createEditor(reader)
        editor.ownRolesFlow(space).test {
            assertThat(awaitItem().isFailure).isTrue()
            failing = false
            testScheduler.advanceTimeBy(DefaultLatticeRolesEditor.RETRY_INTERVAL.inWholeMilliseconds + 1)
            assertThat(awaitItem().getOrThrow().roles).hasSize(2)

            reader.setRemoteState(space, emptyList())
            reader.addLocalState(space, listOf(RawStateEvent(ROLES_EVENT_TYPE, "", """{"roles": []}""")))
            runCurrent()
            assertThat(awaitItem().getOrThrow()).isEqualTo(LatticeRoles.NONE)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a screen that opens soon after uses what was read`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent)))
        val editor = createEditor(reader)
        editor.ownRolesFlow(space).test {
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
        editor.ownRolesFlow(space).test {
            assertThat(awaitItem().getOrThrow().roles).hasSize(2)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reader.requests).containsExactly("$space state")
    }

    @Test
    fun `who may edit and give roles comes from the power levels of the room that holds them`() = runTest {
        val client = FakeMatrixClient(roomStateReader = FakeRoomStateReader())
        client.givenGetRoomResult(
            space,
            FakeBaseRoom(
                roomId = space,
                roomPermissions = FakeRoomPermissions(canSendState = { it == StateEventType.Custom(MEMBER_ROLES_EVENT_TYPE) }),
            ),
        )
        val editor = createEditor(FakeRoomStateReader(), client = client)
        editor.permissionsFlow(space).test {
            assertThat(awaitItem()).isEqualTo(LatticeRolesPermissions(canEditRoles = false, canAssignRoles = true))
            cancelAndIgnoreRemainingEvents()
        }
        editor.permissionsFlow(room).test {
            assertThat(awaitItem()).isEqualTo(LatticeRolesPermissions.NONE)
            awaitComplete()
        }
    }

    @Test
    fun `Roles are offered in a space and a room in no space, as on the desktop, not in a room in a space`() = runTest {
        val noSpace = FakeRoomStateReader()
        assertThat(createEditor(noSpace).offersRolesSettings(room)).isTrue()
        assertThat(createEditor(noSpace, spaces = setOf(space)).offersRolesSettings(space)).isTrue()

        // A room that names its space in an m.space.parent
        val named = FakeRoomStateReader(localState = mapOf(room to listOf(RawStateEvent(SPACE_PARENT_EVENT_TYPE, space.value, """{"via": ["example.org"]}"""))))
        assertThat(createEditor(named).offersRolesSettings(room)).isFalse()

        // A room a joined space lists in an m.space.child
        val listed = FakeRoomStateReader(localState = mapOf(space to listOf(RawStateEvent(SPACE_CHILD_EVENT_TYPE, room.value, """{"via": ["example.org"]}"""))))
        assertThat(createEditor(listed, joinedParents = listOf(space)).offersRolesSettings(room)).isFalse()

        // Not even a room in a space that has roles of its own: the desktop has no Roles tab there
        listed.setRemoteState(room, listOf(rolesEvent))
        assertThat(createEditor(listed, joinedParents = listOf(space)).offersRolesSettings(room)).isFalse()
    }

    @Test
    fun `a change made here reaches the roles shown in the room at once`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(room to listOf(rolesEvent)))
        // A room in no space, which has roles of its own
        val client = FakeMatrixClient(
            roomStateReader = reader,
            spaceService = FakeSpaceService(joinedParentsResult = { Result.success(emptyList()) }),
        ).apply {
            getRoomInfoLambda = { Result.success(null) }
        }
        val source = DefaultLatticeRolesSource(client = client, timeSource = testScheduler.timeSource)
        val editor = createEditor(reader, source = source, client = client)
        source.rolesFlow(room).test {
            assertThat(awaitItem().colorOf(ada)).isNull()
            editor.setMemberRole(room, ada, "admin", assigned = true)
            assertThat(awaitItem().colorOf(ada)).isEqualTo(0xe5484d)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
