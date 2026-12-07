/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.list

import com.google.common.truth.Truth.assertThat
import io.element.android.features.latticeroles.impl.A_SPACE_ID
import io.element.android.features.latticeroles.impl.aRolesEditor
import io.element.android.features.latticeroles.impl.aSpaceRoom
import io.element.android.features.latticeroles.impl.aSpaceState
import io.element.android.features.latticeroles.impl.json
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.consumeItemsUntilTimeout
import io.element.android.tests.testutils.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RolesListPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private fun TestScope.createRolesListPresenter(
        reader: FakeRoomStateReader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState())),
        room: FakeJoinedRoom = aSpaceRoom(),
    ) = RolesListPresenter(room = room, editor = aRolesEditor(reader))

    private fun RolesListState.ids() = roles.dataOrNull()?.map { it.role.id }

    @Test
    fun `present - the roles in rank order, with the members who have them`() = runTest {
        createRolesListPresenter().test {
            assertThat(awaitItem().roles.isLoading()).isTrue()
            val state = consumeItemsUntilPredicate { it.roles.isSuccess() && it.canEdit }.last()
            assertThat(state.ids()).containsExactly("admin", "mod", "bots").inOrder()
            // Elif left, so she is not counted
            assertThat(state.roles.dataOrNull()!!.map { it.memberCount }).containsExactly(1, 2, 0).inOrder()
            assertThat(state.saveFailed).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a user who may not edit the roles sees them and cannot edit them`() = runTest {
        createRolesListPresenter(room = aSpaceRoom(canEdit = false)).test {
            val state = consumeItemsUntilPredicate { it.roles.isSuccess() }.last()
            assertThat(state.canEdit).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - roles that cannot be read are a failure`() = runTest {
        createRolesListPresenter(reader = FakeRoomStateReader(fetchFailure = { IOException("offline") })).test {
            assertThat(consumeItemsUntilPredicate { it.roles.isFailure() }.last().roles.isFailure()).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - moves are shown at once and sent as one change after a pause, keeping the fields of the roles`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(A_SPACE_ID to aSpaceState()))
        createRolesListPresenter(reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.roles.isSuccess() && it.canEdit }.last()
            loaded.eventSink(RolesListEvent.Move("bots", up = true))
            consumeItemsUntilPredicate { it.ids() == listOf("admin", "bots", "mod") }
            loaded.eventSink(RolesListEvent.Move("bots", up = true))
            consumeItemsUntilPredicate { it.ids() == listOf("bots", "admin", "mod") }
            // The top role cannot go higher
            loaded.eventSink(RolesListEvent.Move("bots", up = true))
            advanceTimeBy(RolesListPresenter.REORDER_DELAY.inWholeMilliseconds - 1)
            assertThat(reader.sentEvents).isEmpty()

            advanceTimeBy(2)
            runCurrent()
            val sent = reader.sentEvents.single().second
            assertThat(sent.type).isEqualTo(ROLES_EVENT_TYPE)
            assertThat(json(sent.contentJson)).isEqualTo(
                json(
                    """
                    {"org.example.top": "kept", "roles": [
                      {"id": "bots", "name": "Bots", "hoist": false},
                      {"id": "admin", "name": "Admin", "color": "#e5484d", "hoist": true, "org.example.icon": "crown"},
                      {"id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true}
                    ]}
                    """.trimIndent()
                )
            )
            // The order the homeserver now has stays
            val after = consumeItemsUntilTimeout().lastOrNull()
            assertThat(after?.ids() ?: listOf("bots", "admin", "mod")).containsExactly("bots", "admin", "mod").inOrder()
            assertThat(after?.saveFailed ?: false).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - an order that cannot be sent goes back and says so`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(A_SPACE_ID to aSpaceState()),
            sendFailure = { _, _ -> IOException("M_FORBIDDEN") },
        )
        createRolesListPresenter(reader = reader).test {
            val loaded = consumeItemsUntilPredicate { it.roles.isSuccess() && it.canEdit }.last()
            loaded.eventSink(RolesListEvent.Move("mod", up = false))
            consumeItemsUntilPredicate { it.ids() == listOf("admin", "bots", "mod") }
            advanceTimeBy(RolesListPresenter.REORDER_DELAY.inWholeMilliseconds + 1)
            val failed = consumeItemsUntilPredicate { it.saveFailed && it.ids() == listOf("admin", "mod", "bots") }.last()
            assertThat(failed.ids()).containsExactly("admin", "mod", "bots").inOrder()
            failed.eventSink(RolesListEvent.DismissError)
            consumeItemsUntilPredicate { !it.saveFailed }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
