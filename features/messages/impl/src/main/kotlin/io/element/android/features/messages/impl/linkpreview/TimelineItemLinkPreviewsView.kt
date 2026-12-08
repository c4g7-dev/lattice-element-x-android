/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings

/**
 * Lattice: the preview cards of a message's links, under its bubble: at most three, each shown once its preview is
 * known, by the privacy rules of [LocalTimelineLinkPreviews].
 */
@Composable
internal fun TimelineItemLinkPreviewsView(
    event: TimelineItem.Event,
    modifier: Modifier = Modifier,
    // Lattice: on the start side in the Lattice layout, where everyone's messages are
    horizontalAlignment: Alignment.Horizontal = if (event.isMine) Alignment.End else Alignment.Start,
) {
    val linkPreviews = LocalTimelineLinkPreviews.current ?: return
    if (event.linkPreviews.isEmpty()) return
    val settings by linkPreviews.settings.collectAsState()
    val hiddenEventIds by linkPreviews.hiddenEventIds.collectAsState()
    val player by linkPreviews.player.collectAsState()
    val videoPositions by linkPreviews.videoPositions.collectAsState()
    val currentSettings = settings ?: return
    val eventId = event.eventId
    if (!currentSettings.showPreviews || eventId in hiddenEventIds) return
    val uriHandler = LocalUriHandler.current
    Column(
        modifier = modifier,
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (link in event.linkPreviews) {
            // No early return in key's lambda: the Compose compiler then makes a class the runtime refuses.
            key(link.url) {
                val preview = rememberLinkPreview(linkPreviews, link, currentSettings)
                if (preview != null) {
                    val video = preview.video
                    LinkPreviewCard(
                        preview = preview,
                        onOpen = { uriHandler.openUri(preview.url) },
                        onPlay = video?.let { { linkPreviews.playInCard(it, preview.title, eventId) } },
                        onFullScreen = video?.let { { linkPreviews.play(it, preview.title, eventId, isFullScreen = true) } },
                        onPopOut = video?.let { { linkPreviews.popOut(it, preview.title, eventId) } },
                        onBringBack = linkPreviews::bringBack,
                        videoState = video?.let { linkCardVideoState(MiniPlayerVideo.keyOf(eventId, it), player, videoPositions) }
                            ?: LinkCardVideoState.Idle(),
                        cardPlayer = { playerModifier ->
                            if (video != null) linkPreviews.CardPlayer(video, preview.title, eventId, playerModifier)
                        },
                        onHide = if (event.isMine && eventId != null) {
                            { linkPreviews.hide(eventId) }
                        } else {
                            null
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberLinkPreview(
    linkPreviews: TimelineLinkPreviews,
    link: TimelineItemLinkPreview,
    settings: LinkPreviewSettings,
): LinkPreview? {
    val preview by produceState(initialValue = linkPreviews.cached(link, settings), linkPreviews, link, settings) {
        if (value == null) {
            value = linkPreviews.load(link, settings)
        }
    }
    return preview
}
