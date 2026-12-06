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
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ChatSettingsPresenterTest {
    @Test
    fun `present - the link previews are all on by default`() = runTest {
        val presenter = ChatSettingsPresenter(InMemorySessionPreferencesStore(), backgroundScope)
        presenter.test {
            assertThat(awaitItem().linkPreviews).isNull()
            assertThat(awaitItem().linkPreviews).isEqualTo(
                LinkPreviewSettings(showPreviews = true, onlySenderPreviewsInEncryptedRooms = true, sendPreviews = true)
            )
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
