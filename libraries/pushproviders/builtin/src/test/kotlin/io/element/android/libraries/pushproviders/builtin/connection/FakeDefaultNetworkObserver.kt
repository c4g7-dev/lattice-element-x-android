/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeDefaultNetworkObserver(
    initialNetwork: String? = "aNetwork",
) : DefaultNetworkObserver {
    val network = MutableStateFlow(initialNetwork)

    override fun defaultNetwork(): Flow<String?> = network
}
