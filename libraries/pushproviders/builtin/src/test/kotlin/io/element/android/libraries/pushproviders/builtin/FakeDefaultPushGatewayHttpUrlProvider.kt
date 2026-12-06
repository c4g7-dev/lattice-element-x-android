/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider

class FakeDefaultPushGatewayHttpUrlProvider(
    private val provideResult: String = "https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify",
) : DefaultPushGatewayHttpUrlProvider {
    override fun provide() = provideResult
}
