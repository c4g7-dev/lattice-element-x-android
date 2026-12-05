/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.voicechannels

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import org.junit.Test

class RoomListEntriesTest {
    private val general = aRoomListRoomSummary(id = "!general:example.org", name = "general")
    private val lounge = aRoomListRoomSummary(id = "!lounge:example.org", name = "Lounge", isVoiceChannel = true)
    private val news = aRoomListRoomSummary(id = "!news:example.org", name = "news")
    private val games = aRoomListRoomSummary(id = "!games:example.org", name = "Games", isVoiceChannel = true)
    private val rooms = listOf(general, lounge, news, games)

    @Test
    fun `without sections, the rooms in the room list's order`() {
        assertThat(roomListEntries(rooms, showSections = false)).containsExactly(
            RoomListEntry.Room(general, 0),
            RoomListEntry.Room(lounge, 1),
            RoomListEntry.Room(news, 2),
            RoomListEntry.Room(games, 3),
        ).inOrder()
    }

    @Test
    fun `with sections, text channels then voice channels, each under its title, each in the room list's order`() {
        assertThat(roomListEntries(rooms, showSections = true)).containsExactly(
            RoomListEntry.Header(ChannelKind.Text),
            RoomListEntry.Room(general, 0),
            RoomListEntry.Room(news, 2),
            RoomListEntry.Header(ChannelKind.Voice),
            RoomListEntry.Room(lounge, 1),
            RoomListEntry.Room(games, 3),
        ).inOrder()
    }

    @Test
    fun `a title only over rooms`() {
        assertThat(roomListEntries(listOf(lounge, games), showSections = true)).containsExactly(
            RoomListEntry.Header(ChannelKind.Voice),
            RoomListEntry.Room(lounge, 0),
            RoomListEntry.Room(games, 1),
        ).inOrder()
        assertThat(roomListEntries(emptyList(), showSections = true)).isEmpty()
    }

    @Test
    fun `the visible range is given in the room list's order`() {
        // Text channels, general (0), news (2), last (4), Voice channels, Lounge (1), Games (3)
        val entries = roomListEntries(rooms + listOf(aRoomListRoomSummary(id = "!last:example.org")), showSections = true)
        // Text channels' title, general, news
        assertThat(visibleRoomsRange(entries, 0..2)).isEqualTo(0..2)
        // news, last, Voice channels' title, Lounge
        assertThat(visibleRoomsRange(entries, 2..5)).isEqualTo(1..4)
        // Only a title
        assertThat(visibleRoomsRange(entries, 0..0)).isNull()
        // The end of the list is visible: the range goes to the last room, for the next ones to be loaded.
        assertThat(visibleRoomsRange(entries, 6..7)).isEqualTo(3..4)
        assertThat(visibleRoomsRange(entries, 5..7)).isEqualTo(1..4)
    }
}
