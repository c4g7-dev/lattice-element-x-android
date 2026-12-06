/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.preferences.PreferenceSwitch
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight

/**
 * Lattice: the microphone and deafen without a call, under the user's own status, as the desktop's user panel has them.
 * The same state as the call's own buttons: a running call changes with these, and every call joins with them.
 */
@Composable
fun CallVoiceSection(
    state: CallSettingsState,
    modifier: Modifier = Modifier,
) {
    val voice = state.voice ?: return
    Column(modifier = modifier) {
        PreferenceSwitch(
            title = stringResource(R.string.screen_preferences_call_voice_mute),
            subtitle = stringResource(R.string.screen_preferences_call_voice_mute_description),
            icon = CompoundIcons.MicOffSolid(),
            isChecked = voice.isMicrophoneMuted,
            onCheckedChange = { state.eventSink(CallSettingsEvent.SetMicrophoneMuted(it)) },
        )
        PreferenceSwitch(
            title = stringResource(R.string.screen_preferences_call_voice_deafen),
            subtitle = stringResource(R.string.screen_preferences_call_voice_deafen_description),
            icon = CompoundIcons.HeadphonesOffSolid(),
            isChecked = voice.isDeafened,
            onCheckedChange = { state.eventSink(CallSettingsEvent.SetDeafened(it)) },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun CallVoiceSectionPreview(@PreviewParameter(CallSettingsStatePreviewParam::class) state: CallSettingsState) = ElementPreview {
    CallVoiceSection(state = state)
}
