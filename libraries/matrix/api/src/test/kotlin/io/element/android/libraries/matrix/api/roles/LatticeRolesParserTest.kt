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
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser.ROLES_EVENT_TYPE
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import org.junit.Test

class LatticeRolesParserTest {
    private fun rolesOf(vararg entries: String) = LatticeRolesParser.parseRoles("""{"roles": [${entries.joinToString(",")}]}""")

    private fun idsOf(vararg entries: String) = rolesOf(*entries).map { it.id }

    @Test
    fun `the example of the spec is read in rank order`() {
        val roles = LatticeRolesParser.parseRoles(
            """
            {
              "roles": [
                { "id": "admin", "name": "Admin",     "color": "#e5484d", "hoist": true },
                { "id": "mod",   "name": "Moderator", "color": "#30a46c", "hoist": true },
                { "id": "reg",   "name": "Regulars",  "color": "#6875f5", "hoist": false },
                { "id": "bots",  "name": "Bots",                          "hoist": true }
              ]
            }
            """.trimIndent()
        )
        assertThat(roles).containsExactly(
            LatticeRole(id = "admin", name = "Admin", color = 0xe5484d, hoist = true),
            LatticeRole(id = "mod", name = "Moderator", color = 0x30a46c, hoist = true),
            LatticeRole(id = "reg", name = "Regulars", color = 0x6875f5, hoist = false),
            LatticeRole(id = "bots", name = "Bots", color = null, hoist = true),
        ).inOrder()
    }

    @Test
    fun `a missing or invalid roles is no roles`() {
        listOf(
            null,
            "",
            "   ",
            "not json",
            "[]",
            "\"roles\"",
            "42",
            "{}",
            """{"roles": null}""",
            """{"roles": "admin"}""",
            """{"roles": {"id": "admin", "name": "Admin"}}""",
            """{"roles": 3}""",
            """{"roles": []}""",
            """{"other": [{"id": "admin", "name": "Admin"}]}""",
        ).forEach { content ->
            assertThat(LatticeRolesParser.parseRoles(content)).isEmpty()
        }
    }

    @Test
    fun `an entry that is not an object is dropped`() {
        assertThat(idsOf("\"admin\"", "1", "null", "[]", "true", """{"id": "a", "name": "A"}""")).containsExactly("a")
    }

    @Test
    fun `an id that breaks the rules drops its role`() {
        val ids = idsOf(
            """{"name": "No id"}""",
            """{"id": null, "name": "Null id"}""",
            """{"id": 7, "name": "Number id"}""",
            """{"id": "", "name": "Empty id"}""",
            """{"id": "Admin", "name": "Upper case"}""",
            """{"id": "a b", "name": "Space"}""",
            """{"id": "a.b", "name": "Dot"}""",
            """{"id": "é", "name": "Accent"}""",
            """{"id": "${"a".repeat(33)}", "name": "33 characters"}""",
            """{"id": "${"a".repeat(32)}", "name": "32 characters"}""",
            """{"id": "a-b_9", "name": "Dash, underscore and digit"}""",
        )
        assertThat(ids).containsExactly("a".repeat(32), "a-b_9").inOrder()
    }

    @Test
    fun `a name that breaks the rules drops its role, and a name is trimmed`() {
        val roles = rolesOf(
            """{"id": "none"}""",
            """{"id": "null", "name": null}""",
            """{"id": "number", "name": 5}""",
            """{"id": "empty", "name": ""}""",
            """{"id": "blank", "name": "   "}""",
            """{"id": "long", "name": "${"n".repeat(33)}"}""",
            """{"id": "longtrimmed", "name": "  ${"n".repeat(32)}  "}""",
            """{"id": "padded", "name": "  Padded  "}""",
        )
        assertThat(roles.map { it.id to it.name }).containsExactly(
            "longtrimmed" to "n".repeat(32),
            "padded" to "Padded",
        ).inOrder()
    }

    @Test
    fun `a colour that is not #rrggbb drops its role, upper case is accepted`() {
        val roles = rolesOf(
            """{"id": "short", "name": "Short", "color": "#abc"}""",
            """{"id": "nohash", "name": "No hash", "color": "e5484d"}""",
            """{"id": "notahex", "name": "Not hex", "color": "#gggggg"}""",
            """{"id": "named", "name": "Named", "color": "red"}""",
            """{"id": "alpha", "name": "Alpha", "color": "#e5484dff"}""",
            """{"id": "number", "name": "Number", "color": 15026253}""",
            """{"id": "array", "name": "Array", "color": ["#e5484d"]}""",
            """{"id": "upper", "name": "Upper", "color": "#E5484D"}""",
            """{"id": "absent", "name": "Absent"}""",
            """{"id": "null", "name": "Null", "color": null}""",
        )
        assertThat(roles.map { it.id to it.color }).containsExactly(
            "upper" to 0xe5484d,
            "absent" to null,
            "null" to null,
        ).inOrder()
    }

    @Test
    fun `a hoist that is not a boolean drops its role, absent is false`() {
        val roles = rolesOf(
            """{"id": "string", "name": "String", "hoist": "true"}""",
            """{"id": "number", "name": "Number", "hoist": 1}""",
            """{"id": "object", "name": "Object", "hoist": {}}""",
            """{"id": "yes", "name": "Yes", "hoist": true}""",
            """{"id": "no", "name": "No", "hoist": false}""",
            """{"id": "absent", "name": "Absent"}""",
            """{"id": "null", "name": "Null", "hoist": null}""",
        )
        assertThat(roles.map { it.id to it.hoist }).containsExactly(
            "yes" to true,
            "no" to false,
            "absent" to false,
            "null" to false,
        ).inOrder()
    }

