/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.share.impl

import android.net.Uri
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.share.api.ShareIntentData
import io.element.android.features.share.api.UriToShare
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultSharedMediaInboxTest {
    private val first = UriToShare(mockk<Uri>(), MimeTypes.Jpeg)
    private val second = UriToShare(mockk<Uri>(), MimeTypes.Pdf)

    @Test
    fun `media left for a room are taken by its composer, once`() = runTest {
        val inbox = DefaultSharedMediaInbox()
        inbox.deliver(A_SESSION_ID, A_ROOM_ID, ShareIntentData.Uris(text = "Hello", uris = listOf(first)))
        inbox.receive(A_SESSION_ID, A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(ShareIntentData.Uris(text = "Hello", uris = listOf(first)))
            expectNoEvents()
        }
        // Taken: another composer of the room finds nothing.
        inbox.receive(A_SESSION_ID, A_ROOM_ID).test {
            expectNoEvents()
        }
    }

    @Test
    fun `media delivered while the composer is open reach it`() = runTest {
        val inbox = DefaultSharedMediaInbox()
        inbox.receive(A_SESSION_ID, A_ROOM_ID).test {
            expectNoEvents()
            inbox.deliver(A_SESSION_ID, A_ROOM_ID, ShareIntentData.Uris(text = null, uris = listOf(second)))
            assertThat(awaitItem().uris).containsExactly(second)
        }
    }

    @Test
    fun `two shares into the same room wait together, the texts one under the other`() = runTest {
        val inbox = DefaultSharedMediaInbox()
        inbox.deliver(A_SESSION_ID, A_ROOM_ID, ShareIntentData.Uris(text = "One", uris = listOf(first)))
        inbox.deliver(A_SESSION_ID, A_ROOM_ID, ShareIntentData.Uris(text = "Two", uris = listOf(second)))
        inbox.receive(A_SESSION_ID, A_ROOM_ID).test {
            assertThat(awaitItem()).isEqualTo(ShareIntentData.Uris(text = "One\nTwo", uris = listOf(first, second)))
        }
    }

    @Test
    fun `other rooms and other sessions do not take them`() = runTest {
        val inbox = DefaultSharedMediaInbox()
        inbox.deliver(A_SESSION_ID, A_ROOM_ID, ShareIntentData.Uris(text = null, uris = listOf(first)))
        inbox.receive(A_SESSION_ID, A_ROOM_ID_2).test { expectNoEvents() }
        inbox.receive(A_SESSION_ID_2, A_ROOM_ID).test { expectNoEvents() }
        inbox.receive(A_SESSION_ID, A_ROOM_ID).test {
            assertThat(awaitItem().uris).containsExactly(first)
        }
    }
}
