/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.root

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.RoomType
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import io.element.android.libraries.previewutils.room.aSpaceRoom
import org.junit.Test

class SpaceEntriesTest {
    private val general = aSpaceRoom(roomId = RoomId("!general:example.org"), roomType = RoomType.Room)
    private val lounge = aSpaceRoom(roomId = RoomId("!lounge:example.org"), roomType = RoomType.Other(RoomType.CALL))
    private val subspace = aSpaceRoom(roomId = RoomId("!subspace:example.org"), roomType = RoomType.Space)
    private val news = aSpaceRoom(roomId = RoomId("!news:example.org"), roomType = RoomType.Room, avatarUrl = "mxc://example.org/news")
    private val children = listOf(general, lounge, subspace, news)

    @Test
    fun `without the voice channels of Labs, the children in their order`() {
        assertThat(spaceEntries(children, showChannels = false)).containsExactly(
            SpaceEntry.Child(general, null),
            SpaceEntry.Child(lounge, null),
            SpaceEntry.Child(subspace, null),
            SpaceEntry.Child(news, null),
        ).inOrder()
    }

    @Test
    fun `with them, spaces, then text channels, then voice channels, under their titles`() {
        assertThat(spaceEntries(children, showChannels = true)).containsExactly(
            SpaceEntry.Child(subspace, null),
            SpaceEntry.Header(ChannelKind.Text),
            SpaceEntry.Child(general, ChannelKind.Text),
            // A room with its own avatar keeps it.
            SpaceEntry.Child(news, null),
            SpaceEntry.Header(ChannelKind.Voice),
            SpaceEntry.Child(lounge, ChannelKind.Voice),
        ).inOrder()
    }

    @Test
    fun `a space without voice channels is listed as before`() {
        assertThat(spaceEntries(listOf(general, subspace), showChannels = true)).containsExactly(
            SpaceEntry.Child(general, null),
            SpaceEntry.Child(subspace, null),
        ).inOrder()
    }

    @Test
    fun `entries have unique keys`() {
        val keys = spaceEntries(children, showChannels = true).map { it.key }
        assertThat(keys).containsNoDuplicates()
    }
}
