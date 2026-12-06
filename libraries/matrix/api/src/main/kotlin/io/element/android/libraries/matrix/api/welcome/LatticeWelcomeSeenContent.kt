/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.welcome

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Lattice: the account data of the welcome screens a user has seen, `io.lattice.welcome_seen`, as the desktop reads and
 * writes it: `{"spaces": {"!space:example.org": 1764950000000}}`, the time each was seen in milliseconds. It syncs, so a
 * space welcomed on one device is not welcomed again on another.
 *
 * A reader treats a missing or invalid content as `{}`; a space is seen where `spaces` has its key. A writer adds its keys
 * and keeps every other one, in `spaces` and beside it. Nothing is ever removed: leaving a space keeps it seen.
 */
object LatticeWelcomeSeenContent {
    /** The type of the global account data event. */
    const val EVENT_TYPE = "io.lattice.welcome_seen"

    private const val SPACES = "spaces"

    /** The IDs of the spaces whose welcome screen [contentJson] says was seen. */
    fun seenSpaceIds(contentJson: String?): Set<String> = spacesOf(parseObject(contentJson)).keys

    /**
     * [contentJson] with the spaces of [seenAt] (space ID to the time it was seen) added to `spaces`, keeping every other
     * key: a space that is there already keeps its time. A missing or invalid content is `{}`, an invalid `spaces` an empty
     * one.
     */
    fun withSeen(contentJson: String?, seenAt: Map<String, Long>): String {
        val content = parseObject(contentJson) ?: JsonObject(emptyMap())
        val spaces = spacesOf(content)
        val added = seenAt.filterKeys { it !in spaces }.mapValues { (_, time) -> JsonPrimitive(time) }
        return JsonObject(content + (SPACES to JsonObject(spaces + added))).toString()
    }

    private fun spacesOf(content: JsonObject?): JsonObject = content?.get(SPACES) as? JsonObject ?: JsonObject(emptyMap())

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
