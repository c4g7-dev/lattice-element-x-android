/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.groups

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.aGroupedEvents
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.model.LatticeContinuation
import io.element.android.features.messages.impl.timeline.model.LatticeContinuation.Continues
import io.element.android.features.messages.impl.timeline.model.LatticeContinuation.ContinuesUnlessThreadSummaries
import io.element.android.features.messages.impl.timeline.model.LatticeContinuation.StartsGroup
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemThreadInfo
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEncryptedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemPollContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemStateEventContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemVoiceContent
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemDaySeparatorModel
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemRoomBeginningModel
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemTypingNotificationModel
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemVirtualModel
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.ThreadSummary
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import org.junit.Test

/**
 * The desktop's grouping rules, element-web's `shouldFormContinuation` (MessagePanel.tsx) and the new timeline's
 * projection (RoomTimelineViewModel.ts), with their tests ported where there are any.
 *
 * The lists below are written oldest first, as one reads a timeline, and reversed into the newest-first order of the
 * timeline's items before they are handled.
 */
class LatticeGroupingTest {
    // Ported from RoomTimelineViewModel.test.ts, "groups consecutive messages from the same sender as continuations"
    @Test
    fun `consecutive messages from the same sender are continuations`() {
        val continuations = continuationsOf(
            message("\$a", ADA),
            message("\$b", ADA),
            message("\$c", BEN),
        )
        assertThat(continuations).containsExactly(StartsGroup, Continues, StartsGroup).inOrder()
    }

    // Ported from MessagePanel.test.tsx, "does not form continuations from thread roots which have summaries"
    @Test
    fun `thread roots break a group on both sides, where their summary is shown`() {
        val threadRoot = message("\$root", ADA).copy(threadInfo = aThreadRoot())
        val continuations = continuationsOf(
            message("\$1", ADA),
            message("\$2", ADA),
            threadRoot,
            message("\$3", ADA),
        )
        assertThat(continuations).containsExactly(StartsGroup, Continues, ContinuesUnlessThreadSummaries, ContinuesUnlessThreadSummaries).inOrder()
        // With the summaries shown (threads on, the room's timeline), the root and the message after it start groups
        assertThat(continuations.map { it.startsGroup(showsThreadSummaries = true) }).containsExactly(true, false, true, true).inOrder()
        // Without them (threads off, or in the thread itself) nothing sits between them and they stay one group
        assertThat(continuations.map { it.startsGroup(showsThreadSummaries = false) }).containsExactly(true, false, false, false).inOrder()
    }

    @Test
    fun `a message more than five minutes after the previous one starts a group, one at five minutes does not`() {
        val continuations = continuationsOf(
            message("\$a", ADA, at = 0),
            message("\$b", ADA, at = FIVE_MINUTES),
            message("\$c", ADA, at = 2 * FIVE_MINUTES + 1),
        )
        assertThat(continuations).containsExactly(StartsGroup, Continues, StartsGroup).inOrder()
    }

    @Test
    fun `the five minutes are counted from the previous message, not from the group's first`() {
        val continuations = continuationsOf(
            message("\$a", ADA, at = 0),
            message("\$b", ADA, at = 4 * ONE_MINUTE),
            message("\$c", ADA, at = 8 * ONE_MINUTE),
            message("\$d", ADA, at = 12 * ONE_MINUTE),
        )
        assertThat(continuations).containsExactly(StartsGroup, Continues, Continues, Continues).inOrder()
    }

    @Test
    fun `a removed message does not go on from one that is not, and the other way round, but removed ones group`() {
        val continuations = continuationsOf(
            message("\$a", ADA),
            message("\$b", ADA, content = TimelineItemRedactedContent),
            message("\$c", ADA, content = TimelineItemRedactedContent),
            message("\$d", ADA),
        )
        assertThat(continuations).containsExactly(StartsGroup, StartsGroup, Continues, StartsGroup).inOrder()
    }

    @Test
    fun `text, pictures, voice messages and stickers are one type, polls and undecrypted messages others`() {
        val continuations = continuationsOf(
            message("\$text", ADA),
            message("\$image", ADA, content = aTimelineItemImageContent()),
            message("\$voice", ADA, content = aTimelineItemVoiceContent()),
            message("\$poll", ADA, content = aTimelineItemPollContent()),
            message("\$poll2", ADA, content = aTimelineItemPollContent()),
            message("\$utd", ADA, content = TimelineItemEncryptedContent(UnableToDecryptContent.Data.Unknown)),
            message("\$utd2", ADA, content = TimelineItemEncryptedContent(UnableToDecryptContent.Data.Unknown)),
            message("\$text2", ADA),
        )
        assertThat(continuations).containsExactly(
            StartsGroup,
            Continues,
            Continues,
            StartsGroup,
            Continues,
            StartsGroup,
            Continues,
            StartsGroup,
        ).inOrder()
    }

