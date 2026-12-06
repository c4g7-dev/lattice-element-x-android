/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.time.Duration

class FakeBuiltInPushConnection(
    initialState: BuiltInPushConnectionState = BuiltInPushConnectionState.Stopped,
    private val awaitSubscribedResult: (String, String) -> Boolean = { _, _ -> true },
    private val reconnectNowLambda: () -> Unit = {},
) : BuiltInPushConnection {
    val mutableState = MutableStateFlow(initialState)
    override val state: StateFlow<BuiltInPushConnectionState> = mutableState

    var startCount = 0
        private set

    override fun start() {
        startCount++
    }

    override fun reconnectNow() = reconnectNowLambda()

    override suspend fun awaitSubscribed(serverUrl: String, topic: String, timeout: Duration): Boolean {
        return awaitSubscribedResult(serverUrl, topic)
    }
}
