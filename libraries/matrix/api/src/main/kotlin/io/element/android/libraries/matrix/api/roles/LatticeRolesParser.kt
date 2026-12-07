/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Lattice: reads the two state events of Discord-like roles, as the desktop reads them.
 *
 * - `io.lattice.roles`, state key `""`: `{"roles": [{"id", "name", "color"?, "hoist"?}, …]}`, highest role first.
 * - `io.lattice.member_roles`, state key `"_" + user id`: `{"roles": ["<role id>", …]}`.
 *
 * Whatever breaks the format is dropped, never guessed at: a role that breaks a rule, and every role after the first 50
 * of the array; a missing or invalid `roles` is no roles. Unknown fields are ignored.
 */
object LatticeRolesParser {
    /** The type of the event with the roles, sent in a space (or a room in no space) with the state key `""`. */
    const val ROLES_EVENT_TYPE = "io.lattice.roles"

    /** The type of the event with a member's roles, in the room of the roles, with the state key [memberRolesStateKey]. */
    const val MEMBER_ROLES_EVENT_TYPE = "io.lattice.member_roles"

    /** The state key of the roles' event. */
    const val ROLES_STATE_KEY = ""

    /** How many entries of the array are read: those after are dropped. */
    const val MAX_ROLES = 50

    /** The longest name of a role, trimmed, in UTF-16 code units as the desktop counts them. */
    const val MAX_NAME_LENGTH = 32
    private const val STATE_KEY_PREFIX = "_"
    private const val RGB_MASK = 0xffffff

    private val ID = Regex("^[a-z0-9_-]{1,32}$")
    private val COLOR = Regex("^#[0-9a-fA-F]{6}$")

    /**
     * The state key of [userId]'s roles: `"_" + user id`. A state key starting with `@` could only be sent by that user
     * (Matrix's authorisation rules), so the underscore lets moderators send it.
     */
    fun memberRolesStateKey(userId: UserId): String = STATE_KEY_PREFIX + userId.value

    /** The user a member roles' state key is for, or null where [stateKey] is not `"_" + a user id`. */
    fun userIdFromMemberRolesStateKey(stateKey: String): UserId? {
        if (!stateKey.startsWith(STATE_KEY_PREFIX)) return null
        val userId = stateKey.removePrefix(STATE_KEY_PREFIX)
        return if (MatrixPatterns.isUserId(userId)) UserId(userId) else null
    }

    /** The valid roles of a roles event's [contentJson], highest first; empty where there are none or it is not JSON. */
    fun parseRoles(contentJson: String?): List<LatticeRole> {
        val roles = parseObject(contentJson)?.get("roles") as? JsonArray ?: return emptyList()
        val seenIds = HashSet<String>()
        return roles
            .take(MAX_ROLES)
            .mapNotNull(::parseRole)
            .filter { seenIds.add(it.id) }
    }

    /** The role ids of a member roles event's [contentJson], in order, without repeats; empty for an empty or invalid content. */
    fun parseMemberRoleIds(contentJson: String?): List<String> {
        val roles = parseObject(contentJson)?.get("roles") as? JsonArray ?: return emptyList()
        return roles
            .mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
            .distinct()
    }

    /**
     * The roles and assignments of the state events [events] of [roomId], as fetched from the room's state: its roles
     * event and every member roles event. [LatticeRoles.NONE] where the room has no valid role.
     */
    fun parseRoomState(roomId: RoomId, events: List<RawStateEvent>): LatticeRoles {
        val roles = events
            .firstOrNull { it.type == ROLES_EVENT_TYPE && it.stateKey == ROLES_STATE_KEY }
            ?.let { parseRoles(it.contentJson) }
            .orEmpty()
        if (roles.isEmpty()) return LatticeRoles.NONE
        val memberRoleIds = events
            .filter { it.type == MEMBER_ROLES_EVENT_TYPE }
            .mapNotNull { event ->
                val userId = userIdFromMemberRolesStateKey(event.stateKey) ?: return@mapNotNull null
                val ids = parseMemberRoleIds(event.contentJson)
                if (ids.isEmpty()) null else userId to ids.toImmutableList()
            }
            .toMap()
        return LatticeRoles(
            roles = roles.toImmutableList(),
            memberRoleIds = memberRoleIds.toImmutableMap(),
            sourceRoomId = roomId,
        )
    }

    /** `#rrggbb` (either case) as `0xRRGGBB`, or null where [color] is not one. */
    fun parseColor(color: String): Int? = if (COLOR.matches(color)) color.substring(1).toInt(radix = 16) and RGB_MASK else null

    /** One entry of the roles' array, or null where it breaks a rule (see [parseRoles]). */
    internal fun parseRole(element: JsonElement): LatticeRole? {
        val entry = element as? JsonObject ?: return null
        val id = entry.string("id")?.takeIf(ID::matches) ?: return null
        // In UTF-16 code units, as the desktop counts them.
        val name = entry.string("name")?.trim()?.takeIf { it.length in 1..MAX_NAME_LENGTH } ?: return null
        val color = when (val value = entry["color"]) {
            null, JsonNull -> null
            else -> (value as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content?.let(::parseColor) ?: return null
        }
        val hoist = when (val value = entry["hoist"]) {
            null, JsonNull -> false
            else -> (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: return null
        }
        return LatticeRole(id = id, name = name, color = color, hoist = hoist)
    }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content

    internal fun parseObject(json: String?): JsonObject? {
        if (json.isNullOrBlank()) return null
        return try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (_: IllegalArgumentException) {
            // Not JSON: SerializationException is an IllegalArgumentException.
            null
        }
    }
}
