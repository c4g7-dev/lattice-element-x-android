/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.impl

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.call.api.ElementCallSnapshot
import io.element.android.call.api.rtc.MatrixRtcTileKind
import io.element.android.features.call.api.CallLiveState
import io.element.android.features.call.api.CallLiveStateProvider
import io.element.android.features.call.api.CallParticipantLiveState
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Lattice: who speaks, who is muted and who shares in the session's native call, for the voice channels of the room
 * list. Nothing while the session's call stack does not exist or has no call; the WebView call says nothing.
 */
@ContributesBinding(AppScope::class)
class DefaultCallLiveStateProvider(
    private val controllers: ElementCallControllers,
) : CallLiveStateProvider {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun liveState(sessionId: SessionId): Flow<CallLiveState?> =
        controllers.controller(sessionId)
            .flatMapLatest { controller -> controller?.state ?: flowOf(null) }
            .map { snapshot -> snapshot?.toCallLiveState() }
            .distinctUntilChanged()
}

/**
 * What the call says of its people. A remote person's microphone and voice are known from their full record, which
 * the call keeps only for the tiles the call's screen asks for; a person without one is in the call, neither shown
 * as speaking nor as muted. A screen share is known for everyone: it is a tile of its own in the call's order.
 */
internal fun ElementCallSnapshot.toCallLiveState(): CallLiveState {
    val participants = mutableMapOf<UserId, CallParticipantLiveState>()
    // Any of a person's screen shares, the second or third alone included.
    val sharing = roster.order.filter { it.id.kind.isScreenShare }.map { it.userId.value }.toSet()
    roster.order.filter { it.id.kind == MatrixRtcTileKind.PERSON }.forEach { ref ->
        val detail = roster.detail[ref.id]
        val userId = UserId(ref.userId.value)
        val known = participants[userId]
        participants[userId] = CallParticipantLiveState(
            isSpeaking = detail?.isSpeaking == true || known?.isSpeaking == true,
            isMuted = detail?.isMicrophoneMuted ?: known?.isMuted,
            isSharingScreen = ref.userId.value in sharing,
        )
    }
    // Someone who shares without a camera tile of their own in the order is in the call all the same.
    sharing.map(::UserId).filterNot(participants::containsKey).forEach { userId ->
        participants[userId] = CallParticipantLiveState(isSpeaking = false, isMuted = null, isSharingScreen = true)
    }
    ownTile?.let { own ->
        participants[UserId(own.userId.value)] = CallParticipantLiveState(
            isSpeaking = own.isSpeaking && !isMicrophoneMuted,
            isMuted = isMicrophoneMuted,
            isSharingScreen = isScreenSharing,
        )
    }
    return CallLiveState(
        roomId = RoomId(callData.roomId.value),
        isDeafened = isDeafened,
        participants = participants,
    )
}
