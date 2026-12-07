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
import io.element.android.libraries.matrix.api.roles.LatticeRole
import io.element.android.libraries.matrix.api.roles.LatticeRoles
import io.element.android.libraries.matrix.api.roles.LatticeRolesParser
import io.element.android.libraries.matrix.api.roles.LatticeRolesResolution
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Lattice: the roles that apply to a room, read from the homeserver and kept per space.
 *
 * Sliding sync does not bring `io.lattice.roles` or `io.lattice.member_roles` (its state types are a fixed list the app
 * cannot add to), so they are asked of the homeserver ([MatrixClient.roomStateReader]):
 * - whether a room has roles: its `io.lattice.roles` event alone (`GET …/state/io.lattice.roles/`), for the room and then
 *   its parent spaces, in the order of [LatticeRolesResolution];
 * - the assignments: the whole state of the room the roles were found in, once (`GET …/state`), of which only the two
 *   types are kept.
 *
 * Answers are kept for [CACHE_TTL] by the room they came from, so the rooms of one space share one fetch of its state,
 * and the timeline, the member list and a profile opened together cost one round of requests. A room is read again when
 * its timeline, member list or a profile is opened, every [REFRESH_INTERVAL] while one is, and at once when the sync
 * brings a change of either type, or of the room's parents, to the local store, or when this app changes them
 * ([invalidate]). A request that fails keeps what was known. Nothing is asked before a room is opened: the room list is
 * not touched.
 */
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultLatticeRolesSource(
    private val client: MatrixClient,
    private val timeSource: TimeSource,
) : LatticeRolesSource {
    private class Cached<T>(val value: T, val at: TimeMark)

    /** Each room's own roles (from its roles event alone; empty for none), by room. */
    private val rolesCache = ConcurrentHashMap<RoomId, Cached<List<LatticeRole>>>()

    /** The roles and assignments of a room that has roles, from its state, by that room: one per space. */
    private val stateCache = ConcurrentHashMap<RoomId, Cached<LatticeRoles>>()

    /** What applied to each room last time, shown at once when it is opened again. */
    private val resolvedCache = ConcurrentHashMap<RoomId, LatticeRoles>()

    private val locks = ConcurrentHashMap<RoomId, Mutex>()

    /** The rooms whose roles this app changed, for the flows being collected to read them again. */
    private val invalidations = MutableSharedFlow<RoomId>(extraBufferCapacity = INVALIDATIONS_BUFFER, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override fun invalidate(roomId: RoomId) {
        rolesCache.remove(roomId)
        stateCache.remove(roomId)
        invalidations.tryEmit(roomId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun rolesFlow(roomId: RoomId): Flow<LatticeRoles> = channelFlow {
        resolvedCache[roomId]?.let { send(it) }
        val changed = Channel<Unit>(Channel.CONFLATED)
        // A change the sync brought is read again from the server; after an invalidation the caches are empty already
        val forceNext = AtomicBoolean(false)
        val source = MutableStateFlow<RoomId?>(null)
        launch {
            source
                .flatMapLatest { sourceId -> localChanges(roomId, sourceId) }
                .collect {
                    forceNext.set(true)
                    changed.trySend(Unit)
                }
        }
        launch { invalidations.collect { changed.trySend(Unit) } }
        var force = false
        while (true) {
            val roles = resolve(roomId, force)
            source.value = roles.sourceRoomId
            send(roles)
            withTimeoutOrNull(REFRESH_INTERVAL) { changed.receive() }
            force = forceNext.getAndSet(false)
        }
    }.distinctUntilChanged()

    /**
     * Changes the sync brought to the local store: the room's own roles, its assignments and its parents, and those of the
     * room the roles come from. The first value of each, what the store holds when it is asked, is no change.
     */
    private fun localChanges(roomId: RoomId, sourceId: RoomId?): Flow<Any> {
        val reader = client.roomStateReader
        val watched = buildList {
            add(roomId to LatticeRolesParser.ROLES_EVENT_TYPE)
            add(roomId to LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE)
            add(roomId to LatticeRolesResolution.SPACE_PARENT_EVENT_TYPE)
            if (sourceId != null && sourceId != roomId) {
                add(sourceId to LatticeRolesParser.ROLES_EVENT_TYPE)
                add(sourceId to LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE)
            }
        }
        return merge(*watched.map { (id, type) -> reader.localStateEventsFlow(id, type).distinctUntilChanged().drop(1) }.toTypedArray())
    }

    private suspend fun resolve(roomId: RoomId, force: Boolean): LatticeRoles = locks.getOrPut(roomId) { Mutex() }.withLock {
        runCatchingExceptions {
            val parents = parentsOf(roomId)
            val sourceId = LatticeRolesResolution.resolveSource(
                roomId = roomId,
                canonicalParentIds = parents.canonical,
                joinedParentIds = parents.joined,
                hasRoles = { candidate -> ownRoles(candidate, force).isNotEmpty() },
            )
            sourceId?.let { stateOf(it, force) } ?: LatticeRoles.NONE
        }
            .onSuccess { resolvedCache[roomId] = it }
            .getOrElse {
                Timber.w(it, "Roles: could not read the roles of $roomId, keeping what was known")
                resolvedCache[roomId] ?: LatticeRoles.NONE
            }
    }

    private class Parents(val canonical: List<RoomId>, val joined: List<RoomId>)

    /**
     * The room's joined parent spaces, from its own `m.space.parent` events and the `m.space.child` events of the joined
     * spaces the SDK's space graph gives as its parents, all of which the sync brings; and of those, the canonical ones.
     * As on the desktop, a link counts only with a `via` that is not empty, which the SDK's graph does not check.
     */
    private suspend fun parentsOf(roomId: RoomId): Parents {
        val spaceParents = LatticeRolesResolution.spaceParents(
            roomId = roomId,
            events = client.roomStateReader.localStateEvents(roomId, LatticeRolesResolution.SPACE_PARENT_EVENT_TYPE),
        )
        val graphParents = client.spaceService.joinedParents(roomId)
            .onFailure { Timber.w(it, "Roles: could not read the parent spaces of $roomId") }
            .getOrNull()
            .orEmpty()
            .map { it.roomId }
            .filter { it != roomId }
            .toSet()
        val childOf = graphParents.filter { parentId ->
            LatticeRolesResolution.isChildLink(
                childId = roomId,
                events = client.roomStateReader.localStateEvents(parentId, LatticeRolesResolution.SPACE_CHILD_EVENT_TYPE),
            )
        }
        val joinedSpaces = (childOf + spaceParents.keys.filter { it in graphParents || isJoinedSpace(it) }).toSet()
        return Parents(
            canonical = LatticeRolesResolution.canonicalParents(spaceParents) { it in joinedSpaces },
            joined = joinedSpaces.toList(),
        )
    }

    private suspend fun isJoinedSpace(roomId: RoomId): Boolean {
        val info = client.getRoomInfo(roomId).getOrNull() ?: return false
        return info.isSpace && info.currentUserMembership == CurrentUserMembership.JOINED
    }

    /** [roomId]'s own valid roles, from the homeserver unless known for less than [CACHE_TTL] (and not [force]d). */
    private suspend fun ownRoles(roomId: RoomId, force: Boolean): List<LatticeRole> {
        rolesCache[roomId]?.takeIf { !force && it.at.elapsedNow() < CACHE_TTL }?.let { return it.value }
        val content = client.roomStateReader
            .fetchStateEvent(roomId, LatticeRolesParser.ROLES_EVENT_TYPE, LatticeRolesParser.ROLES_STATE_KEY)
            .getOrThrow()
        val roles = LatticeRolesParser.parseRoles(content)
        rolesCache[roomId] = Cached(roles, timeSource.markNow())
        return roles
    }

    /** The roles and assignments of [roomId], a room with roles, from its state unless known for less than [CACHE_TTL]. */
    private suspend fun stateOf(roomId: RoomId, force: Boolean): LatticeRoles {
        stateCache[roomId]?.takeIf { !force && it.at.elapsedNow() < CACHE_TTL }?.let { return it.value }
        val events = client.roomStateReader
            .fetchStateEvents(roomId, setOf(LatticeRolesParser.ROLES_EVENT_TYPE, LatticeRolesParser.MEMBER_ROLES_EVENT_TYPE))
            .getOrThrow()
        val roles = LatticeRolesParser.parseRoomState(roomId, events)
        val now = timeSource.markNow()
        stateCache[roomId] = Cached(roles, now)
        rolesCache[roomId] = Cached(roles.roles, now)
        return roles
    }

    companion object {
        /** How long an answer of the homeserver is used before it is asked again. */
        val CACHE_TTL: Duration = 30.seconds

        /** How often the roles of an open room are read again. */
        val REFRESH_INTERVAL: Duration = 2.minutes

        private const val INVALIDATIONS_BUFFER = 16
    }
}
