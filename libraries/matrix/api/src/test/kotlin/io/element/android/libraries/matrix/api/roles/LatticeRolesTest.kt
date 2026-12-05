/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Test

class LatticeRolesTest {
    private val admin = LatticeRole(id = "admin", name = "Admin", color = 0xe5484d, hoist = true)
    private val mod = LatticeRole(id = "mod", name = "Moderator", color = 0x30a46c, hoist = true)
    private val reg = LatticeRole(id = "reg", name = "Regulars", color = 0x6875f5, hoist = false)
    private val bots = LatticeRole(id = "bots", name = "Bots", color = null, hoist = true)
    private val quiet = LatticeRole(id = "quiet", name = "Quiet", color = null, hoist = false)

    private val alice = UserId("@alice:example.org")
    private val bob = UserId("@bob:example.org")
    private val carol = UserId("@carol:example.org")
    private val dave = UserId("@dave:example.org")
    private val erin = UserId("@erin:example.org")
    private val frank = UserId("@frank:example.org")

    private val roles = LatticeRoles(
        roles = persistentListOf(admin, mod, reg, bots, quiet),
        memberRoleIds = persistentMapOf(
            // In the event's order, not the rank's, with a repeat and an id of no role.
            alice to persistentListOf("reg", "admin", "reg"),
            bob to persistentListOf("mod"),
            carol to persistentListOf("bots", "reg"),
            dave to persistentListOf("quiet", "gone"),
            erin to persistentListOf("gone"),
        ),
        sourceRoomId = RoomId("!space:example.org"),
    )

    @Test
    fun `a member's roles are in rank order, without repeats or unknown ids`() {
        assertThat(roles.rolesOf(alice)).containsExactly(admin, reg).inOrder()
        assertThat(roles.rolesOf(dave)).containsExactly(quiet)
        assertThat(roles.rolesOf(erin)).isEmpty()
        assertThat(roles.rolesOf(frank)).isEmpty()
    }

    @Test
    fun `a member's colour is that of their highest role with a colour`() {
        assertThat(roles.colorOf(alice)).isEqualTo(0xe5484d)
        assertThat(roles.colorOf(bob)).isEqualTo(0x30a46c)
        // Bots is higher but has no colour: Regulars gives it.
        assertThat(roles.colorOf(carol)).isEqualTo(0x6875f5)
    }

    @Test
    fun `a member without a coloured role has no colour, and keeps the colour of their user id`() {
        assertThat(roles.colorOf(dave)).isNull()
        assertThat(roles.colorOf(erin)).isNull()
        assertThat(roles.colorOf(frank)).isNull()
    }

    @Test
    fun `the hoisted role of a member is their highest hoisted role`() {
        assertThat(roles.hoistedRoleOf(alice)).isEqualTo(admin)
        assertThat(roles.hoistedRoleOf(carol)).isEqualTo(bots)
        assertThat(roles.hoistedRoleOf(dave)).isNull()
    }

    @Test
    fun `members are grouped under their highest hoisted role, groups in rank order, empty ones left out`() {
        val members = listOf(frank, carol, bob, alice, dave, erin)
        val grouping = roles.groupByHoistedRole(members) { it }
        assertThat(grouping.groups.map { it.role }).containsExactly(admin, mod, bots).inOrder()
        assertThat(grouping.groups.map { it.members }).containsExactly(listOf(alice), listOf(bob), listOf(carol)).inOrder()
        assertThat(grouping.rest).containsExactly(frank, dave, erin).inOrder()
    }

    @Test
    fun `a hoisted role nobody has is no group`() {
        val grouping = roles.groupByHoistedRole(listOf(dave, frank)) { it }
        assertThat(grouping.groups).isEmpty()
        assertThat(grouping.rest).containsExactly(dave, frank).inOrder()
    }

    @Test
    fun `without roles nothing changes`() {
        val none = LatticeRoles.NONE
        assertThat(none.isEmpty).isTrue()
        assertThat(none.sourceRoomId).isNull()
        listOf(alice, bob, frank).forEach {
            assertThat(none.rolesOf(it)).isEmpty()
            assertThat(none.colorOf(it)).isNull()
            assertThat(none.hoistedRoleOf(it)).isNull()
        }
        val members = listOf(frank, alice, bob)
        val grouping = none.groupByHoistedRole(members) { it }
        assertThat(grouping.groups).isEmpty()
        assertThat(grouping.rest).containsExactlyElementsIn(members).inOrder()
    }

    @Test
    fun `assignments without roles change nothing`() {
        val orphans = LatticeRoles(
            roles = persistentListOf(),
            memberRoleIds = persistentMapOf(alice to persistentListOf("admin")),
            sourceRoomId = null,
        )
        assertThat(orphans.colorOf(alice)).isNull()
        assertThat(orphans.groupByHoistedRole(listOf(alice)) { it }.rest).containsExactly(alice)
    }
}
