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
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution.SPACE_CHILD_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution.SPACE_PARENT_EVENT_TYPE
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.state.FakeRoomStateReader
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.previewutils.room.aSpaceRoom
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultLatticeRolesSourceTest {
    private val room = RoomId("!general:example.org")
    private val spaceA = RoomId("!aaa:example.org")
    private val spaceB = RoomId("!bbb:example.org")
    private val alice = UserId("@alice:example.org")
    private val bob = UserId("@bob:example.org")

    private fun rolesEvent(vararg roles: Pair<String, String>) = RawStateEvent(
        ROLES_EVENT_TYPE,
        "",
        """{"roles": [${roles.joinToString(",") { (id, color) -> """{"id": "$id", "name": "${id.uppercase()}", "color": "$color", "hoist": true}""" }}]}""",
    )

    private fun memberRoles(userId: UserId, vararg ids: String) =
        RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_${userId.value}", """{"roles": [${ids.joinToString(",") { "\"$it\"" }}]}""")

    private fun parentEvent(spaceId: RoomId, canonical: Boolean, via: String = """["example.org"]""") =
        RawStateEvent(SPACE_PARENT_EVENT_TYPE, spaceId.value, """{"via": $via, "canonical": $canonical}""")

    private fun childEvent(childId: RoomId, via: String = """["example.org"]""") =
        RawStateEvent(SPACE_CHILD_EVENT_TYPE, childId.value, """{"via": $via}""")

    /**
     * A source where the SDK's space graph gives [joinedParents] as the parents of any room, each linking to [children] with
     * its `m.space.child`, and where [joinedSpaces] are the spaces the user has joined.
     */
    private fun TestScope.createSource(
        reader: FakeRoomStateReader,
        joinedParents: List<RoomId> = emptyList(),
        joinedSpaces: Set<RoomId> = joinedParents.toSet(),
        children: List<RoomId> = listOf(room),
    ): DefaultLatticeRolesSource {
        joinedParents.forEach { parentId -> reader.addLocalState(parentId, children.map { childEvent(it) }) }
        val client = FakeMatrixClient(
            roomStateReader = reader,
            spaceService = FakeSpaceService(
                joinedParentsResult = { Result.success(joinedParents.map { aSpaceRoom(roomId = it) }) },
            ),
        ).apply {
            getRoomInfoLambda = { roomId ->
                Result.success(if (roomId in joinedSpaces) aRoomInfo(id = roomId, isSpace = true) else null)
            }
        }
        return DefaultLatticeRolesSource(client = client, timeSource = testScheduler.timeSource)
    }

    @Test
    fun `without roles events nothing applies, and only the room is asked`() = runTest {
        val reader = FakeRoomStateReader()
        createSource(reader).rolesFlow(room).test {
            assertThat(awaitItem()).isEqualTo(LatticeRoles.NONE)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reader.requests).containsExactly("$room $ROLES_EVENT_TYPE/")
    }

    @Test
    fun `the roles of a room's space apply, with the space's assignments`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(
                spaceA to listOf(
                    rolesEvent("admin" to "#e5484d", "mod" to "#30a46c"),
                    memberRoles(alice, "mod"),
                    memberRoles(bob, "admin", "mod"),
                ),
            ),
        )
        createSource(reader, joinedParents = listOf(spaceA)).rolesFlow(room).test {
            val roles = awaitItem()
            assertThat(roles.sourceRoomId).isEqualTo(spaceA)
            assertThat(roles.colorOf(alice)).isEqualTo(0x30a46c)
            assertThat(roles.colorOf(bob)).isEqualTo(0xe5484d)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reader.requests).containsExactly(
            "$room $ROLES_EVENT_TYPE/",
            "$spaceA $ROLES_EVENT_TYPE/",
            "$spaceA state",
        ).inOrder()
    }

    @Test
    fun `the room's own roles come before its space's`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(
                room to listOf(rolesEvent("own" to "#111111"), memberRoles(alice, "own")),
                spaceA to listOf(rolesEvent("space" to "#222222"), memberRoles(alice, "space")),
            ),
        )
        createSource(reader, joinedParents = listOf(spaceA)).rolesFlow(room).test {
            val roles = awaitItem()
            assertThat(roles.sourceRoomId).isEqualTo(room)
            assertThat(roles.rolesOf(alice).map { it.id }).containsExactly("own")
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reader.requests).doesNotContain("$spaceA $ROLES_EVENT_TYPE/")
    }

    @Test
    fun `the canonical parent comes before a parent earlier by room id`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(
                spaceA to listOf(rolesEvent("a" to "#111111")),
                spaceB to listOf(rolesEvent("b" to "#222222")),
            ),
            localState = mapOf(room to listOf(parentEvent(spaceB, canonical = true), parentEvent(spaceA, canonical = false))),
        )
        createSource(reader, joinedParents = listOf(spaceA), joinedSpaces = setOf(spaceA, spaceB)).rolesFlow(room).test {
            assertThat(awaitItem().sourceRoomId).isEqualTo(spaceB)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a canonical parent the user has not joined is skipped`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(
                spaceA to listOf(rolesEvent("a" to "#111111")),
                spaceB to listOf(rolesEvent("b" to "#222222")),
            ),
            localState = mapOf(room to listOf(parentEvent(spaceB, canonical = true))),
        )
        createSource(reader, joinedParents = listOf(spaceA), joinedSpaces = setOf(spaceA)).rolesFlow(room).test {
            assertThat(awaitItem().sourceRoomId).isEqualTo(spaceA)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reader.requests).doesNotContain("$spaceB $ROLES_EVENT_TYPE/")
    }

    @Test
    fun `a link to a parent without a via, on either side, is no link`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(
                spaceA to listOf(rolesEvent("a" to "#111111"), memberRoles(alice, "a")),
                spaceB to listOf(rolesEvent("b" to "#222222"), memberRoles(alice, "b")),
            ),
            localState = mapOf(
                // The SDK's graph gives space A, whose m.space.child names the room with an empty via.
                spaceA to listOf(childEvent(room, via = "[]")),
                // The room names space B, joined, as its canonical parent, with an empty via.
                room to listOf(parentEvent(spaceB, canonical = true, via = "[]")),
            ),
        )
        createSource(reader, joinedParents = listOf(spaceA), joinedSpaces = setOf(spaceA, spaceB), children = emptyList()).rolesFlow(room).test {
            assertThat(awaitItem()).isEqualTo(LatticeRoles.NONE)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reader.requests).containsExactly("$room $ROLES_EVENT_TYPE/")
    }

    @Test
    fun `a parent linked from the room's side only counts, with a via`() = runTest {
        val reader = FakeRoomStateReader(
            remoteState = mapOf(spaceB to listOf(rolesEvent("b" to "#222222"), memberRoles(alice, "b"))),
            localState = mapOf(room to listOf(parentEvent(spaceB, canonical = false))),
        )
        createSource(reader, joinedSpaces = setOf(spaceB)).rolesFlow(room).test {
            assertThat(awaitItem().colorOf(alice)).isEqualTo(0x222222)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `rooms of one space share one fetch of its state, and a room opened again shows what was known at once`() = runTest {
        val otherRoom = RoomId("!random:example.org")
        val reader = FakeRoomStateReader(remoteState = mapOf(spaceA to listOf(rolesEvent("admin" to "#e5484d"), memberRoles(alice, "admin"))))
        val source = createSource(reader, joinedParents = listOf(spaceA), children = listOf(room, otherRoom))
        source.rolesFlow(room).test {
            assertThat(awaitItem().sourceRoomId).isEqualTo(spaceA)
            cancelAndIgnoreRemainingEvents()
        }
        source.rolesFlow(otherRoom).test {
            assertThat(awaitItem().sourceRoomId).isEqualTo(spaceA)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(reader.requests.count { it == "$spaceA state" }).isEqualTo(1)
        // The space is changed on the server, but the answer is fresh: what was known shows at once.
        reader.setRemoteState(spaceA, listOf(rolesEvent("admin" to "#000001"), memberRoles(alice, "admin")))
        source.rolesFlow(room).test {
            assertThat(awaitItem().colorOf(alice)).isEqualTo(0xe5484d)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an open room is read again after the refresh interval`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(spaceA to listOf(rolesEvent("admin" to "#e5484d"), memberRoles(alice, "admin"))))
        createSource(reader, joinedParents = listOf(spaceA)).rolesFlow(room).test {
            assertThat(awaitItem().colorOf(alice)).isEqualTo(0xe5484d)
            reader.setRemoteState(spaceA, listOf(rolesEvent("admin" to "#e5484d", "mod" to "#30a46c"), memberRoles(alice, "mod")))
            advanceTimeBy(DefaultLatticeRolesSource.REFRESH_INTERVAL.inWholeMilliseconds - 1)
            expectNoEvents()
            advanceTimeBy(2)
            assertThat(awaitItem().colorOf(alice)).isEqualTo(0x30a46c)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a change the sync brings to the local store is read at once`() = runTest {
        val reader = FakeRoomStateReader(remoteState = mapOf(spaceA to listOf(rolesEvent("admin" to "#e5484d"), memberRoles(alice, "admin"))))
        createSource(reader, joinedParents = listOf(spaceA)).rolesFlow(room).test {
            assertThat(awaitItem().colorOf(alice)).isEqualTo(0xe5484d)
            runCurrent()
            val newState = listOf(rolesEvent("admin" to "#e5484d"), memberRoles(alice, "admin"), memberRoles(bob, "admin"))
            reader.setRemoteState(spaceA, newState)
            reader.addLocalState(spaceA, listOf(memberRoles(bob, "admin")))
            assertThat(awaitItem().colorOf(bob)).isEqualTo(0xe5484d)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a failed request keeps what was known`() = runTest {
        var failing = false
        val reader = FakeRoomStateReader(
            remoteState = mapOf(spaceA to listOf(rolesEvent("admin" to "#e5484d"), memberRoles(alice, "admin"))),
            fetchFailure = { if (failing) IOException("offline") else null },
        )
        createSource(reader, joinedParents = listOf(spaceA)).rolesFlow(room).test {
            assertThat(awaitItem().colorOf(alice)).isEqualTo(0xe5484d)
            failing = true
            advanceTimeBy(DefaultLatticeRolesSource.REFRESH_INTERVAL.inWholeMilliseconds + 1)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a failed first request is no roles`() = runTest {
        val reader = FakeRoomStateReader(fetchFailure = { IOException("offline") })
        createSource(reader, joinedParents = listOf(spaceA)).rolesFlow(room).test {
            assertThat(awaitItem()).isEqualTo(LatticeRoles.NONE)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
