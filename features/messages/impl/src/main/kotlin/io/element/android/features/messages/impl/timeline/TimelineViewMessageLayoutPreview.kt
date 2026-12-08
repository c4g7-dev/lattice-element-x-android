/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import io.element.android.features.messages.impl.linkpreview.LocalTimelineLinkPreviews
import io.element.android.features.messages.impl.linkpreview.TimelineItemLinkPreview
import io.element.android.features.messages.impl.linkpreview.TimelineLinkPreviews
import io.element.android.features.messages.impl.linkpreview.aLinkPreview
import io.element.android.features.messages.impl.linkpreview.aLinkPreviewImage
import io.element.android.features.messages.impl.timeline.components.receipt.aReadReceiptData
import io.element.android.features.messages.impl.timeline.di.LocalTimelineItemPresenterFactories
import io.element.android.features.messages.impl.timeline.di.aFakeTimelineItemPresenterFactories
import io.element.android.features.messages.impl.timeline.groups.withLatticeContinuations
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.TimelineItemReadReceipts
import io.element.android.features.messages.impl.timeline.model.TimelineItemThreadInfo
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemStateEventContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemVoiceContent
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.features.messages.impl.timeline.protection.aTimelineProtectionState
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.DAY_MODE_NAME
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.NIGHT_MODE_NAME
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.EmbeddedEventInfo
import io.element.android.libraries.matrix.api.timeline.item.ThreadSummary
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.matrix.ui.messages.reply.aProfileDetailsReady
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.preferences.api.store.MessageLayout
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** For the preview: every link shows the preview bundled with it. */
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

private val ADA = UserId("@ada:example.org")
private val BEN = UserId("@ben:example.org")
private val CY = UserId("@cy:example.org")
private val NAMES = mapOf(ADA to "Ada", BEN to "Ben", CY to "Cy")
private const val MINUTE = 60_000L
private const val PREVIEW_HEIGHT_DP = 1220

/**
 * Lattice: one conversation of made-up people in either layout, to compare them: Ada's two messages, Ben's link with its
 * card and reactions, Cy's (one's own) picture and reply, the new messages line, Ada's thread and voice message, a state
 * event and the date. Cy is the user, whose messages are on the right in Element's bubbles and on the left in Lattice's.
 */
