/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateListOf
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeImage
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia

/**
 * Lattice: an item picked from the composer's "+" (the gallery, the camera or the files), kept in the attachment tray
 * above the composer until it is sent with the next message.
 *
 * @property id the item's place in the tray, unique while the room is open.
 * @property localMedia the picked item.
 * @property sendAsFile whether it was picked from the files: a picture from there is sent as it is, not made smaller.
 * @property status where it is on its way to the room.
 */
@Immutable
data class ComposerAttachment(
    val id: Long,
    val localMedia: LocalMedia,
    val sendAsFile: Boolean,
    val status: ComposerAttachmentStatus = ComposerAttachmentStatus.Ready,
) {
    /** A picture: shown as one in the tray, and sent with the other pictures as one gallery. */
    val isImage: Boolean get() = localMedia.info.mimeType.isMimeTypeImage()

    /** Whether the next send takes it: one that failed is tried again, one too large stays until it is removed. */
    val canBeSent: Boolean get() = status == ComposerAttachmentStatus.Ready || status == ComposerAttachmentStatus.Failed

    /** Being made ready or sent: it can no longer be removed. */
    val isSending: Boolean get() = status == ComposerAttachmentStatus.Processing || status is ComposerAttachmentStatus.Uploading
}

sealed interface ComposerAttachmentStatus {
    /** Waiting for the message. */
    data object Ready : ComposerAttachmentStatus

    /** Being made ready to send: made smaller, its metadata removed, its thumbnail made. */
    data object Processing : ComposerAttachmentStatus

    /**
     * Being uploaded to the room.
     *
     * @property progress how much of it is uploaded, from 0 to 1, where that is known: a picture of a gallery is
     *     uploaded here; any other item is handed to the room's send queue, and its progress is shown in the timeline.
     */
    data class Uploading(val progress: Float? = null) : ComposerAttachmentStatus

    /** It could not be sent; its retry button, or the next send, tries again. */
    data object Failed : ComposerAttachmentStatus

    /** Larger than the server takes, also once made smaller. */
    data class TooLarge(val maxUploadSize: Long) : ComposerAttachmentStatus
}

/**
 * Lattice: the items of the attachment tray. Snapshot state: the composer's presenter shows them, and the coroutines
 * that send them change their status, as does an upload's own thread for its progress: each change is made whole
 * before another starts.
 */
internal class ComposerAttachmentTray {
    private val attachments = mutableStateListOf<ComposerAttachment>()
    private var nextId = 0L

    val items: List<ComposerAttachment> get() = attachments.toList()

    /**
     * Adds a picked item. A file over [maxUploadSize] is marked too large at once; a picture or a video is made smaller
     * before it is sent, so it is measured then.
     */
    @Synchronized
    fun add(localMedia: LocalMedia, sendAsFile: Boolean, maxUploadSize: Long?): ComposerAttachment {
        val info = localMedia.info
        val isCompressed = !sendAsFile && (info.mimeType.isMimeTypeImage() || info.mimeType.isMimeTypeVideo())
        val fileSize = info.fileSize ?: 0
        val status = when {
            isCompressed || maxUploadSize == null -> ComposerAttachmentStatus.Ready
            fileSize > maxUploadSize -> ComposerAttachmentStatus.TooLarge(maxUploadSize)
            else -> ComposerAttachmentStatus.Ready
        }
        return ComposerAttachment(id = nextId++, localMedia = localMedia, sendAsFile = sendAsFile, status = status)
            .also { attachments.add(it) }
    }

    /** Removes an item, unless it is being sent; returns it if it was removed. */
    @Synchronized
    fun remove(id: Long): ComposerAttachment? {
        val index = attachments.indexOfFirst { it.id == id }
        if (index < 0 || attachments[index].isSending) return null
        return attachments.removeAt(index)
    }

    /** Removes items that were sent. */
    @Synchronized
    fun removeSent(ids: Collection<Long>) {
        attachments.removeAll { it.id in ids }
    }

    /** The item's status, if it is still in the tray. */
    @Synchronized
    fun statusOf(id: Long): ComposerAttachmentStatus? = attachments.firstOrNull { it.id == id }?.status

    @Synchronized
    fun setStatus(ids: Collection<Long>, status: ComposerAttachmentStatus) {
        for (index in attachments.indices) {
            val attachment = attachments[index]
            if (attachment.id in ids) attachments[index] = attachment.copy(status = status)
        }
    }
}

/**
 * Lattice: shows in the tray how far each picture of a gallery is uploaded. Told from the upload's thread; a change of
 * less than a percent is not shown, so that the tray is not drawn anew for every chunk of a file.
 *
 * @param ids the tray's items, in the order of the upload.
 * @param tray the tray whose items they are.
 */
internal class UploadProgressReporter(
    private val ids: List<Long>,
    private val tray: ComposerAttachmentTray,
) {
    private val shownPercent = IntArray(ids.size) { -1 }

    fun report(index: Int, progress: Float) {
        val id = ids.getOrNull(index) ?: return
        val percent = (progress.coerceIn(0f, 1f) * 100).toInt()
        if (percent == shownPercent[index]) return
        shownPercent[index] = percent
        if (tray.statusOf(id) is ComposerAttachmentStatus.Uploading) {
            tray.setStatus(listOf(id), ComposerAttachmentStatus.Uploading(percent / 100f))
        }
    }
}
