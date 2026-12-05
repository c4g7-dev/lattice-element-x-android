/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.api

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: what the call the user is in says about the people in it, for the voice channels of the room list: who
 * speaks, who is muted, who shares their screen. Only the call knows, so only while the user is in it.
 */
data class CallLiveState(
    /** The room of the call. */
    val roomId: RoomId,
    /** Whether the user hears nothing of the call. */
    val isDeafened: Boolean,
    /** What the call says of each person in it, the user included; a person it says nothing of is not here. */
    val participants: Map<UserId, CallParticipantLiveState>,
)

data class CallParticipantLiveState(
    val isSpeaking: Boolean,
    /** Null while the call has not said. */
    val isMuted: Boolean?,
    val isSharingScreen: Boolean,
)

/** Lattice: the [CallLiveState] of a session's call, null while it is in none that reports one. */
fun interface CallLiveStateProvider {
    fun liveState(sessionId: SessionId): Flow<CallLiveState?>
}
