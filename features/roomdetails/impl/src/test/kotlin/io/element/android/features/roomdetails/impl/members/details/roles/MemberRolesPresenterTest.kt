/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.members.details.roles

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.powerlevels.FakeRoomPermissions
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import io.element.android.libraries.matrix.ui.roles.DefaultLatticeRolesEditor
import io.element.android.libraries.matrix.ui.roles.LatticeRolesSource
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds

class MemberRolesPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val room = RoomId("!general:example.org")
    private val space = RoomId("!space:example.org")
    private val ben = UserId("@ben:example.org")

    private val rolesEvent = RawStateEvent(
        ROLES_EVENT_TYPE,
        "",
        """{"roles": [{"id": "admin", "name": "Admin", "color": "#e5484d", "hoist": true}, {"id": "mod", "name": "Moderator", "hoist": true}]}""",
    )

    private fun bensRoles(vararg ids: String) =
        RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_${ben.value}", """{"roles": [${ids.joinToString(",") { "\"$it\"" }}]}""")

    /** The roles of the space, as the room in it shows them. */
    private fun spaceRoles(vararg bens: String) = LatticeRolesParser.parseRoomState(space, listOf(rolesEvent, bensRoles(*bens)))

    private fun TestScope.createMemberRolesPresenter(
        roles: MutableStateFlow<LatticeRoles>,
        reader: FakeRoomStateReader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent, bensRoles("mod")))),
        canAssign: Boolean = true,
    ): MemberRolesPresenter {
        val client = FakeMatrixClient(roomStateReader = reader)
        client.givenGetRoomResult(
            space,
            FakeBaseRoom(
                roomId = space,
                roomPermissions = FakeRoomPermissions(canSendState = { it == StateEventType.Custom(MEMBER_ROLES_EVENT_TYPE) && canAssign }),
            ),
        )
        val source = LatticeRolesSource { roles }
        return MemberRolesPresenter(
            userId = ben,
            room = FakeJoinedRoom(baseRoom = FakeBaseRoom(roomId = room)),
            rolesSource = source,
            editor = DefaultLatticeRolesEditor(client = client, rolesSource = source, timeSource = testScheduler.timeSource),
        )
    }

    private fun MemberRolesState.ticks() = options.map { Triple(it.role.id, it.isAssigned, it.isPending) }

    @Test
    fun `present - a user who may give roles sees every role of the space, ticked where the member has it`() = runTest {
        createMemberRolesPresenter(MutableStateFlow(spaceRoles("mod"))).test {
            val state = consumeItemsUntilPredicate { it.canAssign }.last()
            assertThat(state.ticks()).containsExactly(Triple("admin", false, false), Triple("mod", true, false)).inOrder()
            assertThat(state.failed).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a user who may not give roles sees no section`() = runTest {
        createMemberRolesPresenter(MutableStateFlow(spaceRoles("mod")), canAssign = false).test {
            val states = consumeItemsUntilPredicate(ignoreTimeoutError = true, timeout = 200.milliseconds) { false }
            assertThat(states.none { it.canAssign || it.options.isNotEmpty() }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - where no roles apply there is no section`() = runTest {
        createMemberRolesPresenter(MutableStateFlow(LatticeRoles.NONE)).test {
            val states = consumeItemsUntilPredicate(ignoreTimeoutError = true, timeout = 200.milliseconds) { false }
            assertThat(states.none { it.canAssign }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a role given is ticked at once and sent to the space, keeping the member's other roles`() = runTest {
        val roles = MutableStateFlow(spaceRoles("mod"))
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent, bensRoles("mod"))))
        createMemberRolesPresenter(roles, reader = reader).test {
            consumeItemsUntilPredicate { it.canAssign }.last().eventSink(MemberRolesEvent.SetRole("admin", assigned = true))
            assertThat(consumeItemsUntilPredicate { it.options.first().isAssigned }.last().ticks().first()).isEqualTo(Triple("admin", true, true))

            val (roomId, sent) = reader.sentEvents.single()
            assertThat(roomId).isEqualTo(space)
            assertThat(sent.type).isEqualTo(MEMBER_ROLES_EVENT_TYPE)
            assertThat(sent.stateKey).isEqualTo("_@ben:example.org")
            assertThat(sent.contentJson).isEqualTo("""{"roles":["mod","admin"]}""")

            // The room hears of it
            roles.value = spaceRoles("mod", "admin")
            val echoed = consumeItemsUntilPredicate { state -> state.options.none { it.isPending } }.last()
            assertThat(echoed.ticks()).containsExactly(Triple("admin", true, false), Triple("mod", true, false)).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a role taken away is sent as the member's roles without it`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(space to listOf(rolesEvent, bensRoles("mod"))))
        createMemberRolesPresenter(MutableStateFlow(spaceRoles("mod")), reader = reader).test {
            consumeItemsUntilPredicate { it.canAssign }.last().eventSink(MemberRolesEvent.SetRole("mod", assigned = false))
            consumeItemsUntilPredicate { state -> state.options.none { it.isAssigned } }
            assertThat(reader.sentEvents.single().second.contentJson).isEqualTo("""{"roles":[]}""")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a change that fails is taken back, and it says so`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(space to listOf(rolesEvent, bensRoles("mod"))),
            sendFailure = { _, _ -> IOException("M_FORBIDDEN") },
        )
        createMemberRolesPresenter(MutableStateFlow(spaceRoles("mod")), reader = reader).test {
            consumeItemsUntilPredicate { it.canAssign }.last().eventSink(MemberRolesEvent.SetRole("admin", assigned = true))
            val failed = consumeItemsUntilPredicate { it.failed }.last()
            assertThat(failed.ticks()).containsExactly(Triple("admin", false, false), Triple("mod", true, false)).inOrder()
            failed.eventSink(MemberRolesEvent.DismissError)
            consumeItemsUntilPredicate { !it.failed }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
