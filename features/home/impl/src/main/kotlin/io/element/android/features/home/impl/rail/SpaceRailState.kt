/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import androidx.compose.runtime.Immutable
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet

/** Lattice: what the rail of spaces has selected: Home (direct messages and rooms in no space) or one space. */
@Immutable
sealed interface RailSelection {
    data object Home : RailSelection

    data class Space(val spaceId: RoomId) : RailSelection
}

/**
 * Lattice: what is new behind one icon of the rail, as the desktop's badge on a space (its `SpaceNotificationState`).
 *
 * @property isUnread a room notifies, mentions the user, is marked unread, or is an invite: the dot at the rail's edge.
 * @property count the notifications of the rooms, an invite counting one: the badge's number, none at 0.
 * @property isMention someone mentioned the user or invited them: the badge is red, else grey.
 */
@Immutable
data class RailUnread(
    val isUnread: Boolean,
    val count: Long,
    val isMention: Boolean,
) {
    operator fun plus(other: RailUnread) = RailUnread(
        isUnread = isUnread || other.isUnread,
        count = count + other.count,
        isMention = isMention || other.isMention,
    )

    companion object {
        val None = RailUnread(isUnread = false, count = 0, isMention = false)
    }
}

/** Lattice: a top-level space in the rail, with what is new in its rooms and in those of its subspaces. */
@Immutable
data class RailSpace(
    val roomId: RoomId,
    val name: String,
    val avatarData: AvatarData,
    val unread: RailUnread,
)

/**
 * Lattice: the rail of spaces of the home screen in the Lattice layout, as the desktop's: Home, then the top-level
 * spaces, and beside it the channels of what is selected.
 *
 * @property isEnabled the Lattice home layout is chosen in the settings; with Element's, nothing here is used.
 * @property selection what is selected, Home until a space is.
 * @property home what is new in the direct messages and the rooms in no space.
 * @property spaces the top-level spaces the user is in, in the order of the space list.
 * @property selectedRoomIds the rooms of the selection, which the room list is narrowed to; null until they are known.
 * @property collapsedCategories the categories of the selection the user folded.
 * @property eventSink selects Home or a space, and folds or unfolds a category.
 */
@Immutable
data class SpaceRailState(
    val isEnabled: Boolean,
    val selection: RailSelection,
    val home: RailUnread,
    val spaces: ImmutableList<RailSpace>,
    val selectedRoomIds: ImmutableList<RoomId>?,
    val collapsedCategories: ImmutableSet<ChannelCategory>,
    val eventSink: (SpaceRailEvent) -> Unit,
) {
    /** The space that is selected, null for Home. */
    val selectedSpace: RailSpace? = (selection as? RailSelection.Space)?.let { selected ->
        spaces.firstOrNull { it.roomId == selected.spaceId }
    }
}
