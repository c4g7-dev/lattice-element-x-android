/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.components.event.UploadProgressScrim
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.mediaviewer.api.MediaInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import io.element.android.libraries.designsystem.R as DesignSystemR

/** Lattice: the height of the attachment tray, whatever is in it, so that the composer is measured the same way. */
private val TrayHeight = 92.dp
private val ItemHeight = 72.dp
private val ItemShape = RoundedCornerShape(12.dp)

/**
 * Lattice: the attachment tray, above the composer: the items picked from its "+", pictures as thumbnails and other
 * files as chips, each with a ✕ to remove it, how far it is uploaded while it is sent (a spinner where that is not
 * known), and a red border and a retry button when it could not be.
 */
@Composable
internal fun ComposerAttachmentTray(
    attachments: ImmutableList<ComposerAttachment>,
    onRemove: (ComposerAttachment) -> Unit,
    onRetry: (ComposerAttachment) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TrayHeight)
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        attachments.forEach { attachment ->
            key(attachment.id) {
                TrayItem(attachment = attachment, onRemove = { onRemove(attachment) }, onRetry = { onRetry(attachment) })
            }
        }
    }
}

@Composable
private fun TrayItem(
    attachment: ComposerAttachment,
    onRemove: () -> Unit,
    onRetry: () -> Unit,
) {
    val info = attachment.localMedia.info
    val status = attachment.status
    val isError = status is ComposerAttachmentStatus.TooLarge || status == ComposerAttachmentStatus.Failed
    val sendingDescription = stringResource(R.string.screen_room_attachment_tray_a11y_sending, info.filename)
    val statusText = when (status) {
        is ComposerAttachmentStatus.TooLarge -> stringResource(R.string.screen_room_attachment_tray_too_large)
        ComposerAttachmentStatus.Failed -> stringResource(R.string.screen_room_attachment_tray_not_sent)
        else -> null
    }
    // Room above and after the item for its ✕, which sits on its corner.
    Box(modifier = Modifier.padding(top = 10.dp, end = 10.dp)) {
        Box(
            modifier = Modifier
                .height(ItemHeight)
                .then(if (attachment.isImage) Modifier.width(ItemHeight) else Modifier.widthIn(min = 120.dp, max = 220.dp))
                .clip(ItemShape)
                .background(ElementTheme.colors.bgSubtleSecondary)
                .border(
                    width = if (isError) 2.dp else 0.5.dp,
                    color = if (isError) ElementTheme.colors.borderCriticalPrimary else ElementTheme.colors.borderDisabled,
                    shape = ItemShape,
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = when {
                        attachment.isSending -> sendingDescription
                        statusText != null -> "${info.filename}, $statusText"
                        else -> info.filename
                    }
                },
        ) {
            val retryDescription = stringResource(R.string.screen_room_attachment_tray_a11y_retry, info.filename)
            if (attachment.isImage) {
                ImageThumbnail(uri = attachment.localMedia.uri)
            } else {
                // A file that could not be sent has the retry button in place of its icon.
                FileChip(
                    info = info,
                    retry = if (status == ComposerAttachmentStatus.Failed) RetryAction(retryDescription, onRetry) else null,
                )
            }
            when {
                attachment.isSending -> UploadProgressScrim(
                    progress = (status as? ComposerAttachmentStatus.Uploading)?.progress,
                    modifier = Modifier.matchParentSize(),
                    barInset = 6.dp,
                )
                status == ComposerAttachmentStatus.Failed -> {
                    if (attachment.isImage) {
                        RetryButton(
                            description = retryDescription,
                            onClick = onRetry,
                            // Clear of the "Not sent" band at the bottom.
                            modifier = Modifier.align(Alignment.Center).padding(bottom = 14.dp),
                        )
                    }
                    Text(
                        text = statusText.orEmpty(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(ElementTheme.colors.bgCriticalPrimary)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        style = ElementTheme.typography.fontBodyXsMedium,
                        color = ElementTheme.colors.textOnSolidPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                statusText != null -> Text(
                    text = statusText,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(ElementTheme.colors.bgCriticalPrimary)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    style = ElementTheme.typography.fontBodyXsMedium,
                    color = ElementTheme.colors.textOnSolidPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!attachment.isSending) {
            RemoveButton(
                description = stringResource(R.string.screen_room_attachment_tray_a11y_remove, info.filename),
                onClick = onRemove,
                // Its centre 2 dp past the item's corner.
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

/** The retry button of a file that could not be sent, which its chip shows in place of its icon. */
private class RetryAction(val description: String, val onClick: () -> Unit)

/** Sends again a picture that could not be sent: a dark disc over its thumbnail. */
@Composable
private fun RetryButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.7f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            .clickable(onClick = onClick, role = Role.Button)
            .clearAndSetSemantics {
                contentDescription = description
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CompoundIcons.Restart(),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun RemoveButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(ElementTheme.colors.iconPrimary)
            .clickable(onClick = onClick, role = Role.Button)
            .clearAndSetSemantics {
                contentDescription = description
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CompoundIcons.Close(),
            contentDescription = null,
            tint = ElementTheme.colors.bgCanvasDefault,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun ImageThumbnail(uri: Uri) {
    if (LocalInspectionMode.current) {
        Image(
            painter = painterResource(DesignSystemR.drawable.sample_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        AsyncImage(
            model = uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun FileChip(info: MediaInfo, retry: RetryAction?) {
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(ElementTheme.colors.bgCanvasDefault)
                .then(
                    if (retry != null) {
                        Modifier
                            .clickable(onClick = retry.onClick, role = Role.Button)
                            .clearAndSetSemantics { contentDescription = retry.description }
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = when {
                    retry != null -> CompoundIcons.Restart()
                    info.mimeType.isMimeTypeVideo() -> CompoundIcons.VideoCall()
                    else -> CompoundIcons.Attachment()
                },
                contentDescription = null,
                tint = if (retry != null) ElementTheme.colors.iconCriticalPrimary else ElementTheme.colors.iconSecondary,
            )
        }
        Column {
            Text(
                text = info.filename,
                style = ElementTheme.typography.fontBodyMdMedium,
                color = ElementTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = info.formattedFileSize.ifEmpty { info.fileExtension.uppercase() },
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

internal fun aComposerAttachment(
    id: Long = 0,
    filename: String = "harbour.jpg",
    mimeType: String = MimeTypes.Jpeg,
    formattedFileSize: String = "2.4 MB",
    status: ComposerAttachmentStatus = ComposerAttachmentStatus.Ready,
) = ComposerAttachment(
    id = id,
    localMedia = LocalMedia(
        uri = Uri.parse("content://example.org/$id"),
        info = MediaInfo(
            filename = filename,
            caption = null,
            htmlCaption = null,
            mimeType = mimeType,
            fileSize = 2_400_000,
            formattedFileSize = formattedFileSize,
            fileExtension = filename.substringAfterLast('.', ""),
            senderId = null,
            senderName = null,
            senderAvatar = null,
            dateSent = null,
            dateSentFull = null,
            waveform = null,
            duration = null,
        ),
    ),
    sendAsFile = false,
    status = status,
)

internal fun aComposerAttachmentList() = persistentListOf(
    aComposerAttachment(id = 0, filename = "harbour.jpg"),
    aComposerAttachment(id = 1, filename = "lighthouse.jpg", status = ComposerAttachmentStatus.Uploading(progress = 0.42f)),
    aComposerAttachment(id = 2, filename = "minutes-march.pdf", mimeType = MimeTypes.Pdf, formattedFileSize = "184 KB"),
    aComposerAttachment(id = 3, filename = "rehearsal.mp4", mimeType = MimeTypes.Mp4, formattedFileSize = "48 MB", status = ComposerAttachmentStatus.Failed),
    aComposerAttachment(
        id = 4,
        filename = "site-survey.zip",
        mimeType = "application/zip",
        formattedFileSize = "1.2 GB",
        status = ComposerAttachmentStatus.TooLarge(maxUploadSize = 100_000_000),
    ),
)

/** Lattice: an item on its way, one whose progress is not known, and one of each kind that could not be sent. */
@PreviewsDayNight
@Composable
internal fun ComposerAttachmentTrayStatesPreview() = ElementPreview {
    ComposerAttachmentTray(
        attachments = persistentListOf(
            aComposerAttachment(id = 0, filename = "dunes.jpg", status = ComposerAttachmentStatus.Uploading(progress = 0.78f)),
            aComposerAttachment(id = 1, filename = "pier.jpg", status = ComposerAttachmentStatus.Uploading()),
            aComposerAttachment(id = 2, filename = "harbour.jpg", status = ComposerAttachmentStatus.Failed),
            aComposerAttachment(
                id = 3,
                filename = "notes.pdf",
                mimeType = MimeTypes.Pdf,
                formattedFileSize = "84 KB",
                status = ComposerAttachmentStatus.Failed,
            ),
        ),
        onRemove = {},
        onRetry = {},
    )
}

@PreviewsDayNight
@Composable
internal fun ComposerAttachmentTrayPreview() = ElementPreview {
    ComposerAttachmentTray(
        attachments = aComposerAttachmentList(),
        onRemove = {},
        onRetry = {},
    )
}