    @Test
    fun `a state event is never part of a group and parts the messages around it`() {
        val continuations = continuationsOf(
            message("\$a", ADA),
            message("\$state", ADA, content = aTimelineItemStateEventContent()),
            message("\$b", ADA),
        )
        assertThat(continuations).containsExactly(StartsGroup, StartsGroup, StartsGroup).inOrder()
    }

    @Test
    fun `a new display name or avatar starts a group, a profile still loading does not`() {
        val renamed = message("\$b", ADA).let { it.copy(senderProfile = (it.senderProfile as ProfileDetails.Ready).copy(displayName = "Ada L.")) }
        val newAvatar = message("\$c", ADA).let {
            it.copy(senderProfile = (it.senderProfile as ProfileDetails.Ready).copy(displayName = "Ada L.", avatarUrl = "mxc://example.org/ada"))
        }
        val loading = message("\$d", ADA).copy(senderProfile = ProfileDetails.Pending)
        val continuations = continuationsOf(
            message("\$a", ADA),
            renamed,
            newAvatar,
            loading,
        )
        assertThat(continuations).containsExactly(StartsGroup, StartsGroup, StartsGroup, Continues).inOrder()
    }

    @Test
    fun `a date separator breaks a group, the new messages line, the typing notification and the end of the list do not`() {
        val items = newestFirst(
            message("\$a", ADA),
            virtual(TimelineItemReadMarkerModel),
            message("\$b", ADA),
            virtual(TimelineItemDaySeparatorModel("Today")),
            message("\$c", ADA),
            message("\$d", ADA),
            virtual(TimelineItemTypingNotificationModel),
        )
        val continuations = items.withLatticeContinuations().events().map { it.latticeContinuation }
        assertThat(continuations).containsExactly(StartsGroup, Continues, StartsGroup, Continues).inOrder()
    }

    @Test
    fun `a group of state events and the start of the room break a group`() {
        val items = newestFirst(
            virtual(TimelineItemRoomBeginningModel),
            message("\$a", ADA),
            aGroupedEvents(),
            message("\$b", ADA),
        )
        val continuations = items.withLatticeContinuations().events().map { it.latticeContinuation }
        assertThat(continuations).containsExactly(StartsGroup, StartsGroup).inOrder()
    }

    @Test
    fun `items are copied only when their continuation changes`() {
        val first = message("\$a", ADA)
        val second = message("\$b", ADA)
        val once = newestFirst(first, second).withLatticeContinuations()
        val twice = once.withLatticeContinuations()
        // The first one starts a group, as it did before: the same item
        assertThat(once.events().first { it.eventId == first.eventId }).isSameInstanceAs(first)
        // The second one did not know it goes on: a copy, which the second pass keeps
        assertThat(once.events().first { it.eventId == second.eventId }).isNotSameInstanceAs(second)
        assertThat(twice).containsExactlyElementsIn(once).inOrder()
        twice.zip(once).forEach { (a, b) -> assertThat(a).isSameInstanceAs(b) }
    }

    @Test
    fun `a message with nothing before it starts a group`() {
        assertThat(latticeContinuationOf(previous = null, current = message("\$a", ADA))).isEqualTo(StartsGroup)
    }

    private fun continuationsOf(vararg oldestFirst: TimelineItem.Event): List<LatticeContinuation> =
        newestFirst(*oldestFirst).withLatticeContinuations().events().map { it.latticeContinuation }

    /** The items in the timeline's order, newest first. */
    private fun newestFirst(vararg oldestFirst: TimelineItem): List<TimelineItem> = oldestFirst.reversed()

    /** The events, oldest first again. */
    private fun List<TimelineItem>.events(): List<TimelineItem.Event> = filterIsInstance<TimelineItem.Event>().reversed()

    private fun message(
        eventId: String,
        sender: UserId,
        at: Long = 0L,
        content: TimelineItemEventContent = aTimelineItemTextContent(),
    ): TimelineItem.Event = aTimelineItemEvent(
        eventId = EventId(eventId),
        senderId = sender,
        senderDisplayName = sender.value.substringAfter('@').substringBefore(':'),
        content = content,
    ).copy(sentTimeMillis = at)

    private fun virtual(model: TimelineItemVirtualModel) =
        TimelineItem.Virtual(id = UniqueId(model.type + model.hashCode()), model = model)

    private fun aThreadRoot() = TimelineItemThreadInfo.ThreadRoot(
        summary = ThreadSummary(latestEvent = AsyncData.Uninitialized, numberOfReplies = 1),
        latestEventText = null,
    )

    private companion object {
        val ADA = UserId("@ada:example.org")
        val BEN = UserId("@ben:example.org")
        const val ONE_MINUTE = 60 * 1000L
        const val FIVE_MINUTES = 5 * ONE_MINUTE
    }
}
