/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Slider
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.permissions.api.PermissionsView
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt

/**
 * Lattice: Settings, Calls, Voice, the desktop's Voice & Video: input mode; for voice activity the sensitivity, automatic or
 * set on the level meter; for push to talk the volume key, the release delay and the sounds; then noise suppression. The
 * same settings as the call's Preferences sheet: a change in either is the other's.
 */
@Composable
fun CallVoiceInputView(
    state: CallVoiceInputState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferencePage(
        modifier = modifier,
        onBackClick = onBackClick,
        title = stringResource(R.string.screen_preferences_calls_voice),
    ) {
        val input = state.input ?: return@PreferencePage
        val onChange = { changed: ElementCallVoiceInput -> state.eventSink(CallVoiceInputEvent.SetVoiceInput(changed)) }
        Choices(
            title = stringResource(R.string.screen_preferences_calls_input_mode),
            options = ElementCallInputMode.entries.toImmutableList(),
            selected = input.mode,
            label = { it.label() },
            description = stringResource(R.string.screen_preferences_calls_input_mode_description),
            onSelect = { onChange(input.copy(mode = it)) },
            showTopDivider = false,
        )
        when (input.mode) {
            ElementCallInputMode.VOICE_ACTIVITY -> InputSensitivity(state = state, input = input, onChange = onChange)
            ElementCallInputMode.PUSH_TO_TALK -> PushToTalk(input = input, onChange = onChange)
        }
        Choices(
            title = stringResource(R.string.screen_preferences_calls_noise_suppression),
            options = ElementCallNoiseSuppression.entries.toImmutableList(),
            selected = input.noiseSuppression,
            label = { it.label() },
            description = stringResource(R.string.screen_preferences_calls_noise_suppression_description),
            onSelect = { onChange(input.copy(noiseSuppression = it)) },
        )
    }
    PermissionsView(state = state.microphonePermission)
}

@Composable
private fun InputSensitivity(state: CallVoiceInputState, input: ElementCallVoiceInput, onChange: (ElementCallVoiceInput) -> Unit) {
    // Collected only while shown: outside a call, collecting is what opens the microphone for it.
    val reading by state.voiceMeter.collectAsState(initial = null)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shownThreshold = if (input.isSensitivityAutomatic) reading?.thresholdDb else dragged ?: input.sensitivityDb.toFloat()
    PreferenceCategory(title = stringResource(R.string.screen_preferences_calls_input_sensitivity)) {
        ListItem(
            content = { Text(stringResource(R.string.screen_preferences_calls_auto_sensitivity)) },
            supportingContent = { Text(stringResource(R.string.screen_preferences_calls_auto_sensitivity_description)) },
            trailingContent = ListItemContent.Switch(checked = input.isSensitivityAutomatic),
            onClick = { onChange(input.copy(isSensitivityAutomatic = !input.isSensitivityAutomatic)) },
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (input.isSensitivityAutomatic) {
                VoiceLevelMeter(reading = reading, thresholdDb = shownThreshold)
            } else {
                // As wide as the slider under it, so that the line stands over the slider's thumb.
                Row {
                    VoiceLevelMeter(reading = reading, thresholdDb = shownThreshold, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(VALUE_LABEL_GAP + VALUE_LABEL_WIDTH))
                }
            }
            if (!input.isSensitivityAutomatic) {
                val value = dragged ?: input.sensitivityDb.toFloat()
                ValueSlider(
                    value = value,
                    range = ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat()..ElementCallVoiceInput.MAX_SENSITIVITY_DB.toFloat(),
                    step = 1,
                    valueLabel = stringResource(R.string.screen_preferences_calls_decibels, value.roundToInt()),
                    contentDescription = stringResource(R.string.screen_preferences_calls_input_sensitivity),
                    onDrag = { dragged = it },
                    onRelease = {
                        dragged?.let { onChange(input.copy(sensitivityDb = it.roundToInt())) }
                        dragged = null
                    },
                )
            }
            Text(
                text = stringResource(
                    when {
                        !state.microphonePermission.permissionGranted -> R.string.screen_preferences_calls_meter_unavailable
                        !input.isSensitivityAutomatic -> R.string.screen_preferences_calls_manual_sensitivity_description
                        else -> R.string.screen_preferences_calls_meter_description
                    }
                ),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
            )
            if (!state.microphonePermission.permissionGranted) {
                OutlinedButton(
                    text = stringResource(R.string.screen_preferences_calls_allow_microphone),
                    onClick = { state.eventSink(CallVoiceInputEvent.RequestMicrophone) },
                    size = ButtonSize.Small,
                )
            }
        }
    }
}

