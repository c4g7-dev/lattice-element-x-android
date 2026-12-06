/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.pushproviders.builtin.connection.NtfyEvent

class FakeBuiltInPushMessageHandler : BuiltInPushMessageHandler {
    val handled = mutableListOf<Pair<String, String>>()

    override suspend fun handle(serverUrl: String, message: NtfyEvent.Message) {
        handled += serverUrl to message.id
    }
}
