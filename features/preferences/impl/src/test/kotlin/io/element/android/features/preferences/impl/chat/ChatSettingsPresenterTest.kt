/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.chat

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ChatSettingsPresenterTest {
    @Test
    fun `present - the link previews are all on by default, and a playing video does not pop out on leaving its chat`() = runTest {
        val presenter = ChatSettingsPresenter(InMemorySessionPreferencesStore(), backgroundScope)
        presenter.test {
            assertThat(awaitItem().linkPreviews).isNull()
            assertThat(awaitItem().linkPreviews).isEqualTo(
                LinkPreviewSettings(showPreviews = true, onlySenderPreviewsInEncryptedRooms = true, sendPreviews = true, popOutPlayingVideoOnLeave = false)
            )
        }
    }

    @Test
    fun `present - the pop-out of a playing video on leaving its chat goes on and off, and is kept`() = runTest {
        val store = InMemorySessionPreferencesStore()
        val presenter = ChatSettingsPresenter(store, backgroundScope)
        presenter.test {
            skipItems(1)
            val state = awaitItem()
            state.eventSink(ChatSettingsEvent.SetPopOutPlayingVideoOnLeave(true))
            assertThat(awaitItem().linkPreviews).isEqualTo(LinkPreviewSettings(popOutPlayingVideoOnLeave = true))
            assertThat(store.getLinkPreviewSettings().first().popOutPlayingVideoOnLeave).isTrue()
            state.eventSink(ChatSettingsEvent.SetPopOutPlayingVideoOnLeave(false))
            assertThat(awaitItem().linkPreviews).isEqualTo(LinkPreviewSettings())
        }
    }

    @Test
    fun `present - each switch changes its setting only`() = runTest {
        val store = InMemorySessionPreferencesStore()
        val presenter = ChatSettingsPresenter(store, backgroundScope)
        presenter.test {
            skipItems(1)
            val state = awaitItem()
            state.eventSink(ChatSettingsEvent.SetOnlySenderLinkPreviewsInEncryptedRooms(false))
            assertThat(awaitItem().linkPreviews).isEqualTo(LinkPreviewSettings(onlySenderPreviewsInEncryptedRooms = false))
            state.eventSink(ChatSettingsEvent.SetSendLinkPreviews(false))
            assertThat(awaitItem().linkPreviews).isEqualTo(LinkPreviewSettings(onlySenderPreviewsInEncryptedRooms = false, sendPreviews = false))
            state.eventSink(ChatSettingsEvent.SetShowLinkPreviews(false))
            assertThat(awaitItem().linkPreviews).isEqualTo(
                LinkPreviewSettings(showPreviews = false, onlySenderPreviewsInEncryptedRooms = false, sendPreviews = false)
            )
        }
    }
}
