/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.textcomposer

import android.graphics.Rect
import android.view.View
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import io.element.android.libraries.designsystem.components.ExpandableBottomSheetLayout
import io.element.android.libraries.designsystem.components.rememberExpandableBottomSheetLayoutState
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.libraries.textcomposer.model.VoiceMessageState
import io.element.android.libraries.textcomposer.model.aTextEditorStateMarkdown
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.wysiwyg.display.TextDisplay
import org.junit.Test
import org.robolectric.annotation.GraphicsMode

/**
 * Lattice: the composer as it is laid out, not as its measures are worked out. The three buttons of a field of one
 * line have their centres on the field's, at the font sizes phones are set to, also when the field is taller than its
 * text; with more lines they are on the last line, also in a draft that was never one line; and so in the room's
 * bottom sheet, which gives the composer its least height.
 */
class ComposerAlignmentTest : RobolectricTest() {
    @Test
    fun `at one line the three buttons are centred on the field, at every font size`() {
        FONT_SCALES.forEach { fontScale ->
            listOf("", "Hello there").forEach { text ->
                runAndroidComposeUiTest {
                    setTextComposer(state = aTextEditorStateMarkdown(initialText = text, initialFocus = true), fontScale = fontScale)
                    assertButtonsCentredOnTheField("font scale $fontScale, text '$text'", hasText = text.isNotEmpty())
                }
            }
        }
    }

    @Test
    fun `in the room's bottom sheet the buttons are centred on the field`() {
        FONT_SCALES.forEach { fontScale ->
            runAndroidComposeUiTest {
                setTextComposer(state = aTextEditorStateMarkdown(initialText = "", initialFocus = true), fontScale = fontScale, inBottomSheet = true)
                assertButtonsCentredOnTheField("font scale $fontScale, in the bottom sheet", hasText = false)
            }
        }
    }

    @Test
    fun `a field taller than its text has the buttons in its middle, with text or without`() {
        listOf("", "Hello there").forEach { text ->
            runAndroidComposeUiTest {
                setTextComposer(state = aTextEditorStateMarkdown(initialText = text, initialFocus = true), fontScale = 1f)
                val before = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
                // As a phone's font or the system's least height for a text field can make it.
                runOnUiThread {
                    val editText = activity!!.findEditor()
                    editText.minHeight = (72 * editText.resources.displayMetrics.density).toInt()
                }
                waitForIdle()
                val field = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
                assertWithMessage("the field grew, $before to $field").that(field.height.value).isGreaterThan(before.height.value + 10f)
                assertButtonsCentredOnTheField("a tall field, text '$text'", hasText = text.isNotEmpty())
            }
        }
    }

    @Test
    fun `with several lines typed the three buttons follow the last line`() {
        runAndroidComposeUiTest {
            val state = aTextEditorStateMarkdown(initialText = "", initialFocus = true)
            setTextComposer(state = state, fontScale = 1f)
            val oneLine = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
            (state as TextEditorState.Markdown).state.insertText("One\nTwo\nThree")
            waitForIdle()
            val field = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
            assertWithMessage("three lines, field $field, one line $oneLine").that(field.height.value).isGreaterThan(oneLine.height.value * 1.5f)
            assertButtonsOnTheLastLine("typed")
        }
    }

    // The tests' own text layout breaks lines only at line breaks: this one lays out text as a phone does.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test
    fun `a long text wraps at the width of the field, and the field is as tall as its lines`() {
        runAndroidComposeUiTest {
            setTextComposer(state = aTextEditorStateMarkdown(initialText = A_LONG_TEXT, initialFocus = true), fontScale = 1f)
            val editText = activity!!.findEditor()
            val field = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
            val editTextHeight = editText.height / editText.resources.displayMetrics.density
            assertWithMessage("lines").that(editText.lineCount).isIn(2..6)
            // The field's paddings and nothing more: its height was not worked out for a text narrower than it is.
            assertWithMessage("field $field, edit text $editTextHeight").that(field.height.value - editTextHeight).isLessThan(30f)
            assertButtonsOnTheLastLine("a long text")
        }
    }

