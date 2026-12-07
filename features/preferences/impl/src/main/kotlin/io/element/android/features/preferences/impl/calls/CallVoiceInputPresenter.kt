/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.zacsweers.metro.Inject
import io.element.android.features.callnative.api.NativeCallSettings
import io.element.android.features.callnative.api.NativeCallSettingsChange
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsPresenter

@Inject
class CallVoiceInputPresenter(
    private val nativeCallSettings: NativeCallSettings,
    permissionsPresenterFactory: PermissionsPresenter.Factory,
) : Presenter<CallVoiceInputState> {
    private val microphonePermissionPresenter = permissionsPresenterFactory.create(Manifest.permission.RECORD_AUDIO)

    @Composable
    override fun present(): CallVoiceInputState {
        val settings by remember { nativeCallSettings.state }.collectAsState(initial = null)
        val microphonePermission = microphonePermissionPresenter.present()
        // Read anew once the microphone may be used: the meter asked before had nothing to read, and stays so.
        val voiceMeter = remember(microphonePermission.permissionGranted) { nativeCallSettings.voiceMeter() }

        fun handleEvent(event: CallVoiceInputEvent) {
            when (event) {
                is CallVoiceInputEvent.SetVoiceInput -> nativeCallSettings.change(NativeCallSettingsChange.VoiceInput(event.input))
                CallVoiceInputEvent.RequestMicrophone -> microphonePermission.eventSink(PermissionsEvent.RequestPermissions)
            }
        }

        return CallVoiceInputState(
            input = settings?.preferences?.voiceInput,
            voiceMeter = voiceMeter,
            microphonePermission = microphonePermission,
            eventSink = ::handleEvent,
        )
    }
}
