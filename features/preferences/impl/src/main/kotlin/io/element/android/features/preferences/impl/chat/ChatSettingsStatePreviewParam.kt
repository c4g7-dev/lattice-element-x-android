/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.chat

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings

open class ChatSettingsStatePreviewParam : PreviewParameterProvider<ChatSettingsState> {
    override val values: Sequence<ChatSettingsState>
        get() = sequenceOf(
            aChatSettingsState(),
            aChatSettingsState(linkPreviews = LinkPreviewSettings(showPreviews = false)),
            aChatSettingsState(linkPreviews = LinkPreviewSettings(onlySenderPreviewsInEncryptedRooms = false, sendPreviews = false)),
            aChatSettingsState(linkPreviews = LinkPreviewSettings(popOutPlayingVideoOnLeave = true)),
        )
}

fun aChatSettingsState(
    linkPreviews: LinkPreviewSettings? = LinkPreviewSettings(),
    eventSink: (ChatSettingsEvent) -> Unit = {},
) = ChatSettingsState(
    linkPreviews = linkPreviews,
    eventSink = eventSink,
)
