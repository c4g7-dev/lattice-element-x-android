/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import org.junit.Test

class MediaUploadTest {
    @Test
    fun `an upload that says how far it is shows it`() {
        val upload = LocalEventSendState.Sending.MediaWithProgress(index = 0, progress = 250, total = 1000).toMediaUpload()
        assertThat(upload).isEqualTo(MediaUpload.Uploading(progress = 0.25f))
    }

    @Test
    fun `an upload that has not said how far it is, or of unknown size, shows a spinner`() {
        assertThat(LocalEventSendState.Sending.Event.toMediaUpload()).isEqualTo(MediaUpload.Uploading(progress = null))
        val unknownSize = LocalEventSendState.Sending.MediaWithProgress(index = 0, progress = 10, total = 0).toMediaUpload()
        assertThat(unknownSize).isEqualTo(MediaUpload.Uploading(progress = null))
    }

    @Test
    fun `more than the whole is shown as the whole`() {
        val upload = LocalEventSendState.Sending.MediaWithProgress(index = 0, progress = 1200, total = 1000).toMediaUpload()
        assertThat(upload).isEqualTo(MediaUpload.Uploading(progress = 1f))
    }

    @Test
    fun `every kind of failure offers to send it again`() {
        assertThat(LocalEventSendState.Failed.Unknown("Network error").toMediaUpload()).isEqualTo(MediaUpload.Failed)
        assertThat(LocalEventSendState.Failed.MissingMediaContent.toMediaUpload()).isEqualTo(MediaUpload.Failed)
        assertThat(LocalEventSendState.Failed.SendingFromUnverifiedDevice.toMediaUpload()).isEqualTo(MediaUpload.Failed)
    }

    @Test
    fun `a sent event, or one that is not a local echo, shows nothing`() {
        assertThat(LocalEventSendState.Sent(EventId("\$sent")).toMediaUpload()).isNull()
        assertThat((null as LocalEventSendState?).toMediaUpload()).isNull()
    }
}
