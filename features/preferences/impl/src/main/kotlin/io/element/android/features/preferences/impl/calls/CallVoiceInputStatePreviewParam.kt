/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import android.Manifest
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.libraries.permissions.api.aPermissionsState
import kotlinx.coroutines.flow.flowOf

open class CallVoiceInputStatePreviewParam : PreviewParameterProvider<CallVoiceInputState> {
    override val values: Sequence<CallVoiceInputState>
        get() = sequenceOf(
            // The defaults: voice activity, automatic, a voice heard over the line.
            aCallVoiceInputState(),
            // Set by hand: the slider, and the room's noise under the line.
            aCallVoiceInputState(
                input = ElementCallVoiceInput.DEFAULT.copy(
                    isSensitivityAutomatic = false,
                    sensitivityDb = -40,
                    noiseSuppression = ElementCallNoiseSuppression.OFF,
                ),
                reading = aVoiceMeterReading(levelDb = -63f, isOpen = false, thresholdDb = -40f),
            ),
            // Push to talk on volume down.
            aCallVoiceInputState(
                input = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK, pushToTalkKey = ElementCallPushToTalkKey.VOLUME_DOWN),
            ),
            // The microphone not allowed yet: nothing to read.
            aCallVoiceInputState(reading = null, isMicrophoneGranted = false),
        )
}

fun aVoiceMeterReading(
    levelDb: Float = -31f,
    isOpen: Boolean = true,
    thresholdDb: Float = -48f,
    noiseFloorDb: Float = -62f,
) = MatrixRtcVoiceMeter(levelDb = levelDb, isOpen = isOpen, thresholdDb = thresholdDb, noiseFloorDb = noiseFloorDb)

fun aCallVoiceInputState(
    input: ElementCallVoiceInput? = ElementCallVoiceInput.DEFAULT,
    reading: MatrixRtcVoiceMeter? = aVoiceMeterReading(),
    isMicrophoneGranted: Boolean = true,
    eventSink: (CallVoiceInputEvent) -> Unit = {},
) = CallVoiceInputState(
    input = input,
    voiceMeter = flowOf(reading),
    microphonePermission = aPermissionsState(showDialog = false, permission = Manifest.permission.RECORD_AUDIO, permissionGranted = isMicrophoneGranted),
    eventSink = eventSink,
)
