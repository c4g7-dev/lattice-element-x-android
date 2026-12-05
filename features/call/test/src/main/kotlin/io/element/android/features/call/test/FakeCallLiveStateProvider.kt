/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.test

import io.element.android.features.call.api.CallLiveState
import io.element.android.features.call.api.CallLiveStateProvider
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeCallLiveStateProvider(
    val state: MutableStateFlow<CallLiveState?> = MutableStateFlow(null),
) : CallLiveStateProvider {
    override fun liveState(sessionId: SessionId): Flow<CallLiveState?> = state
}
