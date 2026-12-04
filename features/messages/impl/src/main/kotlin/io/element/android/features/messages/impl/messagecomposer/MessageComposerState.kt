/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2022-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import androidx.compose.runtime.Stable
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.emoji.api.picker.EmojiPickerState
import io.element.android.libraries.textcomposer.mentions.ResolvedSuggestion
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.wysiwyg.display.TextDisplay
import kotlinx.collections.immutable.ImmutableList

@Stable
data class MessageComposerState(
    val textEditorState: TextEditorState,
    val isFullScreen: Boolean,
    val mode: MessageComposerMode,
    val isInThreadTimeline: Boolean,
    val showAttachmentSourcePicker: Boolean,
    val emojiPickerState: ComposerEmojiPickerState,
    val showTextFormatting: Boolean,
    val canShareLocation: Boolean,
    val suggestions: ImmutableList<ResolvedSuggestion>,
    val resolveMentionDisplay: (String, String) -> TextDisplay,
    val resolveAtRoomMentionDisplay: () -> TextDisplay,
    val slashCommandAction: AsyncAction<Unit>,
    /** Lattice: the items in the attachment tray, sent with the next message. */
    val attachments: ImmutableList<ComposerAttachment>,
    val eventSink: (MessageComposerEvent) -> Unit,
) {
    /** Lattice: whether the send button sends the attachment tray, also without text. */
    val canSendAttachments: Boolean get() = !mode.isEditing && attachments.any { it.canBeSent }
}

sealed interface ComposerEmojiPickerState {
    data object Hidden : ComposerEmojiPickerState
    data object Loading : ComposerEmojiPickerState
    data class Shown(val state: EmojiPickerState) : ComposerEmojiPickerState
}
