/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution.SPACE_CHILD_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution.SPACE_PARENT_EVENT_TYPE
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LatticeRolesResolutionTest {
    private val room = RoomId("!room:example.org")
    private val spaceA = RoomId("!aaa:example.org")
    private val spaceB = RoomId("!bbb:example.org")
    private val spaceC = RoomId("!ccc:example.org")

    private suspend fun resolve(
        withRoles: Set<RoomId>,
        canonical: List<RoomId> = emptyList(),
        joined: List<RoomId> = emptyList(),
        asked: MutableList<RoomId> = mutableListOf(),
    ) = LatticeRolesResolution.resolveSource(room, canonical, joined) {
        asked += it
        it in withRoles
    }

    @Test
    fun `the room's own roles come first`() = runTest {
        val asked = mutableListOf<RoomId>()
        assertThat(resolve(withRoles = setOf(room, spaceA, spaceB), canonical = listOf(spaceB), joined = listOf(spaceA, spaceB), asked = asked))
            .isEqualTo(room)
        assertThat(asked).containsExactly(room)
    }

    @Test
    fun `otherwise the canonical parent's roles, before a parent earlier by room id`() = runTest {
        assertThat(resolve(withRoles = setOf(spaceA, spaceB), canonical = listOf(spaceB), joined = listOf(spaceA, spaceB))).isEqualTo(spaceB)
    }

    @Test
    fun `otherwise the first joined parent by room id that has roles`() = runTest {
        val asked = mutableListOf<RoomId>()
        val source = resolve(withRoles = setOf(spaceB, spaceC), canonical = listOf(spaceA), joined = listOf(spaceC, spaceA, spaceB), asked = asked)
        assertThat(source).isEqualTo(spaceB)
        // Each room is asked once, the canonical parent among them.
        assertThat(asked).containsExactly(room, spaceA, spaceB).inOrder()
    }

    @Test
    fun `room ids are in plain string order`() = runTest {
        val upper = RoomId("!Zed:example.org")
        val lower = RoomId("!abc:example.org")
        // 'Z' (0x5a) sorts before 'a' (0x61), whatever the locale says.
        assertThat(resolve(withRoles = setOf(upper, lower), joined = listOf(lower, upper))).isEqualTo(upper)
    }

    @Test
    fun `of several canonical parents the first by room id with roles`() = runTest {
        assertThat(resolve(withRoles = setOf(spaceC), canonical = listOf(spaceC, spaceB), joined = listOf(spaceA, spaceB, spaceC))).isEqualTo(spaceC)
    }

    @Test
    fun `no roles anywhere is no source`() = runTest {
        assertThat(resolve(withRoles = emptySet(), canonical = listOf(spaceA), joined = listOf(spaceA, spaceB))).isNull()
        assertThat(resolve(withRoles = setOf(spaceC))).isNull()
    }

    @Test
    fun `the room's parents are read from its m space parent events`() {
        val parents = LatticeRolesResolution.spaceParents(
            room,
            listOf(
                parent(spaceA, """{"via": ["example.org"], "canonical": true}"""),
                parent(spaceB, """{"via": ["example.org"]}"""),
                // A removed link has no via.
                parent(spaceC, """{}"""),
                parent(RoomId("!ddd:example.org"), """{"via": "example.org", "canonical": true}"""),
                // An empty via is no link, as on the desktop.
                parent(RoomId("!eee:example.org"), """{"via": [], "canonical": true}"""),
                parent(RoomId("!ggg:example.org"), """{"via": ["example.org"], "canonical": "true"}"""),
                // The room is not its own parent, and a state key that is no room id is nobody.
                parent(room, """{"via": ["example.org"], "canonical": true}"""),
                RawStateEvent(SPACE_PARENT_EVENT_TYPE, "#alias:example.org", """{"via": ["example.org"]}"""),
                RawStateEvent("m.space.child", spaceC.value, """{"via": ["example.org"]}"""),
                parent(RoomId("!fff:example.org"), "not json"),
            ),
        )
        assertThat(parents).containsExactly(spaceA, true, spaceB, false, RoomId("!ggg:example.org"), false)
    }

    @Test
    fun `a space links to a child with an m space child event for it that has a via`() {
        fun child(childId: RoomId, content: String) = RawStateEvent(SPACE_CHILD_EVENT_TYPE, childId.value, content)
        val links = listOf(child(spaceA, """{"via": ["example.org"]}"""), child(room, """{"via": ["example.org"]}"""))
        assertThat(LatticeRolesResolution.isChildLink(room, links)).isTrue()
        listOf(
            emptyList(),
            listOf(child(spaceA, """{"via": ["example.org"]}""")),
            listOf(child(room, """{}""")),
            listOf(child(room, """{"via": []}""")),
            listOf(child(room, """{"via": "example.org"}""")),
            listOf(child(room, "not json")),
            listOf(RawStateEvent(SPACE_PARENT_EVENT_TYPE, room.value, """{"via": ["example.org"]}""")),
        ).forEach { events ->
            assertThat(LatticeRolesResolution.isChildLink(room, events)).isFalse()
        }
    }

    @Test
    fun `the canonical parents are those that say so and that the user has joined, by room id`() {
        val parents = mapOf(spaceC to true, spaceA to true, spaceB to false, RoomId("!left:example.org") to true)
        val joined = setOf(spaceA, spaceB, spaceC)
        assertThat(LatticeRolesResolution.canonicalParents(parents) { it in joined }).containsExactly(spaceA, spaceC).inOrder()
        assertThat(LatticeRolesResolution.canonicalParents(parents) { false }).isEmpty()
    }

    private fun parent(spaceId: RoomId, content: String) = RawStateEvent(SPACE_PARENT_EVENT_TYPE, spaceId.value, content)
}
