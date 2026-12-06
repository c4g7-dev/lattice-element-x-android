/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import androidx.compose.ui.tooling.preview.PreviewParameterProvider

open class CallSettingsStatePreviewParam : PreviewParameterProvider<CallSettingsState> {
    override val values: Sequence<CallSettingsState>
        get() = sequenceOf(
            aCallSettingsState(),
            aCallSettingsState(voice = CallVoiceState(isMicrophoneMuted = true, isDeafened = false)),
            aCallSettingsState(voice = CallVoiceState(isMicrophoneMuted = true, isDeafened = true)),
        )
}

fun aCallSettingsState(
    voice: CallVoiceState? = CallVoiceState(isMicrophoneMuted = false, isDeafened = false),
    eventSink: (CallSettingsEvent) -> Unit = {},
) = CallSettingsState(
    voice = voice,
    eventSink = eventSink,
)
