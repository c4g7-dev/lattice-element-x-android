/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallPreferences
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.ElementCallVoiceSettings
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.features.callnative.api.NativeCallSettings
import io.element.android.features.callnative.api.NativeCallSettingsChange
import io.element.android.features.callnative.api.NativeCallSettingsState
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CallSettingsPresenterTest {
    @Test
    fun `with native calls off there is nothing to show`() = runTest {
        CallSettingsPresenter(FakeNativeCallSettings(state = null)).test {
            assertThat(awaitItem().voice).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the microphone and deafen are shown as the call component keeps them`() = runTest {
        val settings = FakeNativeCallSettings(state = aNativeCallSettingsState(ElementCallVoiceSettings(isMicrophoneMuted = true, isDeafened = true)))
        CallSettingsPresenter(settings).test {
            val shown = consumeItemsUntilPredicate { it.voice != null }.last()
            assertThat(shown.voice).isEqualTo(CallVoiceState(isMicrophoneMuted = true, isDeafened = true))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the switches change the microphone and deafen`() = runTest {
        val settings = FakeNativeCallSettings(state = aNativeCallSettingsState(ElementCallVoiceSettings()))
        CallSettingsPresenter(settings).test {
            val state = consumeItemsUntilPredicate { it.voice != null }.last()
            state.eventSink(CallSettingsEvent.SetMicrophoneMuted(true))
            state.eventSink(CallSettingsEvent.SetDeafened(true))
            assertThat(settings.changes).containsExactly(
                NativeCallSettingsChange.MicrophoneMuted(true),
                NativeCallSettingsChange.Deafened(true),
            ).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }
}

class CallPreferencesPresenterTest {
    @Test
    fun `Lattice - the Calls section shows the call's preferences, and its choices reach the call component`() = runTest {
        val preferences = ElementCallPreferences.DEFAULT.copy(
            stageLayout = ElementCallStageLayout.EQUAL_GRID,
            aloneTimeout = ElementCallAloneTimeout.TEN_MINUTES,
            cameraResolution = MatrixRtcCameraResolution.FULL_HD_1080P,
        )
        val settings = FakeNativeCallSettings(state = aNativeCallSettingsState(preferences = preferences))
        CallSettingsPresenter(settings).test {
            val state = consumeItemsUntilPredicate { it.preferences != null }.last()
            assertThat(state.preferences).isEqualTo(
                CallPreferencesState(
                    stageLayout = ElementCallStageLayout.EQUAL_GRID,
                    aloneTimeout = ElementCallAloneTimeout.TEN_MINUTES,
                    cameraResolution = MatrixRtcCameraResolution.FULL_HD_1080P,
                    voiceInput = ElementCallVoiceInput.DEFAULT,
                )
            )
            state.eventSink(CallSettingsEvent.SetStageLayout(ElementCallStageLayout.AUTOMATIC))
            state.eventSink(CallSettingsEvent.SetAloneTimeout(ElementCallAloneTimeout.NEVER))
            state.eventSink(CallSettingsEvent.SetCameraResolution(MatrixRtcCameraResolution.HD_720P))
            assertThat(settings.changes).containsExactly(
                NativeCallSettingsChange.StageLayout(ElementCallStageLayout.AUTOMATIC),
                NativeCallSettingsChange.AloneTimeout(ElementCallAloneTimeout.NEVER),
                NativeCallSettingsChange.CameraResolution(MatrixRtcCameraResolution.HD_720P),
            ).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Lattice - with native calls off there is no Calls section`() = runTest {
        CallSettingsPresenter(FakeNativeCallSettings(state = null)).test {
            assertThat(awaitItem().preferences).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }
}

internal fun aNativeCallSettingsState(
    voice: ElementCallVoiceSettings = ElementCallVoiceSettings(),
    preferences: ElementCallPreferences = ElementCallPreferences.DEFAULT,
) = NativeCallSettingsState(voice = voice, preferences = preferences)

internal class FakeNativeCallSettings(state: NativeCallSettingsState?) : NativeCallSettings {
    override val state = MutableStateFlow(state)
    val changes = mutableListOf<NativeCallSettingsChange>()

    override fun change(change: NativeCallSettingsChange) {
        changes += change
    }

    /** Lattice: what the level meter reads, set by a test. */
    val voiceMeterReadings = MutableStateFlow<MatrixRtcVoiceMeter?>(null)

    /** Lattice: how many times a meter was asked for. */
    var voiceMeterRequests = 0
        private set

    override fun voiceMeter(): Flow<MatrixRtcVoiceMeter?> {
        voiceMeterRequests++
        return voiceMeterReadings
    }
}
