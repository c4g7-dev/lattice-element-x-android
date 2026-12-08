/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import io.element.android.features.messages.impl.linkpreview.LocalTimelineLinkPreviews
import io.element.android.features.messages.impl.linkpreview.TimelineItemLinkPreview
import io.element.android.features.messages.impl.linkpreview.TimelineLinkPreviews
import io.element.android.features.messages.impl.linkpreview.aLinkPreview
import io.element.android.features.messages.impl.linkpreview.aLinkPreviewImage
import io.element.android.features.messages.impl.timeline.di.LocalTimelineItemPresenterFactories
import io.element.android.features.messages.impl.timeline.di.aFakeTimelineItemPresenterFactories
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.messages.impl.timeline.protection.aTimelineProtectionState
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** For the preview: every link shows the preview bundled with it. */
private object BundledTimelineLinkPreviews : TimelineLinkPreviews {
    override val settings: StateFlow<LinkPreviewSettings?> = MutableStateFlow(LinkPreviewSettings())
    override val hiddenEventIds: StateFlow<Set<EventId>> = MutableStateFlow(emptySet())
    override fun cached(link: TimelineItemLinkPreview, settings: LinkPreviewSettings) = link.bundled
    override suspend fun load(link: TimelineItemLinkPreview, settings: LinkPreviewSettings) = link.bundled
    override fun hide(eventId: EventId) = Unit
    override fun play(video: VideoEmbed, title: String?, eventId: EventId?, isFullScreen: Boolean) = Unit

    @Composable
    override fun CardPlayer(video: VideoEmbed, title: String?, eventId: EventId?, modifier: Modifier) = Unit
}

/**
 * Lattice: a conversation of made-up people with a link card, reactions and messages of one's own, in the timeline's
 * own greys: what LatticeDarkStylesRenderTest draws in each dark style.
 */
@Composable
private fun TimelineViewWithLinkCards() {
    fun message(
        userId: String,
        name: String,
        body: String,
        isMine: Boolean = false,
        position: TimelineItemGroupPosition = TimelineItemGroupPosition.None,
        reactions: Int = 0,
        link: TimelineItemLinkPreview? = null,
    ): TimelineItem.Event {
        val senderId = UserId(userId)
        return aTimelineItemEvent(
            isMine = isMine,
            senderId = senderId,
            senderDisplayName = name,
            content = aTimelineItemTextContent(body = body),
            groupPosition = position,
            timelineItemReactions = aTimelineItemReactions(count = reactions),
        ).copy(
            senderAvatar = AvatarData(senderId.value, name, size = AvatarSize.TimelineSender),
            linkPreviews = link?.let { persistentListOf(it) } ?: persistentListOf(),
        )
    }
    val page = aLinkPreview(
        url = "https://harbourfair.example.org/",
        siteName = "Harbour Fair",
        title = "Harbour Spring Fair: stalls, stage and times",
        description = "Forty stalls on the harbour front, music on the stage from noon, and the rota for helpers.",
        image = aLinkPreviewImage(width = 1200, height = 630),
    )
    // Newest first, as the timeline holds them.
    val timelineItems = persistentListOf(
        message("@me:example.org", "Me", "I'll print the rota tonight", isMine = true),
        message("@ada:example.org", "Ada", "Looks great. The map is a bit small on phones though", position = TimelineItemGroupPosition.Last),
        message(
            "@ada:example.org",
            "Ada",
            "The fair's page is up: ${page.url}",
            position = TimelineItemGroupPosition.First,
            reactions = 2,
            link = TimelineItemLinkPreview(page.url, page),
        ),
        message("@ben:example.org", "Ben", "Is the map on the fair's page yet?"),
        aTimelineItemDaySeparator(),
    )
    CompositionLocalProvider(
        LocalTimelineItemPresenterFactories provides aFakeTimelineItemPresenterFactories(),
        LocalTimelineLinkPreviews provides BundledTimelineLinkPreviews,
    ) {
        TimelineView(
            state = aTimelineState(timelineItems = timelineItems),
            timelineProtectionState = aTimelineProtectionState(),
            onUserDataClick = {},
            onLinkClick = {},
            onContentClick = {},
            onMessageLongClick = {},
            onSwipeToReply = {},
            onReactionClick = { _, _ -> },
            onReactionLongClick = { _, _ -> },
            onJoinCallClick = {},
            onMoreReactionsClick = {},
            onReadReceiptClick = {},
            onGalleryItemClick = { _, _ -> },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun TimelineViewWithLinkCardsPreview() = ElementPreview {
    TimelineViewWithLinkCards()
}
