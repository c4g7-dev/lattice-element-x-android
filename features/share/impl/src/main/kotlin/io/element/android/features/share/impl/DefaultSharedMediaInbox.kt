/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.share.impl

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.share.api.ShareIntentData
import io.element.android.features.share.api.SharedMediaInbox
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultSharedMediaInbox : SharedMediaInbox {
    private val pending = MutableStateFlow<Map<Pair<SessionId, RoomId>, ShareIntentData.Uris>>(emptyMap())

    override fun deliver(sessionId: SessionId, roomId: RoomId, content: ShareIntentData.Uris) {
        val key = sessionId to roomId
        pending.update { map ->
            val waiting = map[key]
            map + (key to if (waiting == null) content else waiting.merge(content))
        }
    }

    override fun receive(sessionId: SessionId, roomId: RoomId): Flow<ShareIntentData.Uris> {
        val key = sessionId to roomId
        return pending.mapNotNull { map -> if (key in map) take(key) else null }
    }

    private fun take(key: Pair<SessionId, RoomId>): ShareIntentData.Uris? {
        var taken: ShareIntentData.Uris? = null
        pending.update { map ->
            taken = map[key]
            map - key
        }
        return taken
    }

    private fun ShareIntentData.Uris.merge(other: ShareIntentData.Uris) = ShareIntentData.Uris(
        text = listOfNotNull(text, other.text).joinToString("\n").ifEmpty { null },
        uris = uris + other.uris,
    )
}
