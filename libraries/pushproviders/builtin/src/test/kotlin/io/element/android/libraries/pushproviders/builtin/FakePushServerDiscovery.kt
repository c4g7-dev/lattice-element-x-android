/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.matrix.api.MatrixClient

/**
 * By default, a homeserver which advertises no push server.
 */
class FakePushServerDiscovery(
    var findAdvertisedServerResult: () -> Result<String?> = { Result.success(null) },
) : PushServerDiscovery {
    var findCount = 0
        private set

    override suspend fun findAdvertisedServer(matrixClient: MatrixClient): Result<String?> {
        findCount++
        return findAdvertisedServerResult()
    }
}
