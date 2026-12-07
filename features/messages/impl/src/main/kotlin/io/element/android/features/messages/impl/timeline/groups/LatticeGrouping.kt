/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.groups

import io.element.android.features.messages.impl.timeline.model.LatticeContinuation
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemThreadInfo
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAudioContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEncryptedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLegacyCallInviteContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLocationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemPollContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStateContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemUnknownContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVideoContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVoiceContent
import io.element.android.features.messages.impl.timeline.model.event.isRedacted
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemLastForwardIndicatorModel
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemTypingNotificationModel
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails

/** As the desktop's `CONTINUATION_MAX_INTERVAL`: a message more than this after the previous one starts a group. */
internal const val LATTICE_CONTINUATION_MAX_INTERVAL_MS = 5 * 60 * 1000L

/**
 * Lattice: decides, for every message, whether it starts a group in the Lattice layout or goes on under the previous one,
 * as the desktop does (element-web's `shouldFormContinuation` in MessagePanel.tsx, its default timeline):
 *
 * - both are messages of the same person, with the same display name and avatar (when both are known);
 * - at most five minutes after the previous one (the previous message, not the group's first);
 * - both removed, or neither;
 * - of the same type, where all of `m.room.message` (text, pictures, files, voice…) and `m.sticker` count as one;
 * - no thread summary on either side (see [LatticeContinuation.ContinuesUnlessThreadSummaries]).
 *
 * As on the desktop, a date separator breaks a group and the "new messages" line does not: it is skipped, as are the
 * typing notification and the forward pagination's placeholder. Anything else in between (a state event, a group of
 * them, a call's tile, the start of the room, a loading indicator) breaks it.
 *
 * The list is ordered newest first, as [io.element.android.features.messages.impl.timeline.factories.TimelineItemsFactory]
 * builds it. An item is copied only when its continuation changes.
 */
internal fun List<TimelineItem>.withLatticeContinuations(): List<TimelineItem> {
    if (isEmpty()) return this
    val result = ArrayList<TimelineItem>(size)
    for (index in indices) {
        val item = this[index]
        if (item !is TimelineItem.Event) {
            result.add(item)
            continue
        }
        val continuation = latticeContinuationOf(previous = previousShownBefore(index), current = item)
        result.add(if (item.latticeContinuation == continuation) item else item.copy(latticeContinuation = continuation))
    }
    return result
}

/** The item shown just before (above) the one at [index], skipping those that do not break a group; null for none. */
private fun List<TimelineItem>.previousShownBefore(index: Int): TimelineItem.Event? {
    var i = index + 1
    while (i < size) {
        when (val candidate = this[i]) {
            is TimelineItem.Event -> return candidate
            is TimelineItem.GroupedEvents -> return null
            is TimelineItem.Virtual -> when (candidate.model) {
                TimelineItemReadMarkerModel,
                TimelineItemTypingNotificationModel,
                TimelineItemLastForwardIndicatorModel -> i++
                else -> return null
            }
        }
    }
    return null
}

/**
 * Whether [current] goes on under [previous], the message shown before it, by the desktop's rules (see
 * [withLatticeContinuations]).
 */
internal fun latticeContinuationOf(previous: TimelineItem.Event?, current: TimelineItem.Event): LatticeContinuation {
    if (previous == null) return LatticeContinuation.StartsGroup
    val previousKind = previous.content.latticeMessageKind() ?: return LatticeContinuation.StartsGroup
    val currentKind = current.content.latticeMessageKind() ?: return LatticeContinuation.StartsGroup
    return when {
        current.sentTimeMillis - previous.sentTimeMillis > LATTICE_CONTINUATION_MAX_INTERVAL_MS -> LatticeContinuation.StartsGroup
        current.content.isRedacted() != previous.content.isRedacted() -> LatticeContinuation.StartsGroup
        previousKind != currentKind -> LatticeContinuation.StartsGroup
        !current.isSameSenderAs(previous) -> LatticeContinuation.StartsGroup
        current.isThreadRoot() || previous.isThreadRoot() -> LatticeContinuation.ContinuesUnlessThreadSummaries
        else -> LatticeContinuation.Continues
    }
}

/**
 * The same person, shown the same way. The display name and avatar are compared only when both are known: the SDK gives
 * every event of a person their current profile, so they differ only while one of them is still being loaded.
 */
private fun TimelineItem.Event.isSameSenderAs(other: TimelineItem.Event): Boolean {
    if (senderId != other.senderId) return false
    val profile = senderProfile as? ProfileDetails.Ready ?: return true
    val otherProfile = other.senderProfile as? ProfileDetails.Ready ?: return true
    return profile.displayName == otherProfile.displayName && profile.avatarUrl == otherProfile.avatarUrl
}

private fun TimelineItem.Event.isThreadRoot() = threadInfo is TimelineItemThreadInfo.ThreadRoot

/** The kind of message, for the desktop's "same type" rule, or null for what is never part of a group. */
private fun TimelineItemEventContent.latticeMessageKind(): String? = when (this) {
    // m.room.message and m.sticker: one kind. A removed message keeps its type on the desktop, and is mostly one of these.
    is TimelineItemTextBasedContent,
    is TimelineItemImageContent,
    is TimelineItemVideoContent,
    is TimelineItemAudioContent,
    is TimelineItemVoiceContent,
    is TimelineItemFileContent,
    is TimelineItemGalleryContent,
    is TimelineItemAttachmentsContent,
    is TimelineItemStickerContent,
    TimelineItemRedactedContent -> "m.room.message"
    is TimelineItemLocationContent -> if (mode is TimelineItemLocationContent.Mode.Live) "m.beacon_info" else "m.room.message"
    // m.room.encrypted, still undecrypted
    is TimelineItemEncryptedContent -> "m.room.encrypted"
    is TimelineItemPollContent -> "m.poll.start"
    // Shown as lines of their own, or as tiles: never part of a group
    TimelineItemUnknownContent,
    TimelineItemLegacyCallInviteContent,
    is TimelineItemRtcNotificationContent,
    is TimelineItemStateContent -> null
}
