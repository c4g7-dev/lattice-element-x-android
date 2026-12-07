/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet

/** Made-up spaces for previews: Harbour, where someone mentioned the user, a book club with news, a quiet workshop. */
internal fun aRailSpaceList(): ImmutableList<RailSpace> = persistentListOf(
    aRailSpace(id = "!harbour:example.org", name = "Harbour", unread = RailUnread(isUnread = true, count = 3, isMention = true)),
    aRailSpace(id = "!bookclub:example.org", name = "Book club", unread = RailUnread(isUnread = true, count = 2, isMention = false)),
    aRailSpace(id = "!workshop:example.org", name = "Workshop"),
    aRailSpace(id = "!stations:example.org", name = "Weather stations", unread = RailUnread(isUnread = true, count = 0, isMention = false)),
)

internal fun aRailSpace(
    id: String = "!harbour:example.org",
    name: String = "Harbour",
    unread: RailUnread = RailUnread.None,
) = RailSpace(
    roomId = RoomId(id),
    name = name,
    avatarData = AvatarData(id = id, name = name, size = AvatarSize.LatticeRailSpace),
    unread = unread,
)

internal fun aSpaceRailState(
    isEnabled: Boolean = true,
    selection: RailSelection = RailSelection.Home,
    home: RailUnread = RailUnread(isUnread = true, count = 1, isMention = false),
    spaces: List<RailSpace> = aRailSpaceList(),
    selectedRoomIds: List<RoomId>? = emptyList(),
    collapsedCategories: Set<ChannelCategory> = emptySet(),
    eventSink: (SpaceRailEvent) -> Unit = {},
) = SpaceRailState(
    isEnabled = isEnabled,
    selection = selection,
    home = home,
    spaces = spaces.toImmutableList(),
    selectedRoomIds = selectedRoomIds?.toImmutableList(),
    collapsedCategories = collapsedCategories.toImmutableSet(),
    eventSink = eventSink,
)
