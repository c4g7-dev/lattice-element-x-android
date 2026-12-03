/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.textcomposer

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.libraries.textcomposer.model.VoiceMessageState
import io.element.android.libraries.textcomposer.model.aTextEditorStateMarkdown
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.wysiwyg.display.TextDisplay
import org.junit.Test

/**
 * InterCom: the composer as it is laid out, not as its measures are worked out: the three buttons of a field of one
 * line have their centres on the field's, at the font sizes phones are set to, and on its last line with more.
 */
class ComposerAlignmentTest : RobolectricTest() {
    @Test
    fun `at one line the three buttons are centred on the field, at every font size`() {
        FONT_SCALES.forEach { fontScale ->
            runAndroidComposeUiTest {
                setTextComposer(state = aTextEditorStateMarkdown(initialText = "", initialFocus = true), fontScale = fontScale)
                val field = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
                buttons().forEach { (name, bounds) ->
                    assertWithMessage("$name at font scale $fontScale, field $field, button $bounds")
                        .that(bounds.centreY().toDouble())
                        .isWithin(1.0)
                        .of(field.centreY().toDouble())
                }
            }
        }
    }

    @Test
    fun `with several lines the three buttons stay on the last line`() {
        runAndroidComposeUiTest {
            val state = aTextEditorStateMarkdown(initialText = "", initialFocus = true)
            setTextComposer(state = state, fontScale = 1f)
            val oneLine = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
            (state as TextEditorState.Markdown).state.insertText("One\nTwo\nThree")
            waitForIdle()
            val field = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
            assertWithMessage("three lines, field $field, one line $oneLine").that(field.height.value).isGreaterThan(oneLine.height.value * 1.5f)
            // The centre of the last line: as far above the field's bottom as the centre of a field of one line.
            val lastLine = (field.bottom - oneLine.height / 2).value
            buttons(hasText = true).forEach { (name, bounds) ->
                assertWithMessage("$name, field $field, button $bounds")
                    .that(bounds.centreY().toDouble())
                    .isWithin(1.0)
                    .of(lastLine.toDouble())
            }
        }
    }

    /** The three buttons; with text, the voice message's is the send button. */
    private fun AndroidComposeUiTest<ComponentActivity>.buttons(hasText: Boolean = false): Map<String, DpRect> = mapOf(
        "attachment" to onNodeWithContentDescription(getString(R.string.rich_text_editor_a11y_add_attachment)).getUnclippedBoundsInRoot(),
        if (hasText) {
            "send" to onNodeWithContentDescription(getString(CommonStrings.action_send_message)).getUnclippedBoundsInRoot()
        } else {
            "voice" to onNodeWithContentDescription(getString(CommonStrings.a11y_voice_message_record)).getUnclippedBoundsInRoot()
        },
        "emoji" to onNodeWithContentDescription(getString(R.string.rich_text_editor_a11y_add_emoji)).getUnclippedBoundsInRoot(),
    )

    private fun DpRect.centreY(): Float = ((top + bottom) / 2).value

    private fun AndroidComposeUiTest<ComponentActivity>.getString(resId: Int): String = activity!!.getString(resId)

    private fun AndroidComposeUiTest<ComponentActivity>.setTextComposer(state: TextEditorState, fontScale: Float) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.width(360.dp).height(IntrinsicSize.Min)) {
                    TextComposer(
                        state = state,
                        voiceMessageState = VoiceMessageState.Idle,
                        composerMode = MessageComposerMode.Normal,
                        onRequestFocus = {},
                        onSendMessage = {},
                        onResetComposerMode = {},
                        onAddAttachment = {},
                        onDismissTextFormatting = {},
                        onVoiceRecorderEvent = {},
                        onVoicePlayerEvent = {},
                        onSendVoiceMessage = {},
                        onDeleteVoiceMessage = {},
                        onError = {},
                        onTyping = {},
                        onReceiveSuggestion = {},
                        onSelectRichContent = null,
                        resolveMentionDisplay = { _, _ -> TextDisplay.Plain },
                        resolveAtRoomMentionDisplay = { TextDisplay.Plain },
                        onAddEmoji = {},
                    )
                }
            }
        }
    }

    private companion object {
        val FONT_SCALES = listOf(0.85f, 1f, 1.1f, 1.15f, 1.3f, 1.5f, 2f)
    }
}
