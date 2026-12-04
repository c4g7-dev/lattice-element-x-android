/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.calls

import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.OtherState
import io.element.android.libraries.matrix.api.timeline.item.event.StateContent
import io.element.android.libraries.matrix.api.timeline.item.virtual.VirtualTimelineItem

/**
 * Lattice: follows the calls of the loaded history, so that a call's tile can say what became of the call (ended,
 * and how long it took, or missed), as the desktop app's tiles do.
 *
 * The room's history has every device joining and leaving a call as a membership event in the room's state. The
 * timeline loads them (they are not shown: [isCallMembership] rows get no item) and they are read here, in order,
 * from the membership a call's notification points at to the moment the last device left.
 *
 * Reading whether a membership joined or left needs the event's JSON, through the SDK; what was read is kept by event
 * id, so each event is read once.
 */
internal class CallTimelineHistory {
    private val joinedByEventId = HashMap<String, Boolean>()
    private val infoByEventId = HashMap<String, CallNotificationInfo>()

    /** Whether the event is a device's membership of a call: it is read, never shown. */
    fun isCallMembership(event: EventTimelineItem): Boolean {
        val content = (event.content as? StateContent)?.content
        return content is OtherState.Custom && content.eventType in CALL_MEMBER_EVENT_TYPES
    }

    /**
     * Gives the call tiles of [items] what the history tells of their calls, leaves out the second tile of a call that
     * was announced twice, and the day separators of days that had nothing but memberships.
     *
     * @param raw the timeline as the SDK has it, oldest first, memberships included.
     * @param items the timeline's rows, newest first, without the memberships.
     */
    fun process(raw: List<MatrixTimelineItem>, items: List<TimelineItem>): List<TimelineItem> {
        val changes = membershipChanges(raw)
        val emptyDays = daysWithOnlyMemberships(raw)
        val oldestFirst = items.asReversed()
        val hidden = mergedCallTiles(
            oldestFirst.map { item ->
                val event = item as? TimelineItem.Event
                if (event?.content is TimelineItemRtcNotificationContent) CallTileCandidate(event.senderId, event.sentTimeMillis) else null
            }
        )
        if (hidden.isEmpty() && emptyDays.isEmpty() && oldestFirst.none { (it as? TimelineItem.Event)?.content is TimelineItemRtcNotificationContent }) {
            return items
        }
        val result = ArrayList<TimelineItem>(items.size)
        oldestFirst.forEachIndexed { index, item ->
            if (index in hidden) return@forEachIndexed
            if (item is TimelineItem.Virtual && item.id in emptyDays) return@forEachIndexed
            val content = (item as? TimelineItem.Event)?.content as? TimelineItemRtcNotificationContent
            if (item is TimelineItem.Event && content != null) {
                val info = notificationInfo(item)
                val history = historyOfCall(
                    changes = changes,
                    notificationTs = item.sentTimeMillis,
                    sender = item.senderId,
                    membershipEventId = info?.membershipEventId,
                )
                result.add(item.copy(content = content.copy(info = info, history = history)))
            } else {
                result.add(item)
            }
        }
        return result.asReversed()
    }

    private fun membershipChanges(raw: List<MatrixTimelineItem>): List<CallMembershipChange> {
        return raw.mapNotNull { item ->
            val event = (item as? MatrixTimelineItem.Event)?.event ?: return@mapNotNull null
            if (!isCallMembership(event)) return@mapNotNull null
            val eventId = event.eventId ?: return@mapNotNull null
            val joined = joinedByEventId[eventId.value]
                ?: isJoinedCallMembership(event.timelineItemDebugInfoProvider().originalJson)?.also { joinedByEventId[eventId.value] = it }
                ?: return@mapNotNull null
            CallMembershipChange(
                eventId = eventId,
                ts = event.timestamp,
                userId = event.sender,
                key = (event.content as StateContent).stateKey,
                joined = joined,
            )
        }
    }

    private fun notificationInfo(event: TimelineItem.Event): CallNotificationInfo? {
        val eventId = event.eventId ?: return null
        infoByEventId[eventId.value]?.let { return it }
        return callNotificationInfoOf(event.timelineItemDebugInfoProvider().originalJson)?.also { infoByEventId[eventId.value] = it }
    }

    /** The day separators under which the SDK put nothing but memberships, which have no row. */
    private fun daysWithOnlyMemberships(raw: List<MatrixTimelineItem>): Set<UniqueId> {
        val result = mutableSetOf<UniqueId>()
        var day: UniqueId? = null
        var hasMembership = false
        var hasOther = false
        fun closeDay() {
            val current = day
            if (current != null && hasMembership && !hasOther) result.add(current)
        }
        for (item in raw) {
            when (item) {
                is MatrixTimelineItem.Virtual -> if (item.virtual is VirtualTimelineItem.DayDivider) {
                    closeDay()
                    day = item.uniqueId
                    hasMembership = false
                    hasOther = false
                }
                is MatrixTimelineItem.Event -> if (isCallMembership(item.event)) hasMembership = true else hasOther = true
                MatrixTimelineItem.Other -> Unit
            }
        }
        closeDay()
        return result
    }
}
