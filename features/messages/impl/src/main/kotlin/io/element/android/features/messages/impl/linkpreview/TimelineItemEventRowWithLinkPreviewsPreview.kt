/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.components.ATimelineItemEventRow
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** For the previews: every link shows the preview bundled with it. */
private object PreviewTimelineLinkPreviews : TimelineLinkPreviews {
    override val settings: StateFlow<LinkPreviewSettings?> = MutableStateFlow(LinkPreviewSettings())
    override val hiddenEventIds: StateFlow<Set<EventId>> = MutableStateFlow(emptySet())
    override fun cached(link: TimelineItemLinkPreview, settings: LinkPreviewSettings) = link.bundled
    override suspend fun load(link: TimelineItemLinkPreview, settings: LinkPreviewSettings) = link.bundled
    override fun hide(eventId: EventId) = Unit
    override fun play(video: VideoEmbed, title: String?, eventId: EventId?, isFullScreen: Boolean) = Unit

    @Composable
    override fun CardPlayer(video: VideoEmbed, title: String?, eventId: EventId?, modifier: Modifier) = Unit
}

@PreviewsDayNight
@Composable
internal fun TimelineItemEventRowWithLinkPreviewsPreview() = ElementPreview {
    CompositionLocalProvider(LocalTimelineLinkPreviews provides PreviewTimelineLinkPreviews) {
        Column {
            val article = aLinkPreview(image = aLinkPreviewImage(width = 200, height = 200))
            ATimelineItemEventRow(
                event = aTimelineItemEvent(
                    isMine = false,
                    content = aTimelineItemTextContent(body = "Have you read this? ${article.url}"),
                    groupPosition = TimelineItemGroupPosition.First,
                ).copy(linkPreviews = persistentListOf(TimelineItemLinkPreview(article.url, article))),
            )
            val video = aLinkPreview(
                url = "https://youtu.be/aBc_12-xYz9",
                siteName = "YouTube",
                title = "Making bread at home: a slow sourdough, step by step",
                description = null,
                image = null,
                video = VideoEmbed.YouTube("aBc_12-xYz9", 0),
            )
            ATimelineItemEventRow(
                event = aTimelineItemEvent(
                    isMine = true,
                    content = aTimelineItemTextContent(body = "This one: ${video.url}"),
                    groupPosition = TimelineItemGroupPosition.Last,
                ).copy(linkPreviews = persistentListOf(TimelineItemLinkPreview(video.url, video))),
            )
        }
    }
}

/** A link whose page says nothing a plain link does not (TikTok's, for the homeserver): no card, the message alone. */
@PreviewsDayNight
@Composable
internal fun TimelineItemEventRowWithGenericLinkPreview() = ElementPreview {
    CompositionLocalProvider(LocalTimelineLinkPreviews provides PreviewTimelineLinkPreviews) {
        val tiktok = "https://vm.tiktok.com/ZTabc1234/"
        val generic = LinkPreviewParser.fromOpenGraph(tiktok, """{"og:title":"TikTok - Make Your Day"}""")
        ATimelineItemEventRow(
            event = aTimelineItemEvent(
                isMine = false,
                content = aTimelineItemTextContent(body = "Look at this: $tiktok"),
                groupPosition = TimelineItemGroupPosition.None,
            ).copy(linkPreviews = persistentListOf(TimelineItemLinkPreview(tiktok, generic))),
        )
    }
}
