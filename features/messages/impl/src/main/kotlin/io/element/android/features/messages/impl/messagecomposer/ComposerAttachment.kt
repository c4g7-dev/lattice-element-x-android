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
    val isSending: Boolean get() = status == ComposerAttachmentStatus.Processing || status == ComposerAttachmentStatus.Uploading
}

sealed interface ComposerAttachmentStatus {
    /** Waiting for the message. */
    data object Ready : ComposerAttachmentStatus

    /** Being made ready to send: made smaller, its metadata removed, its thumbnail made. */
    data object Processing : ComposerAttachmentStatus

    /** Being uploaded to the room. */
    data object Uploading : ComposerAttachmentStatus

    /** It could not be sent; the next send tries again. */
    data object Failed : ComposerAttachmentStatus

    /** Larger than the server takes, also once made smaller. */
    data class TooLarge(val maxUploadSize: Long) : ComposerAttachmentStatus
}

/**
 * Lattice: the items of the attachment tray. Snapshot state: the composer's presenter shows them, and the coroutines
 * that send them change their status.
 */
internal class ComposerAttachmentTray {
    private val attachments = mutableStateListOf<ComposerAttachment>()
    private var nextId = 0L

    val items: List<ComposerAttachment> get() = attachments.toList()

    /**
     * Adds a picked item. A file over [maxUploadSize] is marked too large at once; a picture or a video is made smaller
     * before it is sent, so it is measured then.
     */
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
    fun remove(id: Long): ComposerAttachment? {
        val index = attachments.indexOfFirst { it.id == id }
        if (index < 0 || attachments[index].isSending) return null
        return attachments.removeAt(index)
    }

    /** Removes items that were sent. */
    fun removeSent(ids: Collection<Long>) {
        attachments.removeAll { it.id in ids }
    }

    fun setStatus(ids: Collection<Long>, status: ComposerAttachmentStatus) {
        for (index in attachments.indices) {
            val attachment = attachments[index]
            if (attachment.id in ids) attachments[index] = attachment.copy(status = status)
        }
    }
}
