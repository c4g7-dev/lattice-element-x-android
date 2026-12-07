/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.editor

import com.google.common.truth.Truth.assertThat
import io.element.android.features.latticeroles.impl.ADA
import io.element.android.features.latticeroles.impl.A_SPACE_ID
import io.element.android.features.latticeroles.impl.BEN
import io.element.android.features.latticeroles.impl.CHIARA
import io.element.android.features.latticeroles.impl.aRolesEditor
import io.element.android.features.latticeroles.impl.aSpaceRoom
import io.element.android.features.latticeroles.impl.aSpaceState
import io.element.android.features.latticeroles.impl.json
import io.element.android.features.latticeroles.impl.memberRolesEvent
import io.element.android.features.latticeroles.impl.rolesEvent
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class RoleEditorPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private fun TestScope.createRoleEditorPresenter(
        roleId: String?,
        reader: FakeRoomStateReader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState())),
        room: FakeJoinedRoom = aSpaceRoom(),
    ) = RoleEditorPresenter(initialRoleId = roleId, room = room, editor = aRolesEditor(reader))

    private fun FakeRoomStateReader.sentRoles() = sentEvents.last().second.also { assertThat(it.type).isEqualTo(ROLES_EVENT_TYPE) }

    @Test
    fun `present - a new role starts empty, is added at the lowest rank and stays open as itself`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createRoleEditorPresenter(roleId = null, reader = reader).test {
            val initial = consumeItemsUntilPredicate { it.canEdit }.last()
            assertThat(initial.roleId).isNull()
            assertThat(initial.isLoading).isFalse()
            assertThat(initial.name).isEmpty()
            assertThat(initial.nameError).isNull()
            assertThat(initial.color).isNull()
            assertThat(initial.hoist).isFalse()
            assertThat(initial.canSave).isFalse()
            assertThat(initial.members).isEmpty()

            initial.eventSink(RoleEditorEvent.SetName("  Regulars "))
            initial.eventSink(RoleEditorEvent.SetColor(0x6875F5))
            consumeItemsUntilPredicate { it.canSave && it.color == 0x6875F5 }.last().eventSink(RoleEditorEvent.Save)

            val saved = consumeItemsUntilPredicate { it.roleId != null }.last()
            assertThat(saved.isDone).isFalse()
            assertThat(saved.roleId).matches("^[a-z0-9]{8}$")
            val roles = json(reader.sentRoles().contentJson)!!.jsonObject["roles"]!!.jsonArray
            assertThat(roles.map { it.jsonObject["id"].toString().trim('"') }).containsExactly("admin", "mod", "bots", saved.roleId).inOrder()
            assertThat(roles.last()).isEqualTo(json("""{"id": "${saved.roleId}", "name": "Regulars", "color": "#6875f5", "hoist": false}"""))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a role is loaded, edited and saved with what the apps do not know, which closes the editor`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createRoleEditorPresenter(roleId = "admin", reader = reader).test {
            val loaded = consumeItemsUntilPredicate { !it.isLoading && it.members.isNotEmpty() }.last()
            assertThat(loaded.name).isEqualTo("Admin")
            assertThat(loaded.color).isEqualTo(0xE5484D)
            assertThat(loaded.customHex).isEqualTo("#e5484d")
            assertThat(loaded.hoist).isTrue()
            assertThat(loaded.members.map { it.user.userId }).containsExactly(ADA)

            loaded.eventSink(RoleEditorEvent.SetName("Owners"))
            loaded.eventSink(RoleEditorEvent.SetColor(null))
            loaded.eventSink(RoleEditorEvent.SetHoist(false))
            consumeItemsUntilPredicate { it.name == "Owners" && it.color == null && !it.hoist }.last().eventSink(RoleEditorEvent.Save)

            assertThat(consumeItemsUntilPredicate { it.isDone }.last().saveAction).isEqualTo(AsyncAction.Uninitialized)
            assertThat(json(reader.sentRoles().contentJson)).isEqualTo(
                json(
                    """
                    {"org.example.top": "kept", "roles": [
                      {"id": "admin", "name": "Owners", "hoist": false, "org.example.icon": "crown"},
                      {"id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true},
                      {"id": "bots", "name": "Bots", "hoist": false}
                    ]}
                    """.trimIndent()
                )
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a name that is empty or too long cannot be saved`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createRoleEditorPresenter(roleId = null, reader = reader).test {
            val initial = consumeItemsUntilPredicate { it.canEdit }.last()
            initial.eventSink(RoleEditorEvent.SetName("   "))
            val empty = consumeItemsUntilPredicate { it.nameError != null }.last()
            assertThat(empty.nameError).isEqualTo(RoleNameError.Empty)
            assertThat(empty.canSave).isFalse()
            empty.eventSink(RoleEditorEvent.SetName("n".repeat(33)))
            val tooLong = consumeItemsUntilPredicate { it.nameError == RoleNameError.TooLong }.last()
            assertThat(tooLong.canSave).isFalse()
            tooLong.eventSink(RoleEditorEvent.Save)
            assertThat(reader.sentEvents).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a colour of one's own is taken once it is a whole colour`() = runTest {
        createRoleEditorPresenter(roleId = null).test {
            val initial = consumeItemsUntilPredicate { it.canEdit }.last()
            initial.eventSink(RoleEditorEvent.SetName("Regulars"))
            initial.eventSink(RoleEditorEvent.SetCustomHex("#12a"))
            val partial = consumeItemsUntilPredicate { it.customHex == "#12a" && it.name == "Regulars" }.last()
            assertThat(partial.customHexInvalid).isTrue()
            assertThat(partial.canSave).isFalse()
            assertThat(partial.color).isNull()
            partial.eventSink(RoleEditorEvent.SetCustomHex("12AB9f"))
            val whole = consumeItemsUntilPredicate { it.customHex == "12AB9f" && it.color != null }.last()
            assertThat(whole.customHexInvalid).isFalse()
            assertThat(whole.color).isEqualTo(0x12AB9F)
            assertThat(whole.canSave).isTrue()
            whole.eventSink(RoleEditorEvent.SetCustomHex(""))
            consumeItemsUntilPredicate { it.customHex.isEmpty() && it.color == null }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the members who have the role, and taking it from one`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createRoleEditorPresenter(roleId = "mod", reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.members.size == 2 }.last()
            // Elif left, so she is not listed
            assertThat(loaded.members.map { it.user.userId }).containsExactly(BEN, CHIARA).inOrder()
            assertThat(loaded.canAssign).isTrue()

            loaded.eventSink(RoleEditorEvent.RemoveMember(BEN))
            // Ben is shown as being changed, then, once the homeserver has it, is no longer listed
            val after = consumeItemsUntilPredicate { it.members.size == 1 }.last()
            val sent = reader.sentEvents.single().second
            assertThat(sent.type).isEqualTo(MEMBER_ROLES_EVENT_TYPE)
            assertThat(sent.stateKey).isEqualTo("_@ben:example.org")
            assertThat(json(sent.contentJson)).isEqualTo(json("""{"roles": []}"""))
            assertThat(after.members.single().user.userId).isEqualTo(CHIARA)
            assertThat(after.members.single().isPending).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a member the role cannot be taken from stays, and it says so`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()), sendFailure = { _, _ -> IOException("M_FORBIDDEN") })
        createRoleEditorPresenter(roleId = "mod", reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.members.size == 2 }.last()
            loaded.eventSink(RoleEditorEvent.RemoveMember(BEN))
            val failed = consumeItemsUntilPredicate { it.memberChangeFailed }.last()
            assertThat(failed.members.map { it.user.userId to it.isPending }).containsExactly(BEN to false, CHIARA to false).inOrder()
            failed.eventSink(RoleEditorEvent.DismissError)
            consumeItemsUntilPredicate { !it.memberChangeFailed }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - deleting a role asks first, then removes it and closes the editor`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createRoleEditorPresenter(roleId = "mod", reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.members.size == 2 }.last()
            loaded.eventSink(RoleEditorEvent.AskDelete)
            val asking = consumeItemsUntilPredicate { it.deleteConfirmation != null }.last()
            assertThat(asking.deleteConfirmation).isEqualTo(DeleteConfirmation(name = "Moderator", memberCount = 2))
            asking.eventSink(RoleEditorEvent.CancelDelete)
            consumeItemsUntilPredicate { it.deleteConfirmation == null }.last().eventSink(RoleEditorEvent.AskDelete)
            consumeItemsUntilPredicate { it.deleteConfirmation != null }.last().eventSink(RoleEditorEvent.ConfirmDelete)
            consumeItemsUntilPredicate { it.isDone }
            assertThat(json(reader.sentRoles().contentJson)).isEqualTo(
                json(
                    """
                    {"org.example.top": "kept", "roles": [
                      {"id": "admin", "name": "Admin", "color": "#e5484d", "hoist": true, "org.example.icon": "crown"},
                      {"id": "bots", "name": "Bots", "hoist": false}
                    ]}
                    """.trimIndent()
                )
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a save that fails says so and keeps the editor open`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()), sendFailure = { _, _ -> IOException("M_FORBIDDEN") })
        createRoleEditorPresenter(roleId = "admin", reader = reader).test {
            val loaded = consumeItemsUntilPredicate { !it.isLoading && it.canSave }.last()
            loaded.eventSink(RoleEditorEvent.Save)
            val failed = consumeItemsUntilPredicate { it.saveAction.isFailure() }.last()
            assertThat(failed.isDone).isFalse()
            assertThat(failed.name).isEqualTo("Admin")
            failed.eventSink(RoleEditorEvent.DismissError)
            assertThat(consumeItemsUntilPredicate { it.saveAction == AsyncAction.Uninitialized }.last().canSave).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a role deleted from another device closes the editor`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createRoleEditorPresenter(roleId = "bots", reader = reader).test {
            consumeItemsUntilPredicate { !it.isLoading }
            val withoutBots = rolesEvent("""{"roles": [{"id": "admin", "name": "Admin", "hoist": true}]}""")
            reader.setRemoteState(A_SPACE_ID, listOf(withoutBots, memberRolesEvent(ADA, "admin")))
            // The sync brings the change
            reader.addLocalState(A_SPACE_ID, listOf(withoutBots))
            consumeItemsUntilPredicate { it.isDone }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a user who may not edit the roles cannot save`() = runTest {
        createRoleEditorPresenter(roleId = "admin", room = aSpaceRoom(canEdit = false, canAssign = false)).test {
            val loaded = consumeItemsUntilPredicate { !it.isLoading && it.members.isNotEmpty() }.last()
            assertThat(loaded.canEdit).isFalse()
            assertThat(loaded.canAssign).isFalse()
            assertThat(loaded.canSave).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `nameError - names are trimmed and 1 to 32 characters long`() {
        assertThat(nameError("")).isEqualTo(RoleNameError.Empty)
        assertThat(nameError("  ")).isEqualTo(RoleNameError.Empty)
        assertThat(nameError("n".repeat(32))).isNull()
        assertThat(nameError("  " + "n".repeat(32) + "  ")).isNull()
        assertThat(nameError("n".repeat(33))).isEqualTo(RoleNameError.TooLong)
    }
}
