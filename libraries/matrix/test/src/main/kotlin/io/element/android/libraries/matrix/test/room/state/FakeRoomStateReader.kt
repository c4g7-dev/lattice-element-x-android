/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.room.state

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.api.room.state.RoomStateReader
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A [RoomStateReader] over made-up state: by default a server where no room has any of the asked state, and a local store
 * that holds nothing. [remoteState] is what the homeserver answers, [localState] what the sync stored, both by room.
 */
class FakeRoomStateReader(
    remoteState: Map<RoomId, List<RawStateEvent>> = emptyMap(),
    localState: Map<RoomId, List<RawStateEvent>> = emptyMap(),
    private val fetchFailure: (RoomId) -> Throwable? = { null },
    private val sendFailure: (RoomId, RawStateEvent) -> Throwable? = { _, _ -> null },
) : RoomStateReader {
    private val remote = MutableStateFlow(remoteState)
    private val local = MutableStateFlow(localState)

    /** The requests made, in order: `"<room id> <type>/<state key>"` for one event, `"<room id> state"` for the whole state. */
    val requests = mutableListOf<String>()

    /** The state events sent, in order, as [RawStateEvent]s of the room they were sent to. */
    val sentEvents = mutableListOf<Pair<RoomId, RawStateEvent>>()

    fun setRemoteState(roomId: RoomId, events: List<RawStateEvent>) {
        remote.value += roomId to events
    }

    fun setLocalState(roomId: RoomId, events: List<RawStateEvent>) {
        local.value += roomId to events
    }

    /** Adds [events] to what the sync stored for [roomId], keeping what it holds. */
    fun addLocalState(roomId: RoomId, events: List<RawStateEvent>) {
        local.value += roomId to local.value[roomId].orEmpty() + events
    }

    override suspend fun fetchStateEvent(roomId: RoomId, eventType: String, stateKey: String): Result<String?> {
        requests += "$roomId $eventType/$stateKey"
        fetchFailure(roomId)?.let { return Result.failure(it) }
        val event = remote.value[roomId].orEmpty().firstOrNull { it.type == eventType && it.stateKey == stateKey }
        return Result.success(event?.contentJson)
    }

    override suspend fun fetchStateEvents(roomId: RoomId, eventTypes: Set<String>): Result<List<RawStateEvent>> {
        requests += "$roomId state"
        fetchFailure(roomId)?.let { return Result.failure(it) }
        return Result.success(remote.value[roomId].orEmpty().filter { it.type in eventTypes })
    }

    override suspend fun localStateEvents(roomId: RoomId, eventType: String): List<RawStateEvent> {
        return local.value[roomId].orEmpty().filter { it.type == eventType }
    }

    override fun localStateEventsFlow(roomId: RoomId, eventType: String): Flow<List<RawStateEvent>> {
        return local.map { state -> state[roomId].orEmpty().filter { it.type == eventType } }.distinctUntilChanged()
    }

    /** Records the event and, unless [sendFailure] fails it, puts it in the server's state in place of the one it replaces. */
    override suspend fun sendStateEvent(roomId: RoomId, eventType: String, stateKey: String, contentJson: String): Result<Unit> {
        val event = RawStateEvent(type = eventType, stateKey = stateKey, contentJson = contentJson)
        sendFailure(roomId, event)?.let { return Result.failure(it) }
        sentEvents += roomId to event
        val others = remote.value[roomId].orEmpty().filterNot { it.type == eventType && it.stateKey == stateKey }
        remote.value += roomId to others + event
        return Result.success(Unit)
    }
}
