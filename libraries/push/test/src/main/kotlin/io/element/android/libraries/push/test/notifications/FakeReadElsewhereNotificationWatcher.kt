/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.test.notifications

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.push.api.notifications.ReadElsewhereNotificationWatcher
import kotlinx.coroutines.CoroutineScope

class FakeReadElsewhereNotificationWatcher(
    private val watchLambda: (MatrixClient, CoroutineScope) -> Unit = { _, _ -> },
) : ReadElsewhereNotificationWatcher {
    override fun watch(matrixClient: MatrixClient, coroutineScope: CoroutineScope) {
        watchLambda(matrixClient, coroutineScope)
    }
}
