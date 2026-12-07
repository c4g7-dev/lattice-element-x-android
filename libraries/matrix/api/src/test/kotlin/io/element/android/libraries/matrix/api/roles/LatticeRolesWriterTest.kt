/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.roles.LatticeRolesWriter.RoleFields
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The cases of the desktop's `RoleWrites.test.ts`, with its fixtures, so that both apps write the same events: what one
 * writes the other reads, and neither drops what the other wrote.
 */
class LatticeRolesWriterTest {
    // The desktop's fixture: a field of the content and a field of an entry that no app knows, a colour in upper case
    private val content = """
        {
          "org.example.top": "kept",
          "roles": [
            { "id": "admin", "name": "Admin", "color": "#E5484D", "hoist": true, "org.example.icon": "crown" },
            { "id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true },
            { "id": "bots", "name": "Bots" }
          ]
        }
    """.trimIndent()

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun roles() = LatticeRolesParser.parseRoles(content)

    @Test
    fun `writes every role back with the fields it does not know, the colour in lower case and hoist`() {
        val written = LatticeRolesWriter.rolesContent(content, roles())
        assertThat(json(written)).isEqualTo(
            json(
                """
                {
                  "org.example.top": "kept",
                  "roles": [
                    { "id": "admin", "name": "Admin", "color": "#e5484d", "hoist": true, "org.example.icon": "crown" },
                    { "id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true },
                    { "id": "bots", "name": "Bots", "hoist": false }
                  ]
                }
                """.trimIndent()
            )
        )
        // And it reads back as it was
        assertThat(LatticeRolesParser.parseRoles(written)).isEqualTo(roles())
    }

    @Test
    fun `keeps the order of the fields, as the desktop writes them`() {
        val written = LatticeRolesWriter.rolesContent(content, roles())
        assertThat(written).startsWith(
            """{"org.example.top":"kept","roles":[{"id":"admin","name":"Admin","color":"#e5484d","hoist":true,"org.example.icon":"crown"}"""
        )
    }

    @Test
    fun `does not write the entries a reader drops`() {
        val withBad = """{"roles": [{"id": "BAD", "name": "x"}, {"id": "mod", "name": "Moderator"}, {"id": "mod", "name": "Dup"}]}"""
        val written = LatticeRolesWriter.rolesContent(withBad, LatticeRolesParser.parseRoles(withBad))
        assertThat(json(written)).isEqualTo(json("""{"roles": [{"id": "mod", "name": "Moderator", "hoist": false}]}"""))
    }

    @Test
    fun `makes a content of its own where there was none`() {
        assertThat(json(LatticeRolesWriter.rolesContent(null, emptyList()))).isEqualTo(json("""{"roles": []}"""))
        assertThat(json(LatticeRolesWriter.rolesContent("not json", emptyList()))).isEqualTo(json("""{"roles": []}"""))
    }

    @Test
    fun `adds a new role at the lowest rank, trimmed and in lower case`() {
        val roles = LatticeRolesWriter.withNewRole(roles(), "k3n9x0aa", RoleFields(name = "  Regulars ", color = 0x6875F5, hoist = false))
        assertThat(roles.map { it.id }).containsExactly("admin", "mod", "bots", "k3n9x0aa").inOrder()
        val written = json(LatticeRolesWriter.rolesContent(content, roles))
        assertThat(written).isEqualTo(
            json(
                """
                {
                  "org.example.top": "kept",
                  "roles": [
                    { "id": "admin", "name": "Admin", "color": "#e5484d", "hoist": true, "org.example.icon": "crown" },
                    { "id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true },
                    { "id": "bots", "name": "Bots", "hoist": false },
                    { "id": "k3n9x0aa", "name": "Regulars", "color": "#6875f5", "hoist": false }
                  ]
                }
                """.trimIndent()
            )
        )
    }

    @Test
    fun `refuses an empty name, a name too long and an id that is taken`() {
        assertThrows(IllegalArgumentException::class.java) {
            LatticeRolesWriter.withNewRole(emptyList(), "abc", RoleFields(name = "  ", color = null, hoist = false))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LatticeRolesWriter.withNewRole(emptyList(), "abc", RoleFields(name = "n".repeat(33), color = null, hoist = false))
        }
        assertThrows(IllegalArgumentException::class.java) {
            LatticeRolesWriter.withNewRole(roles(), "mod", RoleFields(name = "M", color = null, hoist = false))
        }
        // 32 characters is the most a name has
        val roles = LatticeRolesWriter.withNewRole(emptyList(), "abc", RoleFields(name = "n".repeat(32), color = null, hoist = false))
        assertThat(roles.single().name).hasLength(32)
    }

