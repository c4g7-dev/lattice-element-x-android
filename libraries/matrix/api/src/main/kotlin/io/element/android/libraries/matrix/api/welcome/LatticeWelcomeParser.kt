/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.welcome

import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Lattice: reads a space's welcome screen, `io.lattice.welcome` with the state key `""`, as the desktop reads it:
 *
 * ```
 * {"enabled": true, "description": "…", "channels": [{"room_id": "!…", "title": "Say hello", "emoji": "👋"}, …]}
 * ```
 *
 * - `enabled` must be `true`: absent, or anything else, is no welcome screen.
 * - `description` is trimmed and cut at [MAX_DESCRIPTION_LENGTH] characters with "…"; one that is not a string, or empty
 *   once trimmed, is none.
 * - Of `channels`, the first [MAX_CHANNELS] valid entries are kept, the first valid one for each room. An entry is valid
 *   with a `room_id` that is a room ID (it starts with `!`) and a `title` of 1 to [MAX_TITLE_LENGTH] characters once
 *   trimmed. An `emoji` longer than [MAX_EMOJI_LENGTH] characters, or not a string, is no emoji: the entry stays.
 * - Unknown fields are ignored.
 *
 * Lengths are counted in UTF-16 code units, as the desktop counts them. Which entries are shown, those whose room is a
 * child of the space, is [childLinks]' to say.
 */
object LatticeWelcomeParser {
    /** The type of a space's welcome screen. */
    const val WELCOME_EVENT_TYPE = "io.lattice.welcome"

    /** The state key of a space's welcome screen. */
    const val WELCOME_STATE_KEY = ""

    /** The type of the state event of a space that names a child room, with the room's ID as its state key. */
    const val SPACE_CHILD_EVENT_TYPE = "m.space.child"

    /** How many channels are kept. */
    const val MAX_CHANNELS = 5

    /** The longest description, after which it is cut. */
    const val MAX_DESCRIPTION_LENGTH = 300

    /** The longest title of a channel. */
    const val MAX_TITLE_LENGTH = 40

    /** The longest emoji of a channel. */
    const val MAX_EMOJI_LENGTH = 8

    private const val ELLIPSIS = "…"
    private const val ROOM_ID_SIGIL = "!"

    /** The welcome screen of the event's [contentJson], or null where it is not enabled, or the content is not a JSON object. */
    fun parse(contentJson: String?): LatticeWelcome? {
        val content = parseObject(contentJson) ?: return null
        val enabled = (content["enabled"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true
        if (!enabled) return null
        val channels = (content["channels"] as? JsonArray)
            .orEmpty()
            .asSequence()
            .mapNotNull(::parseChannel)
            .distinctBy { it.roomId }
            .take(MAX_CHANNELS)
            .toList()
        return LatticeWelcome(
            description = content.string("description")?.let(::cutDescription),
            channels = channels,
        )
    }

    /**
     * The rooms that a space's `m.space.child` [events] link as its children, each with the servers of its `via`. As
     * on the desktop, a link stands where its `via` is an array that is not empty; one without is a removed link.
     */
    fun childLinks(events: List<RawStateEvent>): Map<RoomId, List<String>> {
        return events
            .filter { it.type == SPACE_CHILD_EVENT_TYPE && MatrixPatterns.isRoomId(it.stateKey) }
            .mapNotNull { event ->
                val via = parseObject(event.contentJson)?.get("via") as? JsonArray
                if (via.isNullOrEmpty()) return@mapNotNull null
                RoomId(event.stateKey) to via.mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content?.ifEmpty { null } }
            }
            .toMap()
    }

    /** Trimmed, and past [MAX_DESCRIPTION_LENGTH] cut with "…", never in the middle of a character; null where empty. */
    private fun cutDescription(description: String): String? {
        val trimmed = description.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length <= MAX_DESCRIPTION_LENGTH) return trimmed
        val end = if (Character.isHighSurrogate(trimmed[MAX_DESCRIPTION_LENGTH - 1])) MAX_DESCRIPTION_LENGTH - 1 else MAX_DESCRIPTION_LENGTH
        return trimmed.substring(0, end) + ELLIPSIS
    }

    private fun parseChannel(element: JsonElement): LatticeWelcomeChannel? {
        val entry = element as? JsonObject ?: return null
        val roomId = entry.string("room_id")?.takeIf { it.startsWith(ROOM_ID_SIGIL) && MatrixPatterns.isRoomId(it) } ?: return null
        val title = entry.string("title")?.trim()?.takeIf { it.length in 1..MAX_TITLE_LENGTH } ?: return null
        val emoji = entry.string("emoji")?.trim()?.takeIf { it.length in 1..MAX_EMOJI_LENGTH }
        return LatticeWelcomeChannel(roomId = RoomId(roomId), title = title, emoji = emoji)
    }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content

    private fun parseObject(json: String?): JsonObject? {
        if (json.isNullOrBlank()) return null
        return try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (_: IllegalArgumentException) {
            // Not JSON: SerializationException is an IllegalArgumentException.
            null
        }
    }
}
