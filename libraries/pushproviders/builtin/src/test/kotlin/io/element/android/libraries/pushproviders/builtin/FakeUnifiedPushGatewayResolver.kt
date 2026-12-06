/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolver
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult

class FakeUnifiedPushGatewayResolver(
    private val getGatewayResult: (String) -> UnifiedPushGatewayResolverResult = { endpoint ->
        UnifiedPushGatewayResolverResult.Success(endpoint.substringBefore("/up") + "/_matrix/push/v1/notify")
    },
) : UnifiedPushGatewayResolver {
    val endpoints = mutableListOf<String>()

    override suspend fun getGateway(endpoint: String): UnifiedPushGatewayResolverResult {
        endpoints += endpoint
        return getGatewayResult(endpoint)
    }
}
