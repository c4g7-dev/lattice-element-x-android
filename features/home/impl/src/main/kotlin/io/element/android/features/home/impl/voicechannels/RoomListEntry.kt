/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.voicechannels

import androidx.compose.runtime.Immutable
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** Lattice: what the room list shows, in order: its rooms, and inside a space the titles of its sections. */
@Immutable
sealed interface RoomListEntry {
    data class Header(val kind: ChannelKind) : RoomListEntry

    /** [index]: the room's place in the room list's own order, which the visible range is given in. */
    data class Room(val summary: RoomListRoomSummary, val index: Int) : RoomListEntry
}

/**
 * The entries of the room list: its rooms in its order, or with [showSections], as on the desktop, Text channels first
 * then Voice channels, each in the room list's order and each under its title, a title only over rooms.
 */
fun roomListEntries(summaries: List<RoomListRoomSummary>, showSections: Boolean): ImmutableList<RoomListEntry> {
    if (!showSections) {
        return summaries.mapIndexed { index, summary -> RoomListEntry.Room(summary, index) }.toImmutableList()
    }
    val (voiceChannels, textChannels) = summaries.withIndex().partition { it.value.isVoiceChannel }
    return buildList {
        if (textChannels.isNotEmpty()) {
            add(RoomListEntry.Header(ChannelKind.Text))
            textChannels.forEach { add(RoomListEntry.Room(it.value, it.index)) }
        }
        if (voiceChannels.isNotEmpty()) {
            add(RoomListEntry.Header(ChannelKind.Voice))
            voiceChannels.forEach { add(RoomListEntry.Room(it.value, it.index)) }
        }
    }.toImmutableList()
}

/**
 * The range of rooms, in the room list's order, of the [visibleEntries] of [entries]; null when none is a room. When the
 * last entry is visible, the range goes to the last room, so that the room list loads its next rooms as it does when
 * scrolled to its end without sections.
 */
fun visibleRoomsRange(entries: List<RoomListEntry>, visibleEntries: IntRange): IntRange? {
    val indexes = visibleEntries.mapNotNull { (entries.getOrNull(it) as? RoomListEntry.Room)?.index }
    if (indexes.isEmpty()) return null
    val lastRoomIndex = entries.maxOfOrNull { (it as? RoomListEntry.Room)?.index ?: -1 } ?: -1
    val last = if (entries.lastIndex in visibleEntries) lastRoomIndex else indexes.max()
    return indexes.min()..last
}
