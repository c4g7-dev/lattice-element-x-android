/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

/** Lattice: the user's own call settings in the app's settings. */
data class CallSettingsState(
    /** The microphone and deafen every call joins with, the running call's included; null while native calls are off. */
    val voice: CallVoiceState?,
    val eventSink: (CallSettingsEvent) -> Unit,
)

data class CallVoiceState(
    val isMicrophoneMuted: Boolean,
    val isDeafened: Boolean,
)
