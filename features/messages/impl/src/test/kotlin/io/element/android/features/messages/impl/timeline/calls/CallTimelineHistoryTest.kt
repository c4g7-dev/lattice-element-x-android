/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.calls

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.RtcNotificationState
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemDaySeparatorModel
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.OtherState
import io.element.android.libraries.matrix.api.timeline.item.event.StateContent
import io.element.android.libraries.matrix.api.timeline.item.event.TimelineItemDebugInfoProvider
import io.element.android.libraries.matrix.api.timeline.item.virtual.VirtualTimelineItem
import io.element.android.libraries.matrix.test.timeline.aTimelineItemDebugInfo
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import org.junit.Test

class CallTimelineHistoryTest {
    private val ada = UserId("@ada:example.org")
    private val ben = UserId("@ben:example.org")

    @Test
    fun `memberships are recognised as such, other state is not`() {
        val history = CallTimelineHistory()
        assertThat(history.isCallMembership(membership("m1", ada, "_ada_A", ts = 1, joined = true).event)).isTrue()
        val other = anEventTimelineItem(content = StateContent("", OtherState.Custom("org.example.custom")))
        assertThat(history.isCallMembership(other)).isFalse()
    }

    @Test
    fun `a call's tile gets the history of its call, from the membership the notification points at`() {
        val raw = listOf(
            membership("start", ada, "_ada_A", ts = 1_000, joined = true),
            notificationRaw(),
            membership("b", ben, "_ben_B", ts = 5_000, joined = true),
            membership("a-left", ada, "_ada_A", ts = 30_000, joined = false),
            membership("b-left", ben, "_ben_B", ts = 61_000, joined = false),
        )
        val tile = notificationItem(ts = 1_200, json = notificationJson(membership = "start", ring = true))
        val result = CallTimelineHistory().process(raw, listOf(tile))
        val content = (result.single() as TimelineItem.Event).content as TimelineItemRtcNotificationContent
        assertThat(content.history).isEqualTo(CallHistory(startTs = 1_000, endTs = 61_000, joinedUserIds = listOf(ada, ben)))
        assertThat(content.info?.isRing).isTrue()
        assertThat(content.info?.membershipEventId).isEqualTo(EventId("\$start"))
    }

    @Test
    fun `a call announced twice has one tile`() {
        val first = notificationItem(ts = 1_000, json = null)
        val second = notificationItem(ts = 12_000, json = null)
        // Newest first
        val result = CallTimelineHistory().process(emptyList(), listOf(second, first))
        assertThat(result.map { it.identifier() }).containsExactly(second.identifier())
    }

    @Test
    fun `a day with nothing but memberships loses its separator`() {
        val raw = listOf(
            MatrixTimelineItem.Virtual(UniqueId("day1"), VirtualTimelineItem.DayDivider(0)),
            MatrixTimelineItem.Event(UniqueId("text"), anEventTimelineItem(eventId = EventId("\$text"))),
            MatrixTimelineItem.Virtual(UniqueId("day2"), VirtualTimelineItem.DayDivider(86_400_000)),
            membership("m1", ada, "_ada_A", ts = 86_500_000, joined = true),
            membership("m2", ada, "_ada_A", ts = 86_600_000, joined = false),
        )
        val items = listOf(
            TimelineItem.Virtual(UniqueId("day2"), TimelineItemDaySeparatorModel("Tuesday")),
            aTimelineItemEvent(),
            TimelineItem.Virtual(UniqueId("day1"), TimelineItemDaySeparatorModel("Monday")),
        )
        val result = CallTimelineHistory().process(raw, items)
        assertThat(result).containsExactly(items[1], items[2]).inOrder()
    }

    @Test
    fun `without calls the rows are left as they are`() {
        val items = listOf(aTimelineItemEvent(), aTimelineItemEvent())
        assertThat(CallTimelineHistory().process(emptyList(), items)).isSameInstanceAs(items)
    }

    @Test
    fun `each event's JSON is read once`() {
        var reads = 0
        val raw = listOf(
            MatrixTimelineItem.Event(
                UniqueId("m"),
                anEventTimelineItem(
                    eventId = EventId("\$m"),
                    sender = ada,
                    timestamp = 1_000,
                    content = StateContent("_ada_A", OtherState.Custom("org.matrix.msc3401.call.member")),
                    debugInfoProvider = TimelineItemDebugInfoProvider {
                        reads++
                        aTimelineItemDebugInfo(originalJson = """{"content":{"application":"m.call"}}""")
                    },
                ),
            )
        )
        val history = CallTimelineHistory()
        val tile = notificationItem(ts = 1_100, json = null)
        history.process(raw, listOf(tile))
        history.process(raw, listOf(tile))
        assertThat(reads).isEqualTo(1)
    }

    private fun TimelineItem.identifier() = (this as TimelineItem.Event).id

    private fun membership(id: String, sender: UserId, key: String, ts: Long, joined: Boolean) = MatrixTimelineItem.Event(
        UniqueId(id),
        anEventTimelineItem(
            eventId = EventId("\$$id"),
            sender = sender,
            timestamp = ts,
            content = StateContent(key, OtherState.Custom("org.matrix.msc3401.call.member")),
            debugInfoProvider = TimelineItemDebugInfoProvider {
                aTimelineItemDebugInfo(originalJson = if (joined) """{"content":{"application":"m.call"}}""" else """{"content":{}}""")
            },
        ),
    )

    private fun notificationRaw() = MatrixTimelineItem.Event(UniqueId("notification"), anEventTimelineItem(eventId = EventId("\$notification")))

    private fun notificationJson(membership: String, ring: Boolean) =
        """{"origin_server_ts":1200,"content":{"notification_type":"${if (ring) "ring" else "notify"}","lifetime":30000,""" +
            """"m.relates_to":{"rel_type":"m.reference","event_id":"${'$'}$membership"}}}"""

    private fun notificationItem(ts: Long, json: String?) = aTimelineItemEvent(
        senderId = ada,
        content = TimelineItemRtcNotificationContent(CallIntent.AUDIO, RtcNotificationState.Started),
        debugInfo = aTimelineItemDebugInfo(originalJson = json),
    ).copy(sentTimeMillis = ts)
}
