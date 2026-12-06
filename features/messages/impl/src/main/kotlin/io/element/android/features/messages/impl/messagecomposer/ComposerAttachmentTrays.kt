/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId

/**
 * Lattice: the attachment trays of the session, one per room and per thread, as on the desktop. Kept here, not by the
 * room's screen, the picked items wait while the user is elsewhere, until the app is closed.
 */
@SingleIn(SessionScope::class)
@Inject
class ComposerAttachmentTrays {
    private val trays = HashMap<Pair<RoomId, ThreadId?>, ComposerAttachmentTray>()

    /** The tray of the room's composer, or of the composer of one of its threads, made when first asked for. */
    @Synchronized
    internal fun trayFor(roomId: RoomId, threadRoot: ThreadId?): ComposerAttachmentTray {
        return trays.getOrPut(roomId to threadRoot) { ComposerAttachmentTray() }
    }
}
