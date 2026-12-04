/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineItemReactions
import io.element.android.features.messages.impl.timeline.components.ATimelineItemEventRow
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemVideoContent
import io.element.android.libraries.androidutils.system.areAnimationsEnabled
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import io.element.android.libraries.matrix.ui.media.contentvalidation.LocalEventContentValidationState
import io.element.android.libraries.matrix.ui.media.contentvalidation.NoopEventContentValidationCache

/** Lattice: where a media message of one's own stands on its way to the room, for its bubble to show. */
@Immutable
internal sealed interface MediaUpload {
    /** Being uploaded (or waiting to be): [progress] from 0 to 1, where the upload says how far it is. */
    data class Uploading(val progress: Float?) : MediaUpload

    /** It could not be sent. */
    data object Failed : MediaUpload
}

/** What a bubble whose media is not sent yet shows over it, and what its retry button does. */
@Immutable
internal class MediaUploadOverlayState(
    val upload: MediaUpload,
    val onRetry: () -> Unit,
)

/**
 * Provided around the content of a bubble of one's own whose media is not sent yet: a picture or a video shows it with
 * [MediaUploadOverlay], a file in place of its icon. Not static: the progress changes many times a second.
 */
internal val LocalMediaUpload = compositionLocalOf<MediaUploadOverlayState?> { null }

/** Where a local echo is, as its media's upload; `null` once it is sent, and for an event that is not a local echo. */
internal fun LocalEventSendState?.toMediaUpload(): MediaUpload? = when (this) {
    is LocalEventSendState.Sending.MediaWithProgress -> MediaUpload.Uploading(
        progress = if (total > 0) (progress.toFloat() / total).coerceIn(0f, 1f) else null,
    )
    LocalEventSendState.Sending.Event -> MediaUpload.Uploading(progress = null)
    is LocalEventSendState.Failed -> MediaUpload.Failed
    is LocalEventSendState.Sent, null -> null
}

/** Over a picture or a video of a bubble: how far it is uploaded, or a button to send it again. */
@Composable
internal fun BoxScope.MediaUploadOverlay() {
    val state = LocalMediaUpload.current ?: return
    when (val upload = state.upload) {
        is MediaUpload.Uploading -> UploadProgressScrim(
            progress = upload.progress,
            modifier = Modifier.matchParentSize(),
            // Clear of the time, which sits in the bottom corner of a picture without a caption.
            isBarAtBottom = false,
        )
        MediaUpload.Failed -> Box(
            modifier = Modifier
                .matchParentSize()
                .background(Color.Black.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center,
        ) {
            RetryUploadPill(onClick = state.onRetry)
        }
    }
}

/**
 * How far an upload is, over the thing being uploaded, as on the desktop: a dark veil, the percentage in its middle and
 * a bar in the accent colour along its bottom, or under the percentage; a spinner while the upload has not said how
 * far it is.
 */
@Composable
internal fun UploadProgressScrim(
    progress: Float?,
    modifier: Modifier = Modifier,
    isBarAtBottom: Boolean = true,
    barInset: Dp = 8.dp,
) {
    val description = progress?.let { stringResource(R.string.screen_room_media_upload_a11y_progress, it.toPercent()) }
        ?: stringResource(R.string.screen_room_media_upload_a11y_waiting)
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.5f))
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (progress == null) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 3.dp,
                color = Color.White,
            )
        } else {
            val shown by animateFloatAsState(
                targetValue = progress.coerceIn(0f, 1f),
                animationSpec = if (rememberIsMotionReduced()) snap() else tween(durationMillis = 200),
                label = "upload progress",
            )
            val percent = @Composable {
                Text(
                    text = stringResource(R.string.screen_room_media_upload_percent, progress.toPercent()),
                    style = ElementTheme.typography.fontBodyMdMedium.copy(fontFeatureSettings = "tnum"),
                    color = Color.White,
                    maxLines = 1,
                )
            }
            if (isBarAtBottom) {
                percent()
                ProgressBar(
                    progress = shown,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = barInset, vertical = barInset)
                        .fillMaxWidth(),
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    percent()
                    ProgressBar(progress = shown, modifier = Modifier.width(96.dp))
                }
            }
        }
    }
}

