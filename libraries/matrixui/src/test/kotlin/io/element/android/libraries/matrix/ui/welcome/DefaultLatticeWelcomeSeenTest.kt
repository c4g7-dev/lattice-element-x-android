/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.matrix.ui.welcome

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeSeenContent
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test
import java.io.IOException

class DefaultLatticeWelcomeSeenTest {
    private val harbour = RoomId("!harbour:example.org")
    private val workshop = RoomId("!workshop:example.org")
    private val general = RoomId("!general:example.org")
    private val newSpace = RoomId("!new:example.org")

    /** The homeserver's account data, which the sync brings back to the local store at once. */
    private class AccountData(initial: Map<String, String> = emptyMap()) {
        val content = initial.toMutableMap()
        var writes = 0
        var failingWrites = 0

        fun get(type: String): Result<String?> = Result.success(content[type])

        fun set(type: String, json: String): Result<Unit> {
            writes++
            if (failingWrites > 0) {
                failingWrites--
                return Result.failure(IOException("offline"))
            }
            content[type] = json
            return Result.success(Unit)
        }

        val seen: Set<String> get() = LatticeWelcomeSeenContent.seenSpaceIds(content[LatticeWelcomeSeenContent.EVENT_TYPE])
    }

    /** The device's own store, kept across the starts of a test. */
    private class InMemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            return transform(state.value).also { state.value = it }
        }
    }

    private val devicePreferences = InMemoryPreferences()
    private val roomListService = FakeRoomListService()

    /**
     * A start of the app, with [joinedRooms] joined, of which [joinedSpaces] are spaces. The device's store and the
     * account data are the same from one start to the next.
     */
    private fun TestScope.start(
        accountData: AccountData,
        joinedRooms: Set<RoomId> = setOf(harbour, workshop, general),
        joinedSpaces: Set<RoomId> = setOf(harbour, workshop),
        clock: FakeSystemClock = FakeSystemClock(epochMillisResult = 1_764_950_000_000),
    ): DefaultLatticeWelcomeSeen {
        val client = FakeMatrixClient(
            roomListService = roomListService,
            getJoinedRoomIdsResult = { Result.success(joinedRooms) },
            getAccountDataLambda = accountData::get,
            setAccountDataLambda = accountData::set,
        ).apply {
            getRoomInfoLambda = { roomId -> Result.success(aRoomInfo(id = roomId, isSpace = roomId in joinedSpaces)) }
        }
        return DefaultLatticeWelcomeSeen(
            client = client,
            clock = clock,
            preferenceDataStoreFactory = object : PreferenceDataStoreFactory {
                override fun create(name: String): DataStore<Preferences> = devicePreferences
            },
        )
    }

    private suspend fun firstSyncDone() = roomListService.postState(RoomListService.State.Running)

    @Test
    fun `the first start marks the spaces joined before as seen, without showing anything`() = runTest {
        val accountData = AccountData()
        val seen = start(accountData)
        launch { seen.markJoinedSpacesOnFirstStart() }
        runCurrent()
        // Before the first sync, nothing is marked, and nothing is shown.
        assertThat(accountData.writes).isEqualTo(0)
        assertThat(seen.shouldShow(newSpace)).isFalse()

        firstSyncDone()
        advanceUntilIdle()
        assertThat(accountData.seen).containsExactly(harbour.value, workshop.value)
        assertThat(seen.shouldShow(harbour)).isFalse()
        assertThat(seen.shouldShow(workshop)).isFalse()
        // A space joined afterwards is shown.
        assertThat(seen.shouldShow(newSpace)).isTrue()
    }

    @Test
    fun `nothing is shown on a first start before the initial sync is complete`() = runTest {
        val seen = start(AccountData())
        assertThat(seen.shouldShow(newSpace)).isFalse()
    }

    @Test
    fun `the spaces are marked on the first start only`() = runTest {
        val accountData = AccountData()
        firstSyncDone()
        start(accountData).markJoinedSpacesOnFirstStart()
        assertThat(accountData.writes).isEqualTo(1)

        // The next start: the space joined meanwhile is not marked, and is shown.
        val next = start(accountData, joinedRooms = setOf(harbour, workshop, newSpace), joinedSpaces = setOf(harbour, workshop, newSpace))
        next.markJoinedSpacesOnFirstStart()
        assertThat(accountData.writes).isEqualTo(1)
        assertThat(next.shouldShow(newSpace)).isTrue()
    }

    @Test
    fun `a welcome screen is shown once`() = runTest {
        val accountData = AccountData()
        firstSyncDone()
        val seen = start(accountData, clock = FakeSystemClock(epochMillisResult = 1_764_950_123_000))
        seen.markJoinedSpacesOnFirstStart()
        assertThat(seen.shouldShow(newSpace)).isTrue()

        seen.markSeen(newSpace)
        assertThat(seen.shouldShow(newSpace)).isFalse()
        val spaces = Json.parseToJsonElement(accountData.content.getValue(LatticeWelcomeSeenContent.EVENT_TYPE)).jsonObject["spaces"]!!.jsonObject
        assertThat(spaces[newSpace.value]!!.jsonPrimitive.long).isEqualTo(1_764_950_123_000)
        // Nor at the next start, nor on another device of the account.
        assertThat(start(accountData).shouldShow(newSpace)).isFalse()
    }

    @Test
    fun `seen elsewhere is not shown here`() = runTest {
        val accountData = AccountData(mapOf(LatticeWelcomeSeenContent.EVENT_TYPE to """{"spaces": {"!new:example.org": 1764950000000}}"""))
        firstSyncDone()
        val seen = start(accountData)
        seen.markJoinedSpacesOnFirstStart()
        assertThat(seen.shouldShow(newSpace)).isFalse()
    }

    @Test
    fun `every other key is kept`() = runTest {
        val other = """{"spaces": {"!desktop:example.org": 1764940000000}, "note": {"by": "the desktop"}}"""
        val accountData = AccountData(mapOf(LatticeWelcomeSeenContent.EVENT_TYPE to other, "m.direct" to "{}"))
        firstSyncDone()
        val seen = start(accountData)
        seen.markJoinedSpacesOnFirstStart()
        seen.markSeen(newSpace)
        val content = Json.parseToJsonElement(accountData.content.getValue(LatticeWelcomeSeenContent.EVENT_TYPE)) as JsonObject
        assertThat(content["note"]).isEqualTo(Json.parseToJsonElement("""{"by": "the desktop"}"""))
        assertThat(accountData.seen).containsExactly("!desktop:example.org", harbour.value, workshop.value, newSpace.value)
        assertThat(accountData.content["m.direct"]).isEqualTo("{}")
    }

    @Test
    fun `a write the sync has not brought back yet is kept by the next one`() = runTest {
        // The local store still holds nothing: the homeserver's answer to the first write has not come back yet.
        val homeserver = AccountData()
        firstSyncDone()
        val client = FakeMatrixClient(
            roomListService = roomListService,
            getJoinedRoomIdsResult = { Result.success(setOf(harbour)) },
            getAccountDataLambda = { Result.success(null) },
            setAccountDataLambda = homeserver::set,
        ).apply { getRoomInfoLambda = { Result.success(aRoomInfo(id = it, isSpace = true)) } }
        val seen = DefaultLatticeWelcomeSeen(
            client = client,
            clock = FakeSystemClock(),
            preferenceDataStoreFactory = object : PreferenceDataStoreFactory {
                override fun create(name: String): DataStore<Preferences> = devicePreferences
            },
        )
        seen.markJoinedSpacesOnFirstStart()
        seen.markSeen(newSpace)
        assertThat(homeserver.writes).isEqualTo(2)
        assertThat(homeserver.seen).containsExactly(harbour.value, newSpace.value)
        assertThat(seen.shouldShow(newSpace)).isFalse()
    }

    @Test
    fun `leaving a space and joining it again does not show it again`() = runTest {
        val accountData = AccountData()
        firstSyncDone()
        val seen = start(accountData)
        seen.markJoinedSpacesOnFirstStart()
        seen.markSeen(newSpace)
        // Left, then joined again, at a later start: nothing was removed.
        val afterLeaving = start(accountData, joinedRooms = setOf(harbour), joinedSpaces = setOf(harbour))
        assertThat(accountData.seen).contains(newSpace.value)
        val joinedAgain = start(accountData, joinedRooms = setOf(harbour, newSpace), joinedSpaces = setOf(harbour, newSpace))
        assertThat(afterLeaving.shouldShow(newSpace)).isFalse()
        assertThat(joinedAgain.shouldShow(newSpace)).isFalse()
    }

    @Test
    fun `a failed first write is tried again`() = runTest {
        val accountData = AccountData().apply { failingWrites = 1 }
        firstSyncDone()
        start(accountData).markJoinedSpacesOnFirstStart()
        assertThat(accountData.writes).isEqualTo(2)
        assertThat(accountData.seen).containsExactly(harbour.value, workshop.value)
    }

    @Test
    fun `failing three times, the spaces are marked at the next start, and nothing is shown until then`() = runTest {
        val accountData = AccountData().apply { failingWrites = 3 }
        firstSyncDone()
        val seen = start(accountData)
        seen.markJoinedSpacesOnFirstStart()
        assertThat(accountData.writes).isEqualTo(3)
        assertThat(accountData.seen).isEmpty()
        assertThat(seen.shouldShow(newSpace)).isFalse()

        val next = start(accountData)
        next.markJoinedSpacesOnFirstStart()
        assertThat(accountData.seen).containsExactly(harbour.value, workshop.value)
        assertThat(next.shouldShow(newSpace)).isTrue()
    }
}
