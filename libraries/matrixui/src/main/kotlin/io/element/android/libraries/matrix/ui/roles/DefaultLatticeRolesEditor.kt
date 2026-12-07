/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.roles.LatticeRole
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser
import io.element.android.libraries.matrix.api.roles.LatticeRolesPermissions
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution
import io.element.android.libraries.matrix.api.roles.LatticeRolesWriter
import io.element.android.libraries.matrix.api.roles.latticeRolesPermissions
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsFlow
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Lattice: [LatticeRolesEditor] on the homeserver. The roles are read as [DefaultLatticeRolesSource] reads them (the sync
 * does not bring them), and sent through the SDK ([io.element.android.libraries.matrix.api.room.state.RoomStateReader.sendStateEvent]).
 * What was read is used again for [CACHE_TTL] by a screen that opens, so that the Roles screens opened one after the other
 * share a read of the room's state; a change sent from here, or one the sync brings, is always read again.
 */
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultLatticeRolesEditor(
    private val client: MatrixClient,
    private val rolesSource: LatticeRolesSource,
    private val timeSource: TimeSource,
) : LatticeRolesEditor {
    private class Cached(val roles: LatticeRoles, val at: TimeMark)

    /** The rooms whose roles were changed from here, for the flows being collected to read them again. */
    private val written = MutableSharedFlow<RoomId>(extraBufferCapacity = WRITTEN_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** What was last read of each room. */
    private val cache = ConcurrentHashMap<RoomId, Cached>()

    override fun ownRolesFlow(roomId: RoomId): Flow<Result<LatticeRoles>> = channelFlow {
        val wake = Channel<Unit>(Channel.CONFLATED)
        launch {
            merge(written.filter { it == roomId }, localChanges(roomId)).collect { wake.trySend(Unit) }
        }
        var opening = true
        while (true) {
            val cached = cache[roomId]?.takeIf { opening && it.at.elapsedNow() < CACHE_TTL }
            val result = cached?.let { Result.success(it.roles) } ?: fetch(roomId)
            opening = false
            send(result)
            withTimeoutOrNull(if (result.isSuccess) REFRESH_INTERVAL else RETRY_INTERVAL) { wake.receive() }
        }
    }.distinctUntilChanged()

    override fun permissionsFlow(roomId: RoomId): Flow<LatticeRolesPermissions> = flow {
        val room = client.getRoom(roomId)
        if (room == null) {
            emit(LatticeRolesPermissions.NONE)
            return@flow
        }
        room.use {
            emitAll(it.permissionsFlow(LatticeRolesPermissions.NONE) { perms -> perms.latticeRolesPermissions() })
        }
    }.distinctUntilChanged()

    override suspend fun hasRolesOfItsOwn(roomId: RoomId): Boolean {
        if (client.getRoomInfo(roomId).getOrNull()?.isSpace == true) return true
        if (!belongsToSpace(roomId)) return true
        return client.roomStateReader
            .fetchStateEvent(roomId, LatticeRolesParser.ROLES_EVENT_TYPE, LatticeRolesParser.ROLES_STATE_KEY)
            .map { LatticeRolesParser.parseRoles(it).isNotEmpty() }
            .onFailure { Timber.w(it, "Roles: could not tell whether $roomId has roles of its own") }
            .getOrDefault(false)
    }

    override suspend fun changeRoles(roomId: RoomId, change: (List<LatticeRole>) -> List<LatticeRole>): Result<Unit> = runCatchingExceptions {
        val reader = client.roomStateReader
        // Read at the last moment, so that what somebody else changed meanwhile is kept
        val previous = reader.fetchStateEvent(roomId, LatticeRolesParser.ROLES_EVENT_TYPE, LatticeRolesParser.ROLES_STATE_KEY).getOrThrow()
        val roles = change(LatticeRolesParser.parseRoles(previous))
        reader.sendStateEvent(
            roomId = roomId,
            eventType = LatticeRolesParser.ROLES_EVENT_TYPE,
            stateKey = LatticeRolesParser.ROLES_STATE_KEY,
            contentJson = LatticeRolesWriter.rolesContent(previous, roles),
        ).getOrThrow()
    }
        .onSuccess { onWritten(roomId) }
        .onFailure { Timber.w(it, "Roles: could not change the roles of $roomId") }

    override suspend fun setMemberRole(roomId: RoomId, userId: UserId, roleId: String, assigned: Boolean): Result<Unit> = runCatchingExceptions {
        val reader = client.roomStateReader
        val stateKey = LatticeRolesParser.memberRolesStateKey(userId)
        val previous = reader.fetchStateEvent(roomId, LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE, stateKey).getOrThrow()
        reader.sendStateEvent(
            roomId = roomId,
            eventType = LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE,
            stateKey = stateKey,
            contentJson = LatticeRolesWriter.memberRolesContent(previous, roleId, assigned),
        ).getOrThrow()
    }
        .onSuccess { onWritten(roomId) }
        .onFailure { Timber.w(it, "Roles: could not change the role $roleId of $userId in $roomId") }

    private fun onWritten(roomId: RoomId) {
        cache.remove(roomId)
        written.tryEmit(roomId)
        rolesSource.invalidate(roomId)
    }

    private suspend fun fetch(roomId: RoomId): Result<LatticeRoles> = client.roomStateReader
        .fetchStateEvents(roomId, setOf(LatticeRolesParser.ROLES_EVENT_TYPE, LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE))
        .map { LatticeRolesParser.parseRoomState(roomId, it) }
        .onSuccess { cache[roomId] = Cached(it, timeSource.markNow()) }
        .onFailure { Timber.w(it, "Roles: could not read the roles of $roomId") }

    /** Changes of either event the sync brought to the local store; the first value of each is no change. */
    private fun localChanges(roomId: RoomId): Flow<Any> {
        val reader = client.roomStateReader
        return merge(
            reader.localStateEventsFlow(roomId, LatticeRolesParser.ROLES_EVENT_TYPE).distinctUntilChanged().drop(1),
            reader.localStateEventsFlow(roomId, LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE).distinctUntilChanged().drop(1),
        )
    }

    /**
     * Whether [roomId] belongs to a space, as the desktop has it: it names a parent in an `m.space.parent`, or one of the
     * joined spaces lists it in an `m.space.child`.
     */
    private suspend fun belongsToSpace(roomId: RoomId): Boolean {
        val reader = client.roomStateReader
        val namedParents = LatticeRolesResolution.spaceParents(
            roomId = roomId,
            events = reader.localStateEvents(roomId, LatticeRolesResolution.SPACE_PARENT_EVENT_TYPE),
        )
        if (namedParents.isNotEmpty()) return true
        return client.spaceService.joinedParents(roomId).getOrNull().orEmpty()
            .map { it.roomId }
            .filter { it != roomId }
            .any { parentId ->
                LatticeRolesResolution.isChildLink(roomId, reader.localStateEvents(parentId, LatticeRolesResolution.SPACE_CHILD_EVENT_TYPE))
            }
    }

    companion object {
        /** How long what was read is used by a screen that opens. */
        val CACHE_TTL: Duration = 30.seconds

        /** How often the roles being edited are read again, when nothing else says they changed. */
        val REFRESH_INTERVAL: Duration = 2.minutes

        /** How long a read that failed waits before it is tried again. */
        val RETRY_INTERVAL: Duration = 15.seconds

        private const val WRITTEN_BUFFER = 16
    }
}
