/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.api.notifications

import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.CoroutineScope

/**
 * Lattice: dismisses the notifications of the chats read on another device while a session syncs, without waiting for a badge push.
 */
interface ReadElsewhereNotificationWatcher {
    /**
     * Each time the sync of [matrixClient] starts running, watch the rooms with a notification shown, dismiss the notifications of the rooms
     * read elsewhere, and stop once none is left or the sync stops.
     *
     * @param matrixClient the client of the session to watch.
     * @param coroutineScope the scope to watch in, cancelled when the session goes away.
     */
    fun watch(matrixClient: MatrixClient, coroutineScope: CoroutineScope)
}
