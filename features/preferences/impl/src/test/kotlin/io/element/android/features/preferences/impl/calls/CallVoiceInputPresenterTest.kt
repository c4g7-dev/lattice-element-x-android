/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallPreferences
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.features.callnative.api.NativeCallSettingsChange
import io.element.android.libraries.permissions.test.FakePermissionsPresenter
import io.element.android.libraries.permissions.test.FakePermissionsPresenterFactory
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Lattice: Settings, Calls, Voice, over the call component's settings. */
class CallVoiceInputPresenterTest {
    private val pushToTalk = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK)

    @Test
    fun `with native calls off there is nothing to show`() = runTest {
        createCallVoiceInputPresenter(FakeNativeCallSettings(state = null)).test {
            assertThat(awaitItem().input).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the settings are the call component's, and a change goes to it`() = runTest {
        val settings = FakeNativeCallSettings(state = aNativeCallSettingsState(preferences = ElementCallPreferences.DEFAULT.copy(voiceInput = pushToTalk)))
        createCallVoiceInputPresenter(settings).test {
            val state = consumeItemsUntilPredicate { it.input != null }.last()
            assertThat(state.input).isEqualTo(pushToTalk)

            state.eventSink(CallVoiceInputEvent.SetVoiceInput(ElementCallVoiceInput.DEFAULT))
            assertThat(settings.changes).containsExactly(NativeCallSettingsChange.VoiceInput(ElementCallVoiceInput.DEFAULT))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the meter is the call component's, asked for again once the microphone may be used`() = runTest {
        val settings = FakeNativeCallSettings(state = aNativeCallSettingsState())
        val permission = FakePermissionsPresenter()
        createCallVoiceInputPresenter(settings, permission).test {
            val state = consumeItemsUntilPredicate { it.input != null }.last()
            assertThat(state.microphonePermission.permissionGranted).isFalse()
            val reading = MatrixRtcVoiceMeter(levelDb = -30f, isOpen = true, thresholdDb = -44f, noiseFloorDb = -58f)
            settings.voiceMeterReadings.value = reading
            assertThat(state.voiceMeter.first()).isEqualTo(reading)
            assertThat(settings.voiceMeterRequests).isEqualTo(1)

            state.eventSink(CallVoiceInputEvent.RequestMicrophone)
            permission.setPermissionGranted()
            val granted = consumeItemsUntilPredicate { it.microphonePermission.permissionGranted }.last()
            // Asked for anew: the fake gives the same readings, a real one opens the microphone now that it may.
            assertThat(settings.voiceMeterRequests).isEqualTo(2)
            assertThat(granted.voiceMeter.first()).isEqualTo(reading)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `asking for the microphone asks Android`() = runTest {
        val permission = FakePermissionsPresenter()
        createCallVoiceInputPresenter(FakeNativeCallSettings(state = aNativeCallSettingsState()), permission).test {
            val state = consumeItemsUntilPredicate { it.input != null }.last()
            state.eventSink(CallVoiceInputEvent.RequestMicrophone)
            assertThat(consumeItemsUntilPredicate { it.microphonePermission.permissionAlreadyAsked }.last().microphonePermission.permissionAlreadyAsked)
                .isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun createCallVoiceInputPresenter(
        settings: FakeNativeCallSettings,
        permission: FakePermissionsPresenter = FakePermissionsPresenter(),
    ) = CallVoiceInputPresenter(
        nativeCallSettings = settings,
        permissionsPresenterFactory = FakePermissionsPresenterFactory(permission),
    )
}
