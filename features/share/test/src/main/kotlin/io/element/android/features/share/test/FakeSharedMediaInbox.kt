/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.share.test

import io.element.android.features.share.api.ShareIntentData
import io.element.android.features.share.api.SharedMediaInbox
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

class FakeSharedMediaInbox : SharedMediaInbox {
    private val deliveries = MutableSharedFlow<Triple<SessionId, RoomId, ShareIntentData.Uris>>(replay = 16)

    val delivered: List<Triple<SessionId, RoomId, ShareIntentData.Uris>> get() = deliveries.replayCache

    override fun deliver(sessionId: SessionId, roomId: RoomId, content: ShareIntentData.Uris) {
        deliveries.tryEmit(Triple(sessionId, roomId, content))
    }

    override fun receive(sessionId: SessionId, roomId: RoomId): Flow<ShareIntentData.Uris> {
        return deliveries
            .filter { (session, room) -> session == sessionId && room == roomId }
            .map { it.third }
    }
}
