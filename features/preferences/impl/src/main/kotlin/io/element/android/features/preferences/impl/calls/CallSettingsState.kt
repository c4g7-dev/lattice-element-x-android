/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcCameraResolution

/** Lattice: the user's own call settings in the app's settings. */
data class CallSettingsState(
    /** The microphone and deafen every call joins with, the running call's included; null while native calls are off. */
    val voice: CallVoiceState?,
    /** Lattice: the Calls section; null while native calls are off. */
    val preferences: CallPreferencesState?,
    val eventSink: (CallSettingsEvent) -> Unit,
)

/** Lattice: the call's own preferences, outside calls, as the desktop's settings have them. */
data class CallPreferencesState(
    val stageLayout: ElementCallStageLayout,
    /** Null where the app does not leave calls for the user at all. */
    val aloneTimeout: ElementCallAloneTimeout?,
    val cameraResolution: MatrixRtcCameraResolution,
    /** Lattice: what the Voice row says: voice activity or push to talk. */
    val voiceInput: ElementCallVoiceInput,
)

data class CallVoiceState(
    val isMicrophoneMuted: Boolean,
    val isDeafened: Boolean,
)
