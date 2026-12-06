/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.share.api

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: media shared into the app for a single room, as Discord does: they wait in the room's attachment tray, the
 * shared text in its composer, until the user presses send, instead of being sent at once.
 */
interface SharedMediaInbox {
    /** Leaves [content] for the composer of the room [roomId] of the session [sessionId]; added to what may wait there. */
    fun deliver(sessionId: SessionId, roomId: RoomId, content: ShareIntentData.Uris)

    /** What is left for the room's composer, each delivery once: taken, it is no longer there for another composer. */
    fun receive(sessionId: SessionId, roomId: RoomId): Flow<ShareIntentData.Uris>
}
