/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.room.RoomType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.matrix.rustcomponents.sdk.Room
import timber.log.Timber
import uniffi.ruma_events.StateEventType
import java.util.concurrent.ConcurrentHashMap

/**
 * Lattice: the type of a joined room, which the SDK's room info does not carry (only whether it is a space). It is
 * read from the room's `m.room.create` event in the local store: the room list asks the sync for that event in every
 * room, as the SDK needs it itself.
 *
 * A room's creation event never changes, so a type once read is kept for the life of the process, by room id. A room
 * whose creation event is not in the store yet is an ordinary room until it is, and is read again next time.
 */
internal object RoomTypeReader {
    private val cache = ConcurrentHashMap<String, RoomType>()

    /** The type of [room], or null while its creation event is not known. Never throws. */
    suspend fun read(room: Room): RoomType? {
        val roomId = room.id()
        cache[roomId]?.let { return it }
        return runCatchingExceptions {
            room.stateEvents(StateEventType.RoomCreate).firstOrNull()?.contentJson
        }
            .onFailure { Timber.w(it, "Could not read the creation event of $roomId") }
            .getOrNull()
            ?.let(::parseCreateContent)
            ?.also { cache[roomId] = it }
    }

    /** The type of a room from the JSON content of its creation event; an ordinary room if it cannot be read. */
    fun parseCreateContent(contentJson: String): RoomType {
        val type = runCatchingExceptions {
            Json.parseToJsonElement(contentJson).jsonObject["type"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return RoomType.fromCreateType(type)
    }

    /** For tests: forget what was read. */
    fun clear() = cache.clear()
}
