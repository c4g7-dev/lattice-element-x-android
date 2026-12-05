/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.api.room.isVoiceChannel
import io.element.android.libraries.matrix.impl.fixtures.factories.aRustRoomInfo
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.roomlist.RoomSummaryFactory
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.matrix.rustcomponents.sdk.LatestEventValue
import org.matrix.rustcomponents.sdk.RoomStateEvent
import uniffi.ruma_events.StateEventType

class RoomTypeReaderTest {
    @After
    fun tearDown() = RoomTypeReader.clear()

    @Test
    fun `the type of the creation content decides the room type`() {
        assertThat(RoomTypeReader.parseCreateContent("""{"type":"org.matrix.msc3417.call","room_version":"10"}"""))
            .isEqualTo(RoomType.Other(RoomType.CALL))
        assertThat(RoomTypeReader.parseCreateContent("""{"type":"m.space"}""")).isEqualTo(RoomType.Space)
        assertThat(RoomTypeReader.parseCreateContent("""{"room_version":"10"}""")).isEqualTo(RoomType.Room)
        assertThat(RoomTypeReader.parseCreateContent("""{"type":null}""")).isEqualTo(RoomType.Room)
        assertThat(RoomTypeReader.parseCreateContent("not json")).isEqualTo(RoomType.Room)
    }

    @Test
    fun `call rooms and Element video rooms are voice channels, nothing else is`() {
        assertThat(RoomType.Other(RoomType.CALL).isVoiceChannel).isTrue()
        assertThat(RoomType.Other(RoomType.ELEMENT_VIDEO).isVoiceChannel).isTrue()
        assertThat(RoomType.Other("com.example.board").isVoiceChannel).isFalse()
        assertThat(RoomType.Room.isVoiceChannel).isFalse()
        assertThat(RoomType.Space.isVoiceChannel).isFalse()
    }

    @Test
    fun `a type once read is kept, one not known yet is read again`() = runTest {
        var reads = 0
        var content: String? = null
        val room = FakeFfiRoom(
            stateEventsLambda = { type ->
                reads++
                assertThat(type).isEqualTo(StateEventType.RoomCreate)
                listOfNotNull(content?.let(::aCreateEvent))
            },
        )
        assertThat(RoomTypeReader.read(room)).isNull()
        content = """{"type":"org.matrix.msc3417.call"}"""
        assertThat(RoomTypeReader.read(room)).isEqualTo(RoomType.Other(RoomType.CALL))
        assertThat(RoomTypeReader.read(room)).isEqualTo(RoomType.Other(RoomType.CALL))
        assertThat(reads).isEqualTo(2)
    }

    @Test
    fun `the room list's summary carries the room type, a space without reading its creation event`() = runTest {
        val factory = RoomSummaryFactory()
        val call = FakeFfiRoom(
            roomId = A_ROOM_ID,
            latestEventLambda = { LatestEventValue.None },
            stateEventsLambda = { listOf(aCreateEvent("""{"type":"org.matrix.msc3417.call"}""")) },
        )
        val space = FakeFfiRoom(
            roomId = A_ROOM_ID_2,
            roomInfo = aRustRoomInfo(id = A_ROOM_ID_2.value, isSpace = true),
            latestEventLambda = { LatestEventValue.None },
            stateEventsLambda = { error("A space's type is in its room info") },
        )
        val callSummary = factory.create(call)
        assertThat(callSummary.roomType).isEqualTo(RoomType.Other(RoomType.CALL))
        assertThat(callSummary.isVoiceChannel).isTrue()
        assertThat(factory.create(space).roomType).isEqualTo(RoomType.Space)
    }

    private fun aCreateEvent(content: String) = RoomStateEvent(
        eventType = StateEventType.RoomCreate,
        stateKey = "",
        sender = "@alice:example.org",
        contentJson = content,
        eventId = "\$create",
        timestamp = 1_000uL,
    )
}
