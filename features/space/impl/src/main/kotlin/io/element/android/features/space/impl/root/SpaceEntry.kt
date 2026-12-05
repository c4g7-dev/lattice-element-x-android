/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.root

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.room.isVoiceChannel
import io.element.android.libraries.matrix.api.spaces.SpaceRoom
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** Lattice: what a space's screen lists, in order: its children, and with its channels apart, their titles. */
@Immutable
sealed interface SpaceEntry {
    val key: String

    data class Header(val kind: ChannelKind) : SpaceEntry {
        override val key = "lattice_channels_header_$kind"
    }

    /** [channelKind]: the icon in place of the child's avatar, if any. */
    data class Child(val spaceRoom: SpaceRoom, val channelKind: ChannelKind?) : SpaceEntry {
        override val key = spaceRoom.roomId.value
    }
}

/**
 * The entries of a space's screen: its children in their order, or with [showChannels], as on the desktop, its spaces
 * first, then its Text channels, then its Voice channels, each under its title, a title only over channels. A text
 * channel without an avatar has a `#`, a voice channel a speaker. Without any voice channel, nothing changes.
 */
fun spaceEntries(children: List<SpaceRoom>, showChannels: Boolean): ImmutableList<SpaceEntry> {
    if (!showChannels || children.none { it.roomType.isVoiceChannel }) {
        return children.map { SpaceEntry.Child(it, channelKind = null) }.toImmutableList()
    }
    val spaces = children.filter { it.isSpace }
    val voiceChannels = children.filter { it.roomType.isVoiceChannel }
    val textChannels = children.filter { !it.isSpace && !it.roomType.isVoiceChannel }
    return buildList {
        spaces.forEach { add(SpaceEntry.Child(it, channelKind = null)) }
        if (textChannels.isNotEmpty()) {
            add(SpaceEntry.Header(ChannelKind.Text))
            textChannels.forEach { room -> add(SpaceEntry.Child(room, channelKind = if (room.avatarUrl == null) ChannelKind.Text else null)) }
        }
        add(SpaceEntry.Header(ChannelKind.Voice))
        voiceChannels.forEach { add(SpaceEntry.Child(it, channelKind = ChannelKind.Voice)) }
    }.toImmutableList()
}