@Composable
private fun TimelineViewInMessageLayout(messageLayout: MessageLayout) {
    fun message(
        sender: UserId,
        minute: Int,
        content: TimelineItemEventContent = aTimelineItemTextContent(),
        position: TimelineItemGroupPosition = TimelineItemGroupPosition.None,
        reactions: Int = 0,
        link: TimelineItemLinkPreview? = null,
        inReplyTo: InReplyToDetails? = null,
        threadInfo: TimelineItemThreadInfo? = null,
        readBy: List<UserId> = emptyList(),
        eventId: EventId = EventId("\$" + sender.value.substring(1).substringBefore(':') + minute + content.type),
    ): TimelineItem.Event {
        val name = NAMES.getValue(sender)
        return aTimelineItemEvent(
            eventId = eventId,
            isMine = sender == CY,
            canBeRepliedTo = true,
            senderId = sender,
            senderDisplayName = name,
            content = content,
            groupPosition = position,
            inReplyTo = inReplyTo,
            threadInfo = threadInfo,
            timelineItemReactions = aTimelineItemReactions(count = reactions),
            readReceiptState = TimelineItemReadReceipts(readBy.mapIndexed { index, userId -> aReadReceiptData(index, userId) }.toImmutableList()),
        ).copy(
            id = UniqueId(eventId.value),
            senderAvatar = AvatarData(sender.value, name, size = AvatarSize.TimelineSender),
            sentTime = "09:" + minute.toString().padStart(2, '0'),
            sentTimeMillis = minute * MINUTE,
            linkPreviews = link?.let { persistentListOf(it) } ?: persistentListOf(),
        )
    }

    fun text(body: String) = aTimelineItemTextContent(body = body)

    val page = aLinkPreview(
        url = "https://harbourfair.example.org/",
        siteName = "Harbour Fair",
        title = "Harbour Spring Fair: stalls, stage and times",
        description = "Forty stalls on the harbour front, music on the stage from noon, and the rota for helpers.",
        image = aLinkPreviewImage(width = 1200, height = 630),
    )
    val bensLink = message(
        BEN,
        14,
        text("Yes! The stall map is up: ${page.url}"),
        reactions = 2,
        link = TimelineItemLinkPreview(page.url, page),
    )
    val replyToBen = InReplyToDetails.Ready(
        eventId = bensLink.eventId!!,
        senderId = BEN,
        senderProfile = aProfileDetailsReady(displayName = "Ben"),
        eventContent = MessageContent(
            body = "Yes! The stall map is up",
            inReplyTo = null,
            isEdited = false,
            threadInfo = null,
            type = TextMessageType("Yes! The stall map is up", null),
        ),
        textContent = "Yes! The stall map is up: ${page.url}",
    )
    val rotaThread = TimelineItemThreadInfo.ThreadRoot(
        summary = ThreadSummary(
            latestEvent = AsyncData.Success(
                EmbeddedEventInfo(
                    eventOrTransactionId = EventOrTransactionId.Event(EventId("\$ben-rota")),
                    content = MessageContent(
                        body = "I'll take the morning",
                        inReplyTo = null,
                        isEdited = false,
                        threadInfo = null,
                        type = TextMessageType("I'll take the morning", null),
                    ),
                    senderId = BEN,
                    senderProfile = aProfileDetailsReady(displayName = "Ben"),
                    timestamp = 45 * MINUTE,
                )
            ),
            numberOfReplies = 3,
        ),
        latestEventText = "I'll take the morning",
    )
    // Oldest first, as one reads them; the timeline holds them newest first.
    val oldestFirst = listOf(
        aTimelineItemDaySeparator(),
        message(BEN, 10, aTimelineItemStateEventContent(body = "Ben changed the room name to Harbour Fair")),
        message(ADA, 12, text("Morning! Is everyone still on for the fair on Saturday?"), position = TimelineItemGroupPosition.First),
        message(ADA, 13, text("I can bring the folding tables"), position = TimelineItemGroupPosition.Last),
        bensLink,
        message(
            CY,
            20,
            aTimelineItemImageContent(aspectRatio = 1.8f, width = 1800, height = 1000, filename = "stall-12.jpg"),
            position = TimelineItemGroupPosition.First,
        ),
        message(CY, 21, text("Perfect, I'll print the map for our stall"), position = TimelineItemGroupPosition.Last, inReplyTo = replyToBen),
        TimelineItem.Virtual(UniqueId("read-marker"), TimelineItemReadMarkerModel),
        message(ADA, 41, text("Who's doing the rota?"), position = TimelineItemGroupPosition.First, threadInfo = rotaThread),
        message(ADA, 42, aTimelineItemVoiceContent(), position = TimelineItemGroupPosition.Last),
        message(BEN, 44, text("On my way 🚲"), reactions = 1, readBy = listOf(ADA, CY)),
    )
    val timelineItems = oldestFirst.reversed().withLatticeContinuations().toImmutableList()
    CompositionLocalProvider(
        LocalTimelineItemPresenterFactories provides aFakeTimelineItemPresenterFactories(),
        LocalTimelineLinkPreviews provides PreviewTimelineLinkPreviews,
    ) {
        TimelineView(
            state = aTimelineState(
                timelineItems = timelineItems,
                timelineRoomInfo = aTimelineRoomInfo(currentUserId = CY, messageLayout = messageLayout),
                displayThreadSummaries = true,
            ),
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

@Composable
private fun TimelineViewLatticeLayout() = TimelineViewInMessageLayout(MessageLayout.Lattice)

@Composable
private fun TimelineViewBubblesLayout() = TimelineViewInMessageLayout(MessageLayout.Bubbles)

// Tall enough for the whole conversation
@Preview(name = DAY_MODE_NAME, heightDp = PREVIEW_HEIGHT_DP, fontScale = 1f)
@Preview(name = NIGHT_MODE_NAME, heightDp = PREVIEW_HEIGHT_DP, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun TimelineViewLatticeLayoutPreview() = ElementPreview {
    TimelineViewLatticeLayout()
}

// Tall enough for the whole conversation
@Preview(name = DAY_MODE_NAME, heightDp = PREVIEW_HEIGHT_DP, fontScale = 1f)
@Preview(name = NIGHT_MODE_NAME, heightDp = PREVIEW_HEIGHT_DP, fontScale = 1f, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun TimelineViewBubblesLayoutPreview() = ElementPreview {
    TimelineViewBubblesLayout()
}
