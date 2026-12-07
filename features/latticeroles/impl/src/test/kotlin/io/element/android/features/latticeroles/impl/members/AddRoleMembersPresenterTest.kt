/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.members

import com.google.common.truth.Truth.assertThat
import io.element.android.features.latticeroles.impl.ADA
import io.element.android.features.latticeroles.impl.A_SPACE_ID
import io.element.android.features.latticeroles.impl.BEN
import io.element.android.features.latticeroles.impl.CHIARA
import io.element.android.features.latticeroles.impl.DMITRI
import io.element.android.features.latticeroles.impl.aRolesEditor
import io.element.android.features.latticeroles.impl.aSpaceRoom
import io.element.android.features.latticeroles.impl.aSpaceState
import io.element.android.features.latticeroles.impl.json
import io.element.android.features.latticeroles.impl.memberRolesEvent
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

class AddRoleMembersPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private fun TestScope.createAddRoleMembersPresenter(
        roleId: String = "mod",
        reader: FakeRoomStateReader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState())),
        room: FakeJoinedRoom = aSpaceRoom(),
    ) = AddRoleMembersPresenter(roleId = roleId, room = room, editor = aRolesEditor(reader))

    private fun AddRoleMembersState.candidateIds() = candidates.dataOrNull()?.map { it.userId }

    @Test
    fun `present - the joined members who do not have the role, by name, and a search among them`() = runTest {
        createAddRoleMembersPresenter().test {
            val loaded = consumeItemsUntilPredicate { it.candidates.isSuccess() }.last()
            // Ben and Chiara are Moderators already, Elif left
            assertThat(loaded.candidateIds()).containsExactly(ADA, DMITRI).inOrder()
            assertThat(loaded.hasCandidates).isTrue()
            assertThat(loaded.canAdd).isFalse()

            loaded.searchQuery.edit { replace(0, length, " dMi ") }
            assertThat(consumeItemsUntilPredicate { it.candidateIds()?.size == 1 }.last().candidateIds()).containsExactly(DMITRI)
            loaded.searchQuery.edit { replace(0, length, "@ada:") }
            assertThat(consumeItemsUntilPredicate { it.candidateIds() == listOf(ADA) }.last().hasCandidates).isTrue()
            loaded.searchQuery.edit { replace(0, length, "nobody") }
            val none = consumeItemsUntilPredicate { it.candidateIds()?.isEmpty() == true }.last()
            // There are members to give the role, just none that match
            assertThat(none.hasCandidates).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the chosen members are given the role, each keeping the roles they have`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createAddRoleMembersPresenter(reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.candidates.isSuccess() }.last()
            loaded.eventSink(AddRoleMembersEvent.ToggleMember(ADA))
            loaded.eventSink(AddRoleMembersEvent.ToggleMember(DMITRI))
            loaded.eventSink(AddRoleMembersEvent.ToggleMember(DMITRI))
            loaded.eventSink(AddRoleMembersEvent.ToggleMember(DMITRI))
            val chosen = consumeItemsUntilPredicate { it.selected.size == 2 }.last()
            assertThat(chosen.canAdd).isTrue()
            chosen.eventSink(AddRoleMembersEvent.Add)
            consumeItemsUntilPredicate { it.isDone }

            val sent = reader.sentEvents.map { it.second }
            assertThat(sent.map { it.type }).containsExactly(MEMBER_ROLES_EVENT_TYPE, MEMBER_ROLES_EVENT_TYPE)
            assertThat(sent.associate { it.stateKey to json(it.contentJson) }).containsExactly(
                "_@ada:example.org",
                json("""{"roles": ["admin", "mod"]}"""),
                "_@dmitri:example.org",
                json("""{"roles": ["mod"]}"""),
            )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - members who could not be given the role stay chosen, and it says so`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(A_SPACE_ID to aSpaceState()),
            sendFailure = { _, event -> if (event.stateKey == "_${DMITRI.value}") IOException("M_LIMIT_EXCEEDED") else null },
        )
        createAddRoleMembersPresenter(reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.candidates.isSuccess() }.last()
            loaded.eventSink(AddRoleMembersEvent.ToggleMember(ADA))
            loaded.eventSink(AddRoleMembersEvent.ToggleMember(DMITRI))
            consumeItemsUntilPredicate { it.selected.size == 2 }.last().eventSink(AddRoleMembersEvent.Add)
            val failed = consumeItemsUntilPredicate { it.addAction.isFailure() }.last()
            assertThat(failed.isDone).isFalse()
            assertThat(failed.selected).containsExactly(DMITRI)
            failed.eventSink(AddRoleMembersEvent.DismissError)
            assertThat(consumeItemsUntilPredicate { !it.addAction.isFailure() }.last().canAdd).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a role everyone has has no one to add`() = runTest {
        val everyoneMod = aSpaceState() + listOf(
            memberRolesEvent(ADA, "admin", "mod"),
            memberRolesEvent(DMITRI, "mod"),
        )
        // The later events are the ones the room has
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to everyoneMod.reversed().distinctBy { it.type to it.stateKey }))
        createAddRoleMembersPresenter(reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.candidates.isSuccess() }.last()
            assertThat(loaded.candidateIds()).isEmpty()
            assertThat(loaded.hasCandidates).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a user who may not give roles cannot add`() = runTest {
        createAddRoleMembersPresenter(room = aSpaceRoom(canAssign = false)).test {
            val loaded = consumeItemsUntilPredicate { it.candidates.isSuccess() }.last()
            loaded.eventSink(AddRoleMembersEvent.ToggleMember(ADA))
            val chosen = consumeItemsUntilPredicate { it.selected.isNotEmpty() }.last()
            assertThat(chosen.canAdd).isFalse()
            assertThat(listOf(BEN, CHIARA)).containsNoneIn(chosen.candidateIds()!!)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