    @Test
    fun `a draft of several lines has the buttons on its last line, at every font size`() {
        FONT_SCALES.forEach { fontScale ->
            runAndroidComposeUiTest {
                // Opened with the draft: the field was never empty, nor one line.
                setTextComposer(
                    state = aTextEditorStateMarkdown(initialText = "One\nTwo\nThree", initialFocus = true),
                    fontScale = fontScale,
                    inBottomSheet = true,
                )
                assertButtonsOnTheLastLine("a draft at font scale $fontScale")
            }
        }
    }

    private fun AndroidComposeUiTest<ComponentActivity>.assertButtonsCentredOnTheField(case: String, hasText: Boolean) {
        val field = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
        buttons(hasText).forEach { (name, bounds) ->
            assertWithMessage("$name, $case, field $field, button $bounds")
                .that(bounds.centreY().toDouble())
                .isWithin(1.0)
                .of(field.centreY().toDouble())
        }
    }

    private fun AndroidComposeUiTest<ComponentActivity>.assertButtonsOnTheLastLine(case: String) {
        val lastLine = lastLineCentreInRoot()
        val field = onNodeWithTag(TestTags.composerField.value).getUnclippedBoundsInRoot()
        assertWithMessage("$case: the last line is in the lower part of the field $field").that(lastLine).isGreaterThan(field.centreY() + 10f)
        buttons(hasText = true).forEach { (name, bounds) ->
            assertWithMessage("$name, $case, last line at $lastLine, button $bounds")
                .that(bounds.centreY().toDouble())
                .isWithin(1.0)
                .of(lastLine.toDouble())
        }
    }

    /** The centre of the edit text's last line, in dp from the top of the composition, measured on the view itself. */
    private fun AndroidComposeUiTest<ComponentActivity>.lastLineCentreInRoot(): Float {
        val editText = activity!!.findEditor()
        val bounds = Rect()
        editText.getLineBounds(editText.lineCount - 1, bounds)
        val editTextLocation = IntArray(2).also { editText.getLocationInWindow(it) }
        val rootLocation = IntArray(2).also { composeRoot!!.getLocationInWindow(it) }
        val y = editTextLocation[1] - rootLocation[1] + bounds.centerY() - editText.scrollY
        return y / editText.resources.displayMetrics.density
    }

    /** The three buttons; with text, the voice message's is the send button. */
    private fun AndroidComposeUiTest<ComponentActivity>.buttons(hasText: Boolean): Map<String, DpRect> = mapOf(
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

    private fun ComponentActivity.findEditor(): EditText = window.decorView.findViewWithTag(TestTags.plainTextEditor.value)

    private var composeRoot: View? = null

    private fun AndroidComposeUiTest<ComponentActivity>.setTextComposer(state: TextEditorState, fontScale: Float, inBottomSheet: Boolean = false) {
        setContent {
            composeRoot = LocalView.current
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                if (inBottomSheet) {
                    // As the room's screen: the composer is the bottom sheet, measured at its least intrinsic height.
                    Box(Modifier.width(360.dp).height(640.dp)) {
                        ExpandableBottomSheetLayout(
                            sheetDragHandle = {},
                            bottomSheetContent = {
                                Column(Modifier.fillMaxWidth()) {
                                    AComposer(state, Modifier.fillMaxWidth().weight(1f))
                                }
                            },
                            state = rememberExpandableBottomSheetLayoutState(),
                            maxBottomSheetContentHeight = 320.dp,
                            isSwipeGestureEnabled = false,
                            content = { Box(Modifier.fillMaxSize()) },
                        )
                    }
                } else {
                    Box(Modifier.width(360.dp).height(IntrinsicSize.Min)) {
                        AComposer(state)
                    }
                }
            }
        }
    }

    @Composable
    private fun AComposer(state: TextEditorState, modifier: Modifier = Modifier) {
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
            modifier = modifier,
            onAddEmoji = {},
        )
    }

    private companion object {
        val FONT_SCALES = listOf(0.85f, 1f, 1.1f, 1.15f, 1.3f, 1.5f, 2f)
        const val A_LONG_TEXT = "Shall we meet at the station at half past six, or is that too early for everyone coming from the north?"
    }
}
