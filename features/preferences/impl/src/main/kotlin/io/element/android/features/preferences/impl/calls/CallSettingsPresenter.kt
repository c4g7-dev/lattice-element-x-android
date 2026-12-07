/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.zacsweers.metro.Inject
import io.element.android.features.callnative.api.NativeCallSettings
import io.element.android.features.callnative.api.NativeCallSettingsChange
import io.element.android.libraries.architecture.Presenter

/**
 * Lattice: the user's own call settings, read and changed without a call, as the desktop's user panel has the microphone
 * and deafen. A running call takes a change at once; the next call joins with it.
 */
@Inject
class CallSettingsPresenter(
    private val nativeCallSettings: NativeCallSettings,
) : Presenter<CallSettingsState> {
    @Composable
    override fun present(): CallSettingsState {
        val settings by remember { nativeCallSettings.state }.collectAsState(initial = null)

        fun handleEvent(event: CallSettingsEvent) {
            when (event) {
                is CallSettingsEvent.SetMicrophoneMuted -> nativeCallSettings.change(NativeCallSettingsChange.MicrophoneMuted(event.muted))
                is CallSettingsEvent.SetDeafened -> nativeCallSettings.change(NativeCallSettingsChange.Deafened(event.deafened))
                is CallSettingsEvent.SetStageLayout -> nativeCallSettings.change(NativeCallSettingsChange.StageLayout(event.layout))
                is CallSettingsEvent.SetAloneTimeout -> nativeCallSettings.change(NativeCallSettingsChange.AloneTimeout(event.timeout))
                is CallSettingsEvent.SetCameraResolution -> nativeCallSettings.change(NativeCallSettingsChange.CameraResolution(event.resolution))
            }
        }

        return CallSettingsState(
            voice = settings?.voice?.let { CallVoiceState(isMicrophoneMuted = it.isMicrophoneMuted, isDeafened = it.isDeafened) },
            preferences = settings?.preferences?.let {
                CallPreferencesState(
                    stageLayout = it.stageLayout,
                    aloneTimeout = it.aloneTimeout,
                    cameraResolution = it.cameraResolution,
                    voiceInput = it.voiceInput,
                )
            },
            eventSink = ::handleEvent,
        )
    }
}
