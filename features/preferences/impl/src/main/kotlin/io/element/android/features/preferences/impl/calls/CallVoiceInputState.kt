/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.libraries.permissions.api.PermissionsState
import kotlinx.coroutines.flow.Flow

/** Lattice: Settings, Calls, Voice: voice activity or push to talk, as the desktop's Voice & Video. */
data class CallVoiceInputState(
    /** The voice settings; null while native calls are off. */
    val input: ElementCallVoiceInput?,
    /**
     * The microphone's level, for the meter to collect while it is shown: collected, it opens the microphone outside a call.
     * A new one once the microphone may be used.
     */
    val voiceMeter: Flow<MatrixRtcVoiceMeter?>,
    val microphonePermission: PermissionsState,
    val eventSink: (CallVoiceInputEvent) -> Unit,
)

sealed interface CallVoiceInputEvent {
    data class SetVoiceInput(val input: ElementCallVoiceInput) : CallVoiceInputEvent

    /** The meter has nothing to read until the microphone may be used. */
    data object RequestMicrophone : CallVoiceInputEvent
}