@Composable
private fun PushToTalk(input: ElementCallVoiceInput, onChange: (ElementCallVoiceInput) -> Unit) {
    Choices(
        title = stringResource(R.string.screen_preferences_calls_push_to_talk_key),
        options = ElementCallPushToTalkKey.entries.toImmutableList(),
        selected = input.pushToTalkKey,
        label = { it.label() },
        description = stringResource(R.string.screen_preferences_calls_push_to_talk_key_description),
        onSelect = { onChange(input.copy(pushToTalkKey = it)) },
    )
    var dragged by remember { mutableStateOf<Float?>(null) }
    PreferenceCategory(title = stringResource(R.string.screen_preferences_calls_release_delay)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val value = dragged ?: input.pushToTalkReleaseDelayMs.toFloat()
            ValueSlider(
                value = value,
                range = 0f..ElementCallVoiceInput.MAX_RELEASE_DELAY_MS.toFloat(),
                step = ElementCallVoiceInput.RELEASE_DELAY_STEP_MS,
                valueLabel = stringResource(R.string.screen_preferences_calls_milliseconds, value.roundToInt()),
                contentDescription = stringResource(R.string.screen_preferences_calls_release_delay),
                onDrag = { dragged = it },
                onRelease = {
                    dragged?.let { onChange(input.copy(pushToTalkReleaseDelayMs = it.roundToInt())) }
                    dragged = null
                },
            )
            Text(
                text = stringResource(R.string.screen_preferences_calls_release_delay_description),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
        ListItem(
            content = { Text(stringResource(R.string.screen_preferences_calls_push_to_talk_sounds)) },
            trailingContent = ListItemContent.Switch(checked = input.playsPushToTalkSounds),
            onClick = { onChange(input.copy(playsPushToTalkSounds = !input.playsPushToTalkSounds)) },
        )
    }
}

/** One choice among a few, as radio rows, with what they mean under them. */
@Composable
private fun <T> Choices(
    title: String,
    options: ImmutableList<T>,
    selected: T,
    label: @Composable (T) -> String,
    description: String,
    onSelect: (T) -> Unit,
    showTopDivider: Boolean = true,
) {
    PreferenceCategory(title = title, showTopDivider = showTopDivider) {
        options.forEach { option ->
            ListItem(
                content = { Text(label(option)) },
                leadingContent = ListItemContent.RadioButton(selected = option == selected),
                onClick = { onSelect(option) },
            )
        }
        Text(
            text = description,
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** A slider in whole [step]s with its value beside it; the value is kept only once let go, as on the desktop. */
@Composable
private fun ValueSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Int,
    valueLabel: String,
    contentDescription: String,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VALUE_LABEL_GAP)) {
        // Continuous, rounded to the step: a hundred steps would draw a hundred ticks.
        Slider(
            value = value,
            onValueChange = { onDrag(((it / step).roundToInt() * step).toFloat().coerceIn(range)) },
            onValueChangeFinish = onRelease,
            valueRange = range,
            modifier = Modifier
                .weight(1f)
                .semantics { this.contentDescription = contentDescription },
        )
        Text(
            text = valueLabel,
            style = ElementTheme.typography.fontBodySmMedium,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(VALUE_LABEL_WIDTH),
        )
    }
}

/**
 * Lattice: the microphone's level from -100 dB at the start to 0 dB at the end, green while the voice goes through, and the
 * threshold on it as a line: the desktop's `LevelMeter`, in its colours. Empty with no reading.
 */
@Composable
internal fun VoiceLevelMeter(reading: MatrixRtcVoiceMeter?, thresholdDb: Float?, modifier: Modifier = Modifier) {
    val min = ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat()
    val max = ElementCallVoiceInput.MAX_SENSITIVITY_DB.toFloat()
    val levelDb = reading?.levelDb ?: min
    val eased by animateFloatAsState(
        targetValue = meterFraction(levelDb),
        animationSpec = tween(durationMillis = 60, easing = LinearEasing),
        label = "voiceLevel",
    )
    // A preview has no frames to ease over, so it shows the reading itself.
    val fraction = if (LocalInspectionMode.current) meterFraction(levelDb) else eased
    val track = ElementTheme.colors.bgSubtlePrimary
    val level = if (reading?.isOpen == true) ElementTheme.colors.iconSuccessPrimary else ElementTheme.colors.iconTertiary
    val line = ElementTheme.colors.textPrimary
    val description = stringResource(R.string.screen_preferences_calls_level)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(12.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(current = levelDb.coerceIn(min, max), range = min..max)
            },
    ) {
        val barHeight = 8.dp.toPx()
        val top = (size.height - barHeight) / 2
        val radius = CornerRadius(barHeight / 2)
        drawRoundRect(color = track, topLeft = Offset(0f, top), size = Size(size.width, barHeight), cornerRadius = radius)
        if (fraction > 0f) {
            drawRoundRect(color = level, topLeft = Offset(0f, top), size = Size(size.width * fraction, barHeight), cornerRadius = radius)
        }
        if (thresholdDb != null) {
            val lineWidth = 2.dp.toPx()
            val x = (size.width * meterFraction(thresholdDb)).coerceIn(lineWidth / 2, size.width - lineWidth / 2)
            drawRect(color = line, topLeft = Offset(x - lineWidth / 2, 0f), size = Size(lineWidth, size.height))
        }
    }
}