    @Test
    fun `keeps the id, the rank and the unknown fields of an edited role`() {
        val roles = LatticeRolesWriter.withEditedRole(roles(), "admin", RoleFields(name = "Owners", color = null, hoist = false))
        val written = json(LatticeRolesWriter.rolesContent(content, roles))
        assertThat(written).isEqualTo(
            json(
                """
                {
                  "org.example.top": "kept",
                  "roles": [
                    { "id": "admin", "name": "Owners", "hoist": false, "org.example.icon": "crown" },
                    { "id": "mod", "name": "Moderator", "color": "#30a46c", "hoist": true },
                    { "id": "bots", "name": "Bots", "hoist": false }
                  ]
                }
                """.trimIndent()
            )
        )
        assertThrows(IllegalArgumentException::class.java) {
            LatticeRolesWriter.withEditedRole(roles(), "gone", RoleFields(name = "Gone", color = null, hoist = false))
        }
    }

    @Test
    fun `deletes a role`() {
        assertThat(LatticeRolesWriter.withoutRole(roles(), "mod").map { it.id }).containsExactly("admin", "bots").inOrder()
    }

    @Test
    fun `moves a role, within the list`() {
        val roles = roles()
        assertThat(LatticeRolesWriter.withRoleMoved(roles, "bots", 0).map { it.id }).containsExactly("bots", "admin", "mod").inOrder()
        assertThat(LatticeRolesWriter.withRoleMoved(roles, "admin", 1).map { it.id }).containsExactly("mod", "admin", "bots").inOrder()
        assertThat(LatticeRolesWriter.withRoleMoved(roles, "admin", 99).map { it.id }).containsExactly("mod", "bots", "admin").inOrder()
        assertThat(LatticeRolesWriter.withRoleMoved(roles, "gone", 0).map { it.id }).containsExactly("admin", "mod", "bots").inOrder()
    }

    @Test
    fun `puts roles in an order, keeping roles it does not name at the end`() {
        val roles = LatticeRolesWriter.withNewRole(roles(), "new", RoleFields(name = "New", color = null, hoist = false))
        assertThat(LatticeRolesWriter.withRoleOrder(roles, listOf("bots", "admin", "mod")).map { it.id })
            .containsExactly("bots", "admin", "mod", "new")
            .inOrder()
    }

    @Test
    fun `makes ids of 8 characters a-z0-9 that are not taken`() {
        val sequence = listOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5)
        var i = 0
        assertThat(LatticeRolesWriter.newRoleId(listOf("aaaaaaaa")) { sequence[i++ % sequence.size] }).isEqualTo("ssssssss")
        assertThat(LatticeRolesWriter.newRoleId(emptyList())).matches("^[a-z0-9]{8}$")
    }

    @Test
    fun `writes colours as the desktop does`() {
        assertThat(LatticeRolesWriter.formatColor(0xE5484D)).isEqualTo("#e5484d")
        assertThat(LatticeRolesWriter.formatColor(0x00000f)).isEqualTo("#00000f")
        assertThat(LatticeRolesWriter.formatColor(0x7f6875f5)).isEqualTo("#6875f5")
    }

    @Test
    fun `gives a first role`() {
        assertThat(json(LatticeRolesWriter.memberRolesContent(null, "mod", assigned = true))).isEqualTo(json("""{"roles": ["mod"]}"""))
        assertThat(json(LatticeRolesWriter.memberRolesContent("{}", "mod", assigned = true))).isEqualTo(json("""{"roles": ["mod"]}"""))
    }

    @Test
    fun `takes away the last role as an empty list`() {
        assertThat(json(LatticeRolesWriter.memberRolesContent("""{"roles": ["mod"]}""", "mod", assigned = false))).isEqualTo(json("""{"roles": []}"""))
    }

    @Test
    fun `keeps fields it does not know and ids of roles it does not know, and drops duplicates`() {
        assertThat(json(LatticeRolesWriter.memberRolesContent("""{"roles": ["gone", "mod", "mod"], "org.example": true}""", "reg", assigned = true)))
            .isEqualTo(json("""{"roles": ["gone", "mod", "reg"], "org.example": true}"""))
        assertThat(json(LatticeRolesWriter.memberRolesContent("""{"roles": ["gone", "mod"]}""", "mod", assigned = false)))
            .isEqualTo(json("""{"roles": ["gone"]}"""))
    }

    @Test
    fun `gives a role once`() {
        assertThat(json(LatticeRolesWriter.memberRolesContent("""{"roles": ["mod"]}""", "mod", assigned = true))).isEqualTo(json("""{"roles": ["mod"]}"""))
    }

    @Test
    fun `a member's roles as written read back as the desktop reads them`() {
        val written = LatticeRolesWriter.memberRolesContent("""{"roles": ["reg"]}""", "mod", assigned = true)
        assertThat(LatticeRolesParser.parseMemberRoleIds(written)).containsExactly("reg", "mod").inOrder()
    }
}
