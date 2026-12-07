/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcCameraResolution

open class CallSettingsStatePreviewParam : PreviewParameterProvider<CallSettingsState> {
    override val values: Sequence<CallSettingsState>
        get() = sequenceOf(
            aCallSettingsState(),
            aCallSettingsState(voice = CallVoiceState(isMicrophoneMuted = true, isDeafened = false)),
            aCallSettingsState(voice = CallVoiceState(isMicrophoneMuted = true, isDeafened = true)),
        )
}

/** Lattice: the Calls section: as installed; the equal grid at 1080p, never leaving; and without the alone timeout. */
open class PreferencesCallSettingsStatePreviewParam : PreviewParameterProvider<CallSettingsState> {
    override val values: Sequence<CallSettingsState>
        get() = sequenceOf(
            aCallSettingsState(),
            aCallSettingsState(
                preferences = aCallPreferencesState(
                    stageLayout = ElementCallStageLayout.EQUAL_GRID,
                    aloneTimeout = ElementCallAloneTimeout.NEVER,
                    cameraResolution = MatrixRtcCameraResolution.FULL_HD_1080P,
                    voiceInput = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK),
                ),
            ),
            aCallSettingsState(preferences = aCallPreferencesState(aloneTimeout = null)),
        )
}

fun aCallPreferencesState(
    stageLayout: ElementCallStageLayout = ElementCallStageLayout.AUTOMATIC,
    aloneTimeout: ElementCallAloneTimeout? = ElementCallAloneTimeout.FIVE_MINUTES,
    cameraResolution: MatrixRtcCameraResolution = MatrixRtcCameraResolution.HD_720P,
    voiceInput: ElementCallVoiceInput = ElementCallVoiceInput.DEFAULT,
) = CallPreferencesState(
    stageLayout = stageLayout,
    aloneTimeout = aloneTimeout,
    cameraResolution = cameraResolution,
    voiceInput = voiceInput,
)

fun aCallSettingsState(
    voice: CallVoiceState? = CallVoiceState(isMicrophoneMuted = false, isDeafened = false),
    preferences: CallPreferencesState? = aCallPreferencesState(),
    eventSink: (CallSettingsEvent) -> Unit = {},
) = CallSettingsState(
    voice = voice,
    preferences = preferences,
    eventSink = eventSink,
)
