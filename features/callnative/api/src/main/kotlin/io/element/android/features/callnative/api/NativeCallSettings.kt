/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.api

import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallPreferences
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.ElementCallVoiceSettings
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: the user's own call settings for this session, read and changed with or without a call, as the desktop has
 * them in its user panel and its settings: the microphone and deafen every call joins with, and the call's preferences.
 *
 * The call component keeps them on the device: a running call takes a change at once, the next call joins with it.
 */
interface NativeCallSettings {
    /** The settings as they stand, or null while native calls are off, when there is nothing to show. */
    val state: Flow<NativeCallSettingsState?>

    /** Changes one setting. */
    fun change(change: NativeCallSettingsChange)

    /**
     * The microphone's level as the voice gate hears it: the running call's, or outside a call a capture of its own, open
     * while this is collected. Null while native calls are off, or where the microphone may not be used.
     */
    fun voiceMeter(): Flow<MatrixRtcVoiceMeter?>
}

/** What [NativeCallSettings.state] says. */
data class NativeCallSettingsState(
    /** The microphone and deafen: the running call's, or what the next call joins with. */
    val voice: ElementCallVoiceSettings,
    val preferences: ElementCallPreferences,
)

/** One change to the user's call settings. */
sealed interface NativeCallSettingsChange {
    /** Unmuting while deafened undeafens too, as the call's own button does. */
    data class MicrophoneMuted(val muted: Boolean) : NativeCallSettingsChange

    /** Deafening mutes the microphone; undeafening puts it back as it was. */
    data class Deafened(val deafened: Boolean) : NativeCallSettingsChange

    /** How long a call in a direct chat waits alone before it is left; a running wait restarts with it. */
    data class AloneTimeout(val timeout: ElementCallAloneTimeout) : NativeCallSettingsChange

    /** How the call's stage arranges its tiles; a running call changes at once. */
    data class StageLayout(val layout: ElementCallStageLayout) : NativeCallSettingsChange

    /** The size the camera is sent at, from the next call. */
    data class CameraResolution(val resolution: MatrixRtcCameraResolution) : NativeCallSettingsChange

    /** Voice activity or push to talk, the sensitivity and noise suppression; a running call takes them at once. */
    data class VoiceInput(val input: ElementCallVoiceInput) : NativeCallSettingsChange
}
