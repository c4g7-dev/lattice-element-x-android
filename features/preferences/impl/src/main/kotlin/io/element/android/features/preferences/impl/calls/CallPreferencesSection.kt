/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.DropdownOption
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.components.preferences.PreferenceDropdown
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: the call's own preferences outside calls, as the desktop's settings have them: how the stage is laid out, how
 * long a call in a direct chat waits alone, and the camera's size. The same preferences as the call's own sheet: a
 * running call takes the layout and the wait at once, the camera from the next call.
 */
@Composable
fun CallPreferencesSection(
    state: CallSettingsState,
    onOpenVoiceSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val preferences = state.preferences ?: return
    PreferenceCategory(
        title = stringResource(R.string.screen_preferences_calls_title),
        modifier = modifier,
    ) {
        // Lattice: voice activity or push to talk, on a page of its own: its level meter opens the microphone while shown.
        ListItem(
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.MicOn())),
            content = { Text(stringResource(R.string.screen_preferences_calls_voice)) },
            supportingContent = { Text(preferences.voiceInput.summary()) },
            onClick = onOpenVoiceSettings,
        )
        PreferenceDropdown(
            icon = CompoundIcons.Grid(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            title = stringResource(R.string.screen_preferences_calls_layout),
            supportingText = stringResource(R.string.screen_preferences_calls_layout_description),
            selectedOption = StageLayoutOption(preferences.stageLayout),
            options = ElementCallStageLayout.entries.map(::StageLayoutOption).toImmutableList(),
            onSelectOption = { state.eventSink(CallSettingsEvent.SetStageLayout(it.layout)) },
        )
        preferences.aloneTimeout?.let { aloneTimeout ->
            PreferenceDropdown(
                icon = CompoundIcons.Time(),
                dropDownIcon = CompoundIcons.ChevronUpDown(),
                title = stringResource(R.string.screen_preferences_calls_alone),
                supportingText = stringResource(R.string.screen_preferences_calls_alone_description),
                selectedOption = AloneTimeoutOption(aloneTimeout),
                options = ElementCallAloneTimeout.entries.map(::AloneTimeoutOption).toImmutableList(),
                onSelectOption = { state.eventSink(CallSettingsEvent.SetAloneTimeout(it.timeout)) },
            )
        }
        PreferenceDropdown(
            icon = CompoundIcons.VideoCall(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            title = stringResource(R.string.screen_preferences_calls_camera),
            supportingText = stringResource(R.string.screen_preferences_calls_camera_description),
            selectedOption = CameraResolutionOption(preferences.cameraResolution),
            options = MatrixRtcCameraResolution.entries.map(::CameraResolutionOption).toImmutableList(),
            onSelectOption = { state.eventSink(CallSettingsEvent.SetCameraResolution(it.resolution)) },
        )
    }
}

internal data class StageLayoutOption(val layout: ElementCallStageLayout) : DropdownOption {
    @Composable
    override fun getText(): String = stringResource(
        when (layout) {
            ElementCallStageLayout.AUTOMATIC -> R.string.screen_preferences_calls_layout_automatic
            ElementCallStageLayout.EQUAL_GRID -> R.string.screen_preferences_calls_layout_grid
        }
    )
}

internal data class AloneTimeoutOption(val timeout: ElementCallAloneTimeout) : DropdownOption {
    @Composable
    override fun getText(): String = timeout.duration?.let {
        stringResource(R.string.screen_preferences_calls_alone_minutes, it.inWholeMinutes.toString())
    } ?: stringResource(R.string.screen_preferences_calls_alone_never)
}

internal data class CameraResolutionOption(val resolution: MatrixRtcCameraResolution) : DropdownOption {
    @Composable
    override fun getText(): String = stringResource(
        when (resolution) {
            MatrixRtcCameraResolution.HD_720P -> R.string.screen_preferences_calls_camera_720p
            MatrixRtcCameraResolution.FULL_HD_1080P -> R.string.screen_preferences_calls_camera_1080p
        }
    )
}

@PreviewsDayNight
@Composable
internal fun CallPreferencesSectionPreview(@PreviewParameter(PreferencesCallSettingsStatePreviewParam::class) state: CallSettingsState) = ElementPreview {
    CallPreferencesSection(state = state, onOpenVoiceSettings = {})
}
