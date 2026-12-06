/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.welcome

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.api.welcome.LatticeWelcome
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeParser
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeParser.SPACE_CHILD_EVENT_TYPE

/**
 * Lattice: a space's welcome screen, read as the roles are ([MatrixClient.roomStateReader]): sliding sync does not bring
 * `io.lattice.welcome` (its state types are a fixed list the app cannot add to), so it is asked of the homeserver
 * (`GET …/state/io.lattice.welcome/`) each time the space is opened.
 *
 * The space's links to the channels' rooms, its `m.space.child` events, come with the sync: they are read from the local
 * store, and only a room the store has no link for is asked of the homeserver (`GET …/state/m.space.child/<room ID>`),
 * five at most.
 */
@ContributesBinding(SessionScope::class)
class DefaultLatticeWelcomeSource(
    private val client: MatrixClient,
) : LatticeWelcomeSource {
    override suspend fun welcome(spaceId: RoomId): Result<LatticeWelcome?> = runCatchingExceptions {
        val content = client.roomStateReader
            .fetchStateEvent(spaceId, LatticeWelcomeParser.WELCOME_EVENT_TYPE, LatticeWelcomeParser.WELCOME_STATE_KEY)
            .getOrThrow()
        val welcome = LatticeWelcomeParser.parse(content) ?: return@runCatchingExceptions null
        welcome
            .withChildLinks(childLinks(spaceId, welcome.channels.map { it.roomId }))
            .takeIf { it.hasSomethingToShow }
    }

    /** [spaceId]'s links to [roomIds] that stand, with their `via`: from the local store, else from the homeserver. */
    private suspend fun childLinks(spaceId: RoomId, roomIds: List<RoomId>): Map<RoomId, List<String>> {
        if (roomIds.isEmpty()) return emptyMap()
        val reader = client.roomStateReader
        val local = reader.localStateEvents(spaceId, SPACE_CHILD_EVENT_TYPE)
        val stored = local.mapTo(HashSet()) { it.stateKey }
        val fetched = roomIds
            .filter { it.value !in stored }
            .mapNotNull { roomId ->
                reader.fetchStateEvent(spaceId, SPACE_CHILD_EVENT_TYPE, roomId.value)
                    .getOrThrow()
                    ?.let { content -> RawStateEvent(type = SPACE_CHILD_EVENT_TYPE, stateKey = roomId.value, contentJson = content) }
            }
        return LatticeWelcomeParser.childLinks(local + fetched)
    }
}
