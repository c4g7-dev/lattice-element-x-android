/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.room.state

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: a state event as JSON, whatever its type.
 *
 * @property type the event's type, e.g. `io.lattice.roles`.
 * @property stateKey the event's state key.
 * @property contentJson the event's content, a JSON object.
 */
data class RawStateEvent(
    val type: String,
    val stateKey: String,
    val contentJson: String,
)

/**
 * Lattice: room state of any type, including the types the sync does not bring.
 *
 * Sliding sync asks the server for a fixed list of state types (the SDK's `required_state`), and the app cannot add to
 * it, so the local store holds a custom state type only where an event of it came in a room's timeline. The `fetch`
 * functions ask the homeserver instead, with the session's access token; the `local` ones read what the sync stored.
 */
interface RoomStateReader {
    /**
     * The content of [roomId]'s state event of [eventType] and [stateKey] as the homeserver has it now, or null where the
     * room has no such event (the server answers 404). A failure for any other answer, or when the server cannot be reached.
     */
    suspend fun fetchStateEvent(roomId: RoomId, eventType: String, stateKey: String): Result<String?>

    /**
     * [roomId]'s current state events of the types [eventTypes] as the homeserver has them now (from the room's whole state,
     * of which only these types are kept).
     */
    suspend fun fetchStateEvents(roomId: RoomId, eventTypes: Set<String>): Result<List<RawStateEvent>>

    /** [roomId]'s state events of [eventType] that the local store holds: only those the sync brought. Empty for an unknown room. */
    suspend fun localStateEvents(roomId: RoomId, eventType: String): List<RawStateEvent>

    /**
     * [roomId]'s state events of [eventType] in the local store: at once, then again after every sync that changes them.
     * Nothing for an unknown room.
     */
    fun localStateEventsFlow(roomId: RoomId, eventType: String): Flow<List<RawStateEvent>>

    /**
     * Sends a state event of any type, [contentJson] a JSON object, to [roomId] with [stateKey], through the SDK, and returns
     * once the homeserver has it. Whether the user may is for the room's power levels: the homeserver refuses it otherwise.
     */
    suspend fun sendStateEvent(roomId: RoomId, eventType: String, stateKey: String, contentJson: String): Result<Unit>
}