    @Test
    fun `the first valid entry with an id wins`() {
        val roles = rolesOf(
            """{"id": "a", "name": "", "color": "#000000"}""",
            """{"id": "a", "name": "First", "color": "#111111"}""",
            """{"id": "b", "name": "B"}""",
            """{"id": "a", "name": "Second", "color": "#222222"}""",
        )
        assertThat(roles.map { it.id to it.name }).containsExactly("a" to "First", "b" to "B").inOrder()
    }

    @Test
    fun `only the first 50 entries of the array are read`() {
        val entries = (0 until 60).map { """{"id": "r$it", "name": "Role $it"}""" }.toTypedArray()
        assertThat(idsOf(*entries)).containsExactlyElementsIn((0 until 50).map { "r$it" }).inOrder()
        // An invalid entry among the first 50 still counts as one of them.
        val withInvalid = arrayOf("""{"id": "BAD", "name": "Bad"}""") + entries
        assertThat(idsOf(*withInvalid)).containsExactlyElementsIn((0 until 49).map { "r$it" }).inOrder()
    }

    @Test
    fun `unknown fields are ignored`() {
        val roles = rolesOf("""{"id": "a", "name": "A", "icon": "mxc://x/y", "permissions": ["all"], "color": "#010203"}""")
        assertThat(roles).containsExactly(LatticeRole(id = "a", name = "A", color = 0x010203, hoist = false))
        assertThat(LatticeRolesParser.parseRoles("""{"version": 2, "roles": [{"id": "a", "name": "A"}]}""").map { it.id }).containsExactly("a")
    }

    @Test
    fun `member roles are read in order, without repeats or what is not a string`() {
        val ids = LatticeRolesParser.parseMemberRoleIds("""{"roles": ["mod", "reg", "mod", 3, null, {"id": "x"}, "unknown"]}""")
        assertThat(ids).containsExactly("mod", "reg", "unknown").inOrder()
    }

    @Test
    fun `an empty or invalid member roles content is no roles`() {
        listOf(null, "", "{}", """{"roles": []}""", """{"roles": "mod"}""", """{"roles": null}""", "[\"mod\"]", "nope").forEach {
            assertThat(LatticeRolesParser.parseMemberRoleIds(it)).isEmpty()
        }
    }

    @Test
    fun `the state key of a member's roles is an underscore and the user id`() {
        assertThat(LatticeRolesParser.memberRolesStateKey(UserId("@alice:example.org"))).isEqualTo("_@alice:example.org")
        assertThat(LatticeRolesParser.userIdFromMemberRolesStateKey("_@alice:example.org")).isEqualTo(UserId("@alice:example.org"))
    }

    @Test
    fun `a state key that is not an underscore and a user id is for nobody`() {
        listOf("@alice:example.org", "", "_", "_alice", "__@alice:example.org", "_ @alice:example.org", "x@alice:example.org").forEach {
            assertThat(LatticeRolesParser.userIdFromMemberRolesStateKey(it)).isNull()
        }
    }

    @Test
    fun `a room's state gives its roles and each member's, ignoring unknown ids, repeats and other keys`() {
        val roomId = RoomId("!space:example.org")
        val roles = LatticeRolesParser.parseRoomState(
            roomId,
            listOf(
                RawStateEvent(ROLES_EVENT_TYPE, "", """{"roles": [{"id": "admin", "name": "Admin", "color": "#e5484d"}, {"id": "reg", "name": "Regulars"}]}"""),
                RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_@alice:example.org", """{"roles": ["reg", "admin", "gone", "reg"]}"""),
                RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_@bob:example.org", """{"roles": []}"""),
                RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_@carol:example.org", "{}"),
                RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "@dave:example.org", """{"roles": ["admin"]}"""),
                RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_@erin:example.org", """{"roles": ["gone"]}"""),
            ),
        )
        assertThat(roles.sourceRoomId).isEqualTo(roomId)
        assertThat(roles.roles.map { it.id }).containsExactly("admin", "reg").inOrder()
        assertThat(roles.rolesOf(UserId("@alice:example.org")).map { it.id }).containsExactly("admin", "reg").inOrder()
        assertThat(roles.rolesOf(UserId("@bob:example.org"))).isEmpty()
        assertThat(roles.rolesOf(UserId("@carol:example.org"))).isEmpty()
        assertThat(roles.rolesOf(UserId("@dave:example.org"))).isEmpty()
        assertThat(roles.rolesOf(UserId("@erin:example.org"))).isEmpty()
    }

    @Test
    fun `a room's state without valid roles is no roles, whatever the assignments`() {
        val roomId = RoomId("!space:example.org")
        listOf(
            emptyList(),
            listOf(RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_@alice:example.org", """{"roles": ["admin"]}""")),
            listOf(
                RawStateEvent(ROLES_EVENT_TYPE, "", """{"roles": [{"id": "BAD", "name": "Admin"}]}"""),
                RawStateEvent(MEMBER_ROLES_EVENT_TYPE, "_@alice:example.org", """{"roles": ["BAD"]}"""),
            ),
            listOf(RawStateEvent(ROLES_EVENT_TYPE, "other", """{"roles": [{"id": "admin", "name": "Admin"}]}""")),
        ).forEach { events ->
            assertThat(LatticeRolesParser.parseRoomState(roomId, events)).isEqualTo(LatticeRoles.NONE)
        }
    }
}
