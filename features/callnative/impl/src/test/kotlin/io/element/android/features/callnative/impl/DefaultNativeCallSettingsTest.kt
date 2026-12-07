/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallPreferences
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.ElementCallVoiceSettings
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.call.test.FakeElementCallController
import io.element.android.features.callnative.api.NativeCallSettingsChange
import io.element.android.features.callnative.api.NativeCallSettingsState
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultNativeCallSettingsTest {
    @Test
    fun `with native calls off there are no call settings, and no controller is built for them`() = runTest {
        val controllers = FakeElementCallControllers(FakeElementCallController())
        val settings = settings(controllers, isNativeCallEnabled = false)

        assertThat(settings.state.first()).isNull()
        assertThat(controllers.requestedSessions).isEmpty()
    }

    @Test
    fun `the settings are the controller's voice and preferences, without a call`() = runTest {
        val controller = FakeElementCallController()
        controller.voiceSettings.value = ElementCallVoiceSettings(isMicrophoneMuted = true)
        val settings = settings(FakeElementCallControllers(controller))

        assertThat(settings.state.first()).isEqualTo(
            NativeCallSettingsState(voice = ElementCallVoiceSettings(isMicrophoneMuted = true), preferences = ElementCallPreferences.DEFAULT),
        )
    }

    @Test
    fun `a session without a controller has no call settings`() = runTest {
        assertThat(settings(FakeElementCallControllers(controller = null)).state.first()).isNull()
    }

    @Test
    fun `the microphone and deafen are changed through the controller`() = runTest {
        val controller = FakeElementCallController()
        val settings = settings(FakeElementCallControllers(controller))

        settings.change(NativeCallSettingsChange.MicrophoneMuted(true))
        settings.change(NativeCallSettingsChange.Deafened(true))
        runCurrent()

        assertThat(controller.microphoneMutedCalls).containsExactly(true)
        assertThat(controller.deafenedCalls).containsExactly(true)
    }

    @Test
    fun `Lattice - the layout, the alone timeout and the camera's size are changed through the controller`() = runTest {
        val controller = FakeElementCallController()
        val settings = settings(FakeElementCallControllers(controller))

        settings.change(NativeCallSettingsChange.StageLayout(ElementCallStageLayout.EQUAL_GRID))
        settings.change(NativeCallSettingsChange.AloneTimeout(ElementCallAloneTimeout.NEVER))
        settings.change(NativeCallSettingsChange.CameraResolution(MatrixRtcCameraResolution.FULL_HD_1080P))
        runCurrent()

        assertThat(controller.preferences.value.stageLayout).isEqualTo(ElementCallStageLayout.EQUAL_GRID)
        assertThat(controller.preferences.value.aloneTimeout).isEqualTo(ElementCallAloneTimeout.NEVER)
        assertThat(controller.preferences.value.cameraResolution).isEqualTo(MatrixRtcCameraResolution.FULL_HD_1080P)
    }

    @Test
    fun `Lattice - the voice settings are changed through the controller, and read with the preferences`() = runTest {
        val controller = FakeElementCallController()
        val settings = settings(FakeElementCallControllers(controller))
        val pushToTalk = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK, pushToTalkKey = ElementCallPushToTalkKey.VOLUME_UP)

        settings.change(NativeCallSettingsChange.VoiceInput(pushToTalk))
        runCurrent()

        assertThat(controller.preferences.value.voiceInput).isEqualTo(pushToTalk)
        assertThat(settings.state.first()?.preferences?.voiceInput).isEqualTo(pushToTalk)
    }

    @Test
    fun `Lattice - the level meter is the controller's, read while collected`() = runTest {
        val controller = FakeElementCallController()
        val settings = settings(FakeElementCallControllers(controller))
        val reading = MatrixRtcVoiceMeter(levelDb = -32f, isOpen = true, thresholdDb = -46f, noiseFloorDb = -60f)
        controller.voiceMeterReadings.value = reading

        assertThat(settings.voiceMeter().first()).isEqualTo(reading)
        assertThat(controller.voiceMeterCollectors).isEqualTo(0)
    }

    @Test
    fun `Lattice - with native calls off there is no meter, and nothing listens`() = runTest {
        val controllers = FakeElementCallControllers(FakeElementCallController())
        assertThat(settings(controllers, isNativeCallEnabled = false).voiceMeter().first()).isNull()
        assertThat(controllers.requestedSessions).isEmpty()
    }

    private fun TestScope.settings(controllers: FakeElementCallControllers, isNativeCallEnabled: Boolean = true) = DefaultNativeCallSettings(
        client = FakeMatrixClient(sessionId = A_SESSION_ID),
        controllers = controllers,
        featureFlagService = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.NativeCall.key to isNativeCallEnabled)),
        sessionCoroutineScope = backgroundScope,
    )
}
