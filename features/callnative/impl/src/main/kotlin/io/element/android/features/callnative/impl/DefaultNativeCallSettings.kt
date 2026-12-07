/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.impl

import dev.zacsweers.metro.ContributesBinding
import io.element.android.call.api.ElementCallController
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.features.callnative.api.NativeCallSettings
import io.element.android.features.callnative.api.NativeCallSettingsChange
import io.element.android.features.callnative.api.NativeCallSettingsState
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Lattice: the session's call settings, through its call controller. The controller is built for them when there is
 * none yet: building it loads nothing native, and the settings are the call component's to keep.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@ContributesBinding(SessionScope::class)
class DefaultNativeCallSettings(
    private val client: MatrixClient,
    private val controllers: ElementCallControllers,
    private val featureFlagService: FeatureFlagService,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : NativeCallSettings {
    override val state: Flow<NativeCallSettingsState?> = featureFlagService.isFeatureEnabledFlow(FeatureFlags.NativeCall)
        .flatMapLatest { isEnabled ->
            if (isEnabled) {
                flow { emit(controllers.getOrBuild(client.sessionId)) }.flatMapLatest { controller -> controller?.settings() ?: flowOf(null) }
            } else {
                flowOf(null)
            }
        }

    override fun change(change: NativeCallSettingsChange) {
        sessionCoroutineScope.launch {
            val controller = controllers.getOrBuild(client.sessionId)
            if (controller == null) {
                Timber.w("NativeCall: no call controller for ${client.sessionId}, the call settings are left as they are")
                return@launch
            }
            when (change) {
                is NativeCallSettingsChange.MicrophoneMuted -> controller.setMicrophoneMuted(change.muted)
                is NativeCallSettingsChange.Deafened -> controller.setDeafened(change.deafened)
                is NativeCallSettingsChange.AloneTimeout -> controller.setAloneTimeout(change.timeout)
                is NativeCallSettingsChange.StageLayout -> controller.setStageLayout(change.layout)
                is NativeCallSettingsChange.CameraResolution -> controller.setCameraResolution(change.resolution)
                is NativeCallSettingsChange.VoiceInput -> controller.setVoiceInput(change.input)
            }
        }
    }

    override fun voiceMeter(): Flow<MatrixRtcVoiceMeter?> = featureFlagService.isFeatureEnabledFlow(FeatureFlags.NativeCall)
        .flatMapLatest { isEnabled ->
            if (isEnabled) {
                flow { emit(controllers.getOrBuild(client.sessionId)) }.flatMapLatest { controller -> controller?.voiceMeter() ?: flowOf(null) }
            } else {
                flowOf(null)
            }
        }

    private fun ElementCallController.settings(): Flow<NativeCallSettingsState> =
        combine(voiceSettings, preferences) { voice, preferences -> NativeCallSettingsState(voice = voice, preferences = preferences) }
}
