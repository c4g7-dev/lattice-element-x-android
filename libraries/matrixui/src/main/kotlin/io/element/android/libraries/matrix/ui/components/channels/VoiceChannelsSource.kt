/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components.channels

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: who is in the call of each voice channel, wherever voice channels are listed: in the room list and on a
 * space's screen. One source for both, so that a channel lists the same people, with the same names and the same live
 * state, in either place.
 */
fun interface VoiceChannelsSource {
    /**
     * The state of the voice channels of [channels], each a call room with who its room's state says is in its call.
     * [VoiceChannelsState.Disabled] while voice channels are off in Labs; [VoiceChannelsState.showSections] is false.
     */
    fun voiceChannelsFlow(channels: Flow<Map<RoomId, List<UserId>>>): Flow<VoiceChannelsState>
}
