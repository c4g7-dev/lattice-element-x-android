/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.mediaviewer.api.MediaInfo
import io.element.android.libraries.mediaviewer.api.aPdfMediaInfo
import io.element.android.libraries.mediaviewer.api.aVideoMediaInfo
import io.element.android.libraries.mediaviewer.api.anImageMediaInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.mockk.mockk
import org.junit.Test

class ComposerAttachmentTrayTest {
    private val tray = ComposerAttachmentTray()

    @Test
    fun `a file larger than the server takes is marked at once`() {
        // The PDF is 23 MB.
        val attachment = tray.add(aLocalMedia(aPdfMediaInfo()), sendAsFile = true, maxUploadSize = 10_000_000)
        assertThat(attachment.status).isEqualTo(ComposerAttachmentStatus.TooLarge(10_000_000))
        assertThat(attachment.canBeSent).isFalse()
    }

    @Test
    fun `a picture or a video is measured once made smaller, unless it is sent as a file`() {
        // The picture is 4 MB.
        assertThat(tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = 1_000).status)
            .isEqualTo(ComposerAttachmentStatus.Ready)
        assertThat(tray.add(aLocalMedia(aVideoMediaInfo()), sendAsFile = false, maxUploadSize = 1_000).status)
            .isEqualTo(ComposerAttachmentStatus.Ready)
        assertThat(tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = true, maxUploadSize = 1_000).status)
            .isEqualTo(ComposerAttachmentStatus.TooLarge(1_000))
    }

    @Test
    fun `without a known limit nothing is marked`() {
        assertThat(tray.add(aLocalMedia(aPdfMediaInfo()), sendAsFile = true, maxUploadSize = null).status)
            .isEqualTo(ComposerAttachmentStatus.Ready)
    }

    @Test
    fun `items keep the order they were picked in, with ids of their own`() {
        val first = tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = null)
        val second = tray.add(aLocalMedia(aPdfMediaInfo()), sendAsFile = true, maxUploadSize = null)
        assertThat(tray.items).containsExactly(first, second).inOrder()
        assertThat(first.id).isNotEqualTo(second.id)
        assertThat(first.isImage).isTrue()
        assertThat(second.isImage).isFalse()
    }

    @Test
    fun `an item being sent cannot be removed`() {
        val attachment = tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = null)
        tray.setStatus(listOf(attachment.id), ComposerAttachmentStatus.Uploading())
        assertThat(tray.remove(attachment.id)).isNull()
        tray.setStatus(listOf(attachment.id), ComposerAttachmentStatus.Failed)
        assertThat(tray.remove(attachment.id)?.id).isEqualTo(attachment.id)
        assertThat(tray.items).isEmpty()
    }

    @Test
    fun `the status changes only for the items given`() {
        val first = tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = null)
        val second = tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = null)
        tray.setStatus(listOf(second.id), ComposerAttachmentStatus.Processing)
        assertThat(tray.items.map { it.status }).containsExactly(ComposerAttachmentStatus.Ready, ComposerAttachmentStatus.Processing).inOrder()
        tray.removeSent(listOf(first.id))
        assertThat(tray.items.map { it.id }).containsExactly(second.id)
    }

    @Test
    fun `a picture is shown as one`() {
        val png = anImageMediaInfo().copy(mimeType = MimeTypes.Png)
        assertThat(ComposerAttachment(id = 0, localMedia = aLocalMedia(png), sendAsFile = true).isImage).isTrue()
        assertThat(ComposerAttachment(id = 1, localMedia = aLocalMedia(aPdfMediaInfo()), sendAsFile = true).isImage).isFalse()
    }

    private fun aLocalMedia(info: MediaInfo) = LocalMedia(uri = mockk(), info = info)

    @Test
    fun `the upload of a gallery shows how far each of its pictures is, by the percent`() {
        val first = tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = null)
        val second = tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = null)
        tray.setStatus(listOf(first.id, second.id), ComposerAttachmentStatus.Uploading())
        val reporter = UploadProgressReporter(listOf(first.id, second.id), tray)

        reporter.report(index = 0, progress = 0.426f)
        reporter.report(index = 1, progress = 1.5f)

        assertThat(tray.statusOf(first.id)).isEqualTo(ComposerAttachmentStatus.Uploading(0.42f))
        assertThat(tray.statusOf(second.id)).isEqualTo(ComposerAttachmentStatus.Uploading(1f))
    }

    @Test
    fun `progress that comes after the upload failed, or for an item that is gone, changes nothing`() {
        val failed = tray.add(aLocalMedia(anImageMediaInfo()), sendAsFile = false, maxUploadSize = null)
        tray.setStatus(listOf(failed.id), ComposerAttachmentStatus.Failed)
        val reporter = UploadProgressReporter(listOf(failed.id, 99L), tray)

        reporter.report(index = 0, progress = 0.5f)
        reporter.report(index = 1, progress = 0.5f)
        reporter.report(index = 7, progress = 0.5f)

        assertThat(tray.items.map { it.status }).containsExactly(ComposerAttachmentStatus.Failed)
    }
}