/** Where a level sits on the meter, -100 dB at 0 to 0 dB at 1: the desktop's `meterPercent`. */
internal fun meterFraction(db: Float): Float {
    val min = ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat()
    val max = ElementCallVoiceInput.MAX_SENSITIVITY_DB.toFloat()
    if (!db.isFinite()) return 0f
    return ((db - min) / (max - min)).coerceIn(0f, 1f)
}

private val VALUE_LABEL_WIDTH = 64.dp
private val VALUE_LABEL_GAP = 12.dp

@Composable
private fun ElementCallInputMode.label(): String = stringResource(
    when (this) {
        ElementCallInputMode.VOICE_ACTIVITY -> R.string.screen_preferences_calls_voice_activity
        ElementCallInputMode.PUSH_TO_TALK -> R.string.screen_preferences_calls_push_to_talk
    }
)

@Composable
private fun ElementCallPushToTalkKey.label(): String = stringResource(
    when (this) {
        ElementCallPushToTalkKey.NONE -> R.string.screen_preferences_calls_push_to_talk_key_none
        ElementCallPushToTalkKey.VOLUME_UP -> R.string.screen_preferences_calls_push_to_talk_key_volume_up
        ElementCallPushToTalkKey.VOLUME_DOWN -> R.string.screen_preferences_calls_push_to_talk_key_volume_down
    }
)

@Composable
private fun ElementCallNoiseSuppression.label(): String = stringResource(
    when (this) {
        ElementCallNoiseSuppression.OFF -> R.string.screen_preferences_calls_noise_suppression_off
        ElementCallNoiseSuppression.STANDARD -> R.string.screen_preferences_calls_noise_suppression_standard
    }
)

/** Lattice: the voice mode the Calls section's Voice row says it is in. */
@Composable
internal fun ElementCallVoiceInput.summary(): String = mode.label()

@PreviewsDayNight
@Composable
internal fun CallVoiceInputViewPreview(@PreviewParameter(CallVoiceInputStatePreviewParam::class) state: CallVoiceInputState) = ElementPreview {
    CallVoiceInputView(state = state, onBackClick = {})
}
