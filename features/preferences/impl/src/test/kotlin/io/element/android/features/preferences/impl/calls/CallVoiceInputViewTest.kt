/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.preferences.impl.calls

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.features.preferences.impl.R
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.assertNoNodeWithText
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

/** Lattice: Settings, Calls, Voice: each choice goes to the call component. */
class CallVoiceInputViewTest : RobolectricTest() {
    @Test
    fun `choosing push to talk sends it`() = runAndroidComposeUiTest {
        val events = EventsRecorder<CallVoiceInputEvent>()
        setView(aCallVoiceInputState(eventSink = events))
        clickOnText(R.string.screen_preferences_calls_push_to_talk)
        events.assertSingle(CallVoiceInputEvent.SetVoiceInput(ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK)))
    }

    @Test
    fun `push to talk shows its key and its delay in place of the sensitivity`() = runAndroidComposeUiTest {
        setView(
            aCallVoiceInputState(
                input = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK),
                eventSink = EventsRecorder(expectEvents = false),
            )
        )
        assertNodeWithTextExists(R.string.screen_preferences_calls_push_to_talk_key)
        assertNodeWithTextExists(R.string.screen_preferences_calls_release_delay)
        assertNoNodeWithText(R.string.screen_preferences_calls_auto_sensitivity)
    }

    @Test
    fun `the sensitivity set by hand is a switch away`() = runAndroidComposeUiTest {
        val events = EventsRecorder<CallVoiceInputEvent>()
        setView(aCallVoiceInputState(eventSink = events))
        clickOnText(R.string.screen_preferences_calls_auto_sensitivity)
        events.assertSingle(CallVoiceInputEvent.SetVoiceInput(ElementCallVoiceInput.DEFAULT.copy(isSensitivityAutomatic = false)))
    }

    @Test
    fun `without the microphone, the meter offers to ask for it`() = runAndroidComposeUiTest {
        val events = EventsRecorder<CallVoiceInputEvent>()
        setView(aCallVoiceInputState(reading = null, isMicrophoneGranted = false, eventSink = events))
        clickOnText(R.string.screen_preferences_calls_allow_microphone)
        events.assertSingle(CallVoiceInputEvent.RequestMicrophone)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.assertNodeWithTextExists(res: Int) {
        onNodeWithText(activity!!.getString(res)).assertExists()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.clickOnText(res: Int) {
        val text = activity!!.getString(res)
        onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setView(state: CallVoiceInputState) {
        setContent { CallVoiceInputView(state = state, onBackClick = EnsureNeverCalled()) }
    }
}
