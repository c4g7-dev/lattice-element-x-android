/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Inject
class ChatSettingsPresenter(
    private val sessionPreferencesStore: SessionPreferencesStore,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
) : Presenter<ChatSettingsState> {
    @Composable
    override fun present(): ChatSettingsState {
        val linkPreviews by remember { sessionPreferencesStore.getLinkPreviewSettings() }.collectAsState(initial = null)

        fun update(change: (LinkPreviewSettings) -> LinkPreviewSettings) = sessionCoroutineScope.launch {
            val current = sessionPreferencesStore.getLinkPreviewSettings().first()
            sessionPreferencesStore.setLinkPreviewSettings(change(current))
        }

        fun handleEvent(event: ChatSettingsEvent) {
            when (event) {
                is ChatSettingsEvent.SetShowLinkPreviews -> update { it.copy(showPreviews = event.enabled) }
                is ChatSettingsEvent.SetOnlySenderLinkPreviewsInEncryptedRooms -> update { it.copy(onlySenderPreviewsInEncryptedRooms = event.enabled) }
                is ChatSettingsEvent.SetSendLinkPreviews -> update { it.copy(sendPreviews = event.enabled) }
                is ChatSettingsEvent.SetPopOutPlayingVideoOnLeave -> update { it.copy(popOutPlayingVideoOnLeave = event.enabled) }
            }
        }

        return ChatSettingsState(
            linkPreviews = linkPreviews,
            eventSink = ::handleEvent,
        )
    }
}