/** A thin bar that fills in the accent colour. */
@Composable
private fun ProgressBar(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.25f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(ElementTheme.colors.bgAccentRest),
        )
    }
}

/** Sends a media message that could not be sent again: a dark pill, to read on any picture. */
@Composable
private fun RetryUploadPill(onClick: () -> Unit) {
    val description = stringResource(R.string.screen_room_media_upload_a11y_retry)
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable(onClick = onClick, role = Role.Button)
            .clearAndSetSemantics { contentDescription = description }
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = CompoundIcons.Restart(),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.screen_room_media_upload_retry),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = Color.White,
            maxLines = 1,
        )
    }
}

/** In place of a file's icon in its bubble while it is sent: how far it is uploaded, as a ring that fills, or a button to send it again. */
@Composable
internal fun FileUploadState(state: MediaUploadOverlayState, iconSize: Dp) {
    when (val upload = state.upload) {
        is MediaUpload.Uploading -> {
            val progress = upload.progress
            val description = progress?.let { stringResource(R.string.screen_room_media_upload_a11y_progress, it.toPercent()) }
                ?: stringResource(R.string.screen_room_media_upload_a11y_waiting)
            val modifier = Modifier
                .size(iconSize - 12.dp)
                .clearAndSetSemantics { contentDescription = description }
            if (progress == null) {
                CircularProgressIndicator(modifier = modifier, strokeWidth = 2.5.dp, color = ElementTheme.colors.iconPrimary)
            } else {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = modifier,
                    strokeWidth = 2.5.dp,
                    color = ElementTheme.colors.iconAccentPrimary,
                    trackColor = ElementTheme.colors.borderDisabled,
                )
            }
        }
        MediaUpload.Failed -> {
            val description = stringResource(R.string.screen_room_media_upload_a11y_retry)
            Box(
                modifier = Modifier
                    .size(iconSize)
                    .clickable(onClick = state.onRetry, role = Role.Button)
                    .clearAndSetSemantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = CompoundIcons.Restart(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconCriticalPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

private fun Float.toPercent(): Int = (coerceIn(0f, 1f) * 100).toInt()

/** Whether motion should keep still: the system's animations are off, or this is a preview. */
@Composable
internal fun rememberIsMotionReduced(): Boolean {
    val isInspection = LocalInspectionMode.current
    val context = LocalContext.current
    return isInspection || remember(context) { !context.areAnimationsEnabled() }
}

/** Lattice: pictures of one's own on their way, in their bubbles: one uploading, one waiting to, with a caption. */
@PreviewsDayNight
@Composable
internal fun MediaUploadPicturesPreview() = ElementPreview {
    MediaUploadRows(
        aTimelineItemImageContent(filename = "dunes.jpg", aspectRatio = 16f / 9f) to
            LocalEventSendState.Sending.MediaWithProgress(index = 0, progress = 62, total = 100),
        aTimelineItemImageContent(filename = "pier.jpg", aspectRatio = 16f / 9f, caption = "The pier at low tide") to
            LocalEventSendState.Sending.Event,
    )
}

/** Lattice: a video that could not be sent, and files of one's own uploading and failed. */
@PreviewsDayNight
@Composable
internal fun MediaUploadFailuresPreview() = ElementPreview {
    MediaUploadRows(
        aTimelineItemVideoContent(aspectRatio = 16f / 9f) to LocalEventSendState.Failed.Unknown("Network error"),
        aTimelineItemFileContent(fileName = "itinerary.pdf") to LocalEventSendState.Sending.MediaWithProgress(index = 0, progress = 18, total = 100),
        aTimelineItemFileContent(fileName = "minutes-march.pdf") to LocalEventSendState.Failed.Unknown("Network error"),
    )
}

@Composable
private fun MediaUploadRows(vararg rows: Pair<TimelineItemEventContent, LocalEventSendState>) {
    CompositionLocalProvider(LocalEventContentValidationState provides NoopEventContentValidationCache()) {
        Column {
            rows.forEach { (content, sendState) ->
                ATimelineItemEventRow(
                    event = aTimelineItemEvent(
                        isMine = true,
                        content = content,
                        sendState = sendState,
                        groupPosition = TimelineItemGroupPosition.Last,
                        timelineItemReactions = aTimelineItemReactions(count = 0),
                    ),
                )
            }
        }
    }
}
