/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import androidx.compose.runtime.Immutable
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: the categories of the channel list beside the rail, in the desktop's order, which are the sections of its
 * room list: Invites and Favourites at the top, the people, the text channels then the voice channels, and Low priority
 * at the bottom.
 */
enum class ChannelCategory {
    Invites,
    Favourites,
    People,
    TextChannels,
    VoiceChannels,
    LowPriority,
}

/** Lattice: what the channel list beside the rail shows, in order: each category's title, then its rooms unless folded. */
@Immutable
sealed interface ChannelListEntry {
    /** Stable across updates, for the list to keep its place. */
    val key: String

    /** [hasUnread]: one of its rooms has something new, which a folded category says with a dot. */
    data class Category(
        val category: ChannelCategory,
        val isCollapsed: Boolean,
        val hasUnread: Boolean,
    ) : ChannelListEntry {
        override val key = "lattice_category_${category.name}"
    }

    /** [index]: the room's place in the room list's own order, which the visible range is given in. */
    data class Room(val summary: RoomListRoomSummary, val index: Int) : ChannelListEntry {
        override val key = summary.roomId.value
    }
}

/** The category a room is listed in, as the desktop's room list sorts rooms into its sections. */
fun RoomListRoomSummary.channelCategory(showVoiceChannels: Boolean): ChannelCategory = when {
    displayType == RoomSummaryDisplayType.INVITE || displayType == RoomSummaryDisplayType.KNOCKED -> ChannelCategory.Invites
    isFavorite -> ChannelCategory.Favourites
    isLowPriority -> ChannelCategory.LowPriority
    isDm -> ChannelCategory.People
    showVoiceChannels && isVoiceChannel -> ChannelCategory.VoiceChannels
    else -> ChannelCategory.TextChannels
}

/**
 * The entries of the channel list: the rooms of [summaries], each in its category, each category in the room list's
 * order under its title; a title only over rooms; the rooms of a category in [collapsed] left out. Without
 * [showVoiceChannels] (Labs), call rooms are text channels, as everywhere else.
 */
fun channelListEntries(
    summaries: List<RoomListRoomSummary>,
    showVoiceChannels: Boolean,
    collapsed: Set<ChannelCategory>,
): ImmutableList<ChannelListEntry> {
    val byCategory = summaries.withIndex().groupBy { it.value.channelCategory(showVoiceChannels) }
    return buildList {
        ChannelCategory.entries.forEach { category ->
            val rooms = byCategory[category] ?: return@forEach
            val isCollapsed = category in collapsed
            add(
                ChannelListEntry.Category(
                    category = category,
                    isCollapsed = isCollapsed,
                    hasUnread = rooms.any { it.value.isHighlighted || it.value.displayType == RoomSummaryDisplayType.INVITE },
                )
            )
            if (!isCollapsed) {
                rooms.forEach { add(ChannelListEntry.Room(it.value, it.index)) }
            }
        }
    }.toImmutableList()
}

/**
 * The range of rooms, in the room list's order, of the [visibleEntries] of [entries]; null when none is a room. When
 * the last entry is visible, the range goes to the last of the [roomCount] rooms, so that the room list loads its next
 * rooms as it does when scrolled to its end.
 */
fun visibleChannelRoomsRange(entries: List<ChannelListEntry>, visibleEntries: IntRange, roomCount: Int): IntRange? {
    val indexes = visibleEntries.mapNotNull { (entries.getOrNull(it) as? ChannelListEntry.Room)?.index }
    val isEndVisible = entries.isNotEmpty() && entries.lastIndex in visibleEntries
    return when {
        isEndVisible && roomCount > 0 -> (indexes.minOrNull() ?: 0)..<roomCount
        indexes.isEmpty() -> null
        else -> indexes.min()..indexes.max()
    }
}
