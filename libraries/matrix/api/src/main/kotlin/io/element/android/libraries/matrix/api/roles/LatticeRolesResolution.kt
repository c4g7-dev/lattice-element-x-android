/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.roles

import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Lattice: which room's roles apply to a room, as the desktop decides it.
 *
 * 1. The room's own `io.lattice.roles`, if it has at least one valid role.
 * 2. Otherwise its canonical parent space: the `m.space.parent` with `"canonical": true` that the user has joined, if
 *    that space has roles (where a room names more than one, the first by room id that has roles).
 * 3. Otherwise, of the joined parent spaces (from `m.space.parent` in the room, or `m.space.child` in joined spaces), the
 *    first by room id (plain string order) that has roles.
 *
 * A link, either way, stands only where its `via` is an array that is not empty, and its parent is a joined space.
 * 4. Otherwise none, and everything looks as it does upstream.
 *
 * The assignments are read from the room the roles were found in.
 */
object LatticeRolesResolution {
    /** The type of the state event that names a room's parent space, with the space's id as its state key. */
    const val SPACE_PARENT_EVENT_TYPE = "m.space.parent"

    /** The type of the state event of a space that names a child room, with the room's id as its state key. */
    const val SPACE_CHILD_EVENT_TYPE = "m.space.child"

    /**
     * The room whose roles apply to [roomId]: [roomId] itself, then each of [canonicalParentIds], then each of
     * [joinedParentIds], each list in plain string order of room ids; the first that [hasRoles], or null where none has.
     * Each room is asked once at most.
     */
    suspend fun resolveSource(
        roomId: RoomId,
        canonicalParentIds: Collection<RoomId>,
        joinedParentIds: Collection<RoomId>,
        hasRoles: suspend (RoomId) -> Boolean,
    ): RoomId? {
        val candidates = buildList {
            add(roomId)
            addAll(canonicalParentIds.sortedBy { it.value })
            addAll(joinedParentIds.sortedBy { it.value })
        }.distinct()
        return candidates.firstOrNull { hasRoles(it) }
    }

    /**
     * The parent spaces the room's own `m.space.parent` [events] name, by their state key, mapped to whether they say
     * `"canonical": true`. A link stands where its `via` is an array that is not empty, as the desktop has it; one without
     * is a removed link. The room itself is never its own parent.
     */
    fun spaceParents(roomId: RoomId, events: List<RawStateEvent>): Map<RoomId, Boolean> {
        return events
            .filter { it.type == SPACE_PARENT_EVENT_TYPE && it.stateKey != roomId.value && MatrixPatterns.isRoomId(it.stateKey) }
            .mapNotNull { event ->
                val content = parseObject(event.contentJson) ?: return@mapNotNull null
                if (!hasVia(content)) return@mapNotNull null
                val canonical = (content["canonical"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
                RoomId(event.stateKey) to canonical
            }
            .toMap()
    }

    /** The canonical parent spaces of a room, from its [spaceParents] (see [spaceParents]): those that say so and that [isJoined]. */
    fun canonicalParents(spaceParents: Map<RoomId, Boolean>, isJoined: (RoomId) -> Boolean): List<RoomId> {
        return spaceParents
            .filter { (roomId, canonical) -> canonical && isJoined(roomId) }
            .keys
            .sortedBy { it.value }
    }

    /**
     * Whether a space's `m.space.child` [events] link to [childId]: one with the child's id as its state key and a `via`
     * that is an array that is not empty.
     */
    fun isChildLink(childId: RoomId, events: List<RawStateEvent>): Boolean {
        return events.any { event ->
            event.type == SPACE_CHILD_EVENT_TYPE && event.stateKey == childId.value && parseObject(event.contentJson)?.let(::hasVia) == true
        }
    }

    private fun hasVia(content: JsonObject): Boolean = (content["via"] as? JsonArray)?.isNotEmpty() == true

    private fun parseObject(json: String): JsonObject? = try {
        Json.parseToJsonElement(json) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }
}
