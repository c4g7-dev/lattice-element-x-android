/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.welcome

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeSeenContent
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Lattice: [LatticeWelcomeSeen] on the account data, read from what the sync stored and written to the homeserver.
 *
 * - The first start: whether the spaces joined before were marked is kept on this device, per account. Until they are,
 *   no welcome screen is shown. They are marked once the first sync of the session is done, so that the sync has
 *   brought every joined space, and a failed write is tried again twice, half a minute apart; failing that, at the next
 *   start.
 * - A write waits for the first sync of the session, so that the account data it adds to is the homeserver's, and adds
 *   everything this device marked since it started: a write that the sync has not brought back yet is never undone by
 *   the next one, and a space marked here counts as seen at once.
 */
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultLatticeWelcomeSeen(
    private val client: MatrixClient,
    private val clock: SystemClock,
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
) : LatticeWelcomeSeen {
    private val store = preferenceDataStoreFactory.create(STORE_NAME)
    private val joinedSpacesMarkedKey = booleanPreferencesKey("joined_spaces_marked_${client.sessionId.value}")
    private val startLock = Mutex()
    private val writeLock = Mutex()

    /** The spaces marked as seen on this device since the session started, with when. */
    private val markedHere = ConcurrentHashMap<String, Long>()

    override suspend fun markJoinedSpacesOnFirstStart() = startLock.withLock {
        if (areJoinedSpacesMarked()) return@withLock
        awaitFirstSync()
        val now = clock.epochMillis()
        val spaceIds = joinedSpaceIds().getOrElse {
            Timber.w(it, "Welcome: could not list the joined spaces, trying at the next start")
            return@withLock
        }
        repeat(MAX_ATTEMPTS) { attempt ->
            if (attempt > 0) delay(RETRY_DELAY)
            write(spaceIds.associateWith { now })
                .onSuccess {
                    store.edit { it[joinedSpacesMarkedKey] = true }
                    Timber.i("Welcome: marked the ${spaceIds.size} spaces joined before as seen")
                    return@withLock
                }
                .onFailure { Timber.w(it, "Welcome: could not mark the spaces joined before as seen") }
        }
    }

    override suspend fun shouldShow(spaceId: RoomId): Boolean {
        if (!areJoinedSpacesMarked()) return false
        if (markedHere.containsKey(spaceId.value)) return false
        val stored = client.getAccountData(LatticeWelcomeSeenContent.EVENT_TYPE).getOrElse {
            Timber.w(it, "Welcome: could not read the welcome screens seen")
            return false
        }
        return spaceId.value !in LatticeWelcomeSeenContent.seenSpaceIds(stored)
    }

    override suspend fun markSeen(spaceId: RoomId) {
        write(mapOf(spaceId.value to clock.epochMillis()))
            .onFailure { Timber.w(it, "Welcome: could not mark the welcome screen of $spaceId as seen") }
    }

    private suspend fun write(seenAt: Map<String, Long>): Result<Unit> {
        seenAt.forEach { (spaceId, time) -> markedHere.putIfAbsent(spaceId, time) }
        return writeLock.withLock {
            awaitFirstSync()
            runCatchingExceptions {
                val stored = client.getAccountData(LatticeWelcomeSeenContent.EVENT_TYPE).getOrThrow()
                val marked = markedHere.toMap()
                if (!LatticeWelcomeSeenContent.seenSpaceIds(stored).containsAll(marked.keys)) {
                    client.setAccountData(LatticeWelcomeSeenContent.EVENT_TYPE, LatticeWelcomeSeenContent.withSeen(stored, marked)).getOrThrow()
                }
            }
        }
    }

    private suspend fun areJoinedSpacesMarked(): Boolean = store.data.first()[joinedSpacesMarkedKey] == true

    private suspend fun awaitFirstSync() {
        client.roomListService.state.first { it == RoomListService.State.Running }
    }

    private suspend fun joinedSpaceIds(): Result<List<String>> = runCatchingExceptions {
        client.getJoinedRoomIds().getOrThrow()
            .filter { roomId -> client.getRoomInfo(roomId).getOrNull()?.isSpace == true }
            .map { it.value }
    }

    companion object {
        private const val STORE_NAME = "lattice_welcome"
        private const val MAX_ATTEMPTS = 3
        private val RETRY_DELAY: Duration = 30.seconds
    }
}
