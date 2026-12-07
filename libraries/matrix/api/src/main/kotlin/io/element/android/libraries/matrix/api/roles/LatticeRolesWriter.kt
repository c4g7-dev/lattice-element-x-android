/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random

/**
 * Lattice: writes the two state events of Discord-like roles as the desktop writes them (`RoleWrites.ts`), so that what one
 * app writes the other reads, and neither loses what the other wrote.
 *
 * - `io.lattice.roles`: every role in rank order, its entry as it was read with the fields this app does not know kept,
 *   and its own fields as they are now: the colour as `#rrggbb` in lower case, no `color` for a role without one, `hoist`
 *   always written. Fields of the content this app does not know are kept. Entries a reader drops are not written again.
 * - `io.lattice.member_roles`: the role ids, each once, with ids of roles this app does not know kept (another app may
 *   have just made the role) and fields it does not know kept; `{"roles": []}` for no roles.
 *
 * The functions on lists of roles throw [IllegalArgumentException] where a change breaks the format.
 */
object LatticeRolesWriter {
    /** How many characters a new role's id has. */
    const val NEW_ID_LENGTH = 8

    private const val ID_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
    private const val RGB_MASK = 0xffffff

    /**
     * What a role is made of when it is created or edited.
     *
     * @property name the name as typed: it is trimmed, and must then have 1 to 32 characters.
     * @property color the colour, `0xRRGGBB`, or null for no colour.
     * @property hoist whether the member list shows the role's members as a group of their own.
     */
    data class RoleFields(
        val name: String,
        val color: Int?,
        val hoist: Boolean,
    )

    /** A role's name as it is shown and written: trimmed, or null where it then has not 1 to 32 characters. */
    fun cleanName(name: String): String? = name.trim().takeIf { it.length in 1..LatticeRolesParser.MAX_NAME_LENGTH }

    /** `0xRRGGBB` as a role writes it: `#rrggbb`, in lower case. */
    fun formatColor(color: Int): String = "#%06x".format(color and RGB_MASK)

    /** A new role id: [NEW_ID_LENGTH] characters of `[a-z0-9]`, none of [taken]. [random] gives numbers in [0, 1). */
    fun newRoleId(taken: Collection<String>, random: () -> Double = Random.Default::nextDouble): String {
        val used = taken.toSet()
        while (true) {
            val id = buildString {
                repeat(NEW_ID_LENGTH) {
                    append(ID_ALPHABET[(random() * ID_ALPHABET.length).toInt().coerceIn(0, ID_ALPHABET.length - 1)])
                }
            }
            if (id !in used) return id
        }
    }

    /** [roles] with a new role [id] at the end, the lowest rank. */
    fun withNewRole(roles: List<LatticeRole>, id: String, fields: RoleFields): List<LatticeRole> {
        require(roles.none { it.id == id }) { "There is a role $id already" }
        return roles + fields.toRole(id)
    }

    /** [roles] with the role [id] changed; its id and its rank stay, and so do the fields this app does not know. */
    fun withEditedRole(roles: List<LatticeRole>, id: String, fields: RoleFields): List<LatticeRole> {
        require(roles.any { it.id == id }) { "There is no role $id" }
        val edited = fields.toRole(id)
        return roles.map { if (it.id == id) edited else it }
    }

    /** [roles] without the role [id]. The assignments that name it are left alone: they are ignored on read. */
    fun withoutRole(roles: List<LatticeRole>, id: String): List<LatticeRole> = roles.filter { it.id != id }

    /** [roles] with the role [id] moved to [index] (0 is the highest rank), kept within the list. */
    fun withRoleMoved(roles: List<LatticeRole>, id: String, index: Int): List<LatticeRole> {
        val from = roles.indexOfFirst { it.id == id }
        if (from < 0) return roles.toList()
        val moved = roles.toMutableList()
        val role = moved.removeAt(from)
        moved.add(index.coerceIn(0, moved.size), role)
        return moved
    }

    /**
     * [roles] in the order of [order] (role ids, the highest first). Roles [order] does not name, made meanwhile by
     * somebody else, keep their order after those it does.
     */
    fun withRoleOrder(roles: List<LatticeRole>, order: List<String>): List<LatticeRole> {
        val place = order.withIndex().associate { (index, id) -> id to index }
        return roles.sortedBy { place[it.id] ?: Int.MAX_VALUE }
    }

    /**
     * The content of `io.lattice.roles` for [roles], in their order, as JSON: [previousJson]'s content with its `roles`
     * replaced, each role written over the entry it was read from (see the class).
     */
    fun rolesContent(previousJson: String?, roles: List<LatticeRole>): String {
        val previous = LatticeRolesParser.parseObject(previousJson)
        val rawById = HashMap<String, JsonObject>()
        (previous?.get("roles") as? JsonArray)
            ?.take(LatticeRolesParser.MAX_ROLES)
            ?.forEach { element ->
                val role = LatticeRolesParser.parseRole(element) ?: return@forEach
                // The first entry with an id is the one that is read
                rawById.putIfAbsent(role.id, element as JsonObject)
            }
        val content = LinkedHashMap<String, JsonElement>(previous.orEmpty())
        content["roles"] = JsonArray(roles.map { roleEntry(rawById[it.id], it) })
        return JsonObject(content).toString()
    }

    /**
     * The content of a member's `io.lattice.member_roles` with [roleId] given ([assigned]) or taken away, as JSON, from
     * [previousJson], their content as it is now (null for none). See the class.
     */
    fun memberRolesContent(previousJson: String?, roleId: String, assigned: Boolean): String {
        val previous = LatticeRolesParser.parseObject(previousJson)
        val ids = LatticeRolesParser.parseMemberRoleIds(previousJson).filter { it != roleId }.toMutableList()
        if (assigned) ids += roleId
        val content = LinkedHashMap<String, JsonElement>(previous.orEmpty())
        content["roles"] = JsonArray(ids.map(::JsonPrimitive))
        return JsonObject(content).toString()
    }

    /** The entry of the array for [role]: [raw], the entry it was read from, with the role's own fields as they are now. */
    private fun roleEntry(raw: JsonObject?, role: LatticeRole): JsonObject {
        val entry = LinkedHashMap<String, JsonElement>(raw.orEmpty())
        entry["id"] = JsonPrimitive(role.id)
        entry["name"] = JsonPrimitive(role.name)
        if (role.color != null) entry["color"] = JsonPrimitive(formatColor(role.color)) else entry.remove("color")
        entry["hoist"] = JsonPrimitive(role.hoist)
        return JsonObject(entry)
    }

    private fun RoleFields.toRole(id: String): LatticeRole {
        val name = requireNotNull(cleanName(name)) { "A role's name has 1 to ${LatticeRolesParser.MAX_NAME_LENGTH} characters" }
        return LatticeRole(id = id, name = name, color = color?.and(RGB_MASK), hoist = hoist)
    }
}
