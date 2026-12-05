/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.calls

import androidx.compose.runtime.Immutable
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/*
 * Lattice: what the timeline shows of a call, decided here from plain facts, as the desktop app does
 * (apps/web/src/intercom/CallTile.ts): which tiles of one call are shown as one (the merge rule), what became of a
 * call (from who joined and left it), and what its tile says (the state and its button).
 */

/**
 * Two tiles of calls from one person in one room that start within this of each other are one call: the second
 * announcement of a call that was set up twice (a reconnect, a second ring).
 */
internal const val CALL_MERGE_WINDOW_MILLIS = 30_000L

/** The longest a call rings, whatever its notification says. */
internal const val MAX_RING_MILLIS = 120_000L

/** The most people shown as avatars on the tile of a running call; the rest are counted. */
internal const val MAX_CALL_TILE_AVATARS = 4

/** The event types of a device's membership of a call, kept in the room's state. */
internal val CALL_MEMBER_EVENT_TYPES = setOf("org.matrix.msc3401.call.member", "m.call.member")

/** Somebody's device joining or leaving a call, as the room's history has it. */
internal data class CallMembershipChange(
    val eventId: EventId?,
    /** When, in ms since the epoch. */
    val ts: Long,
    /** Whose device. */
    val userId: UserId,
    /** What tells that device's membership from the others: the state key. */
    val key: String,
    /** Whether it joined (or renewed its membership); otherwise it left. */
    val joined: Boolean,
)

/** What became of a call, as far as the room's history tells. */
@Immutable
data class CallHistory(
    /** When the membership the call started with was sent, in ms since the epoch. */
    val startTs: Long,
    /** When the last device left: null while the history does not show the end. */
    val endTs: Long?,
    /** Everybody who was in the call at some time, in the order they joined. */
    val joinedUserIds: List<UserId>,
)

/** What a call's notification says of itself, read from the event: whether it rings and until when. */
@Immutable
data class CallNotificationInfo(
    /** The membership event the call started with, which the notification points at. */
    val membershipEventId: EventId?,
    /** Whether the call rings the other side (a call to one person), rather than only notifying. */
    val isRing: Boolean,
    /** Until when it rings, in ms since the epoch, if it rings. */
    val ringUntilMillis: Long?,
)

/** What a call's tile says about the call. */
enum class CallTileState {
    /** The call is running. */
    Ongoing,

    /** It rings and nobody has answered yet. */
    Ringing,

    /** It is over. */
    Ended,

    /** It is over and was not answered. */
    Missed,

    /** It was turned down. */
    Declined,
}

/** A button of a call's tile. */
enum class CallTileButton {
    Join,
    CallBack,
}

/** What is known of a call announced by a notification. */
internal data class CallFacts(
    /** Whether the call is running and this is its tile. */
    val ongoing: Boolean,
    /** Whether the user started it themselves. */
    val outgoing: Boolean,
    /** Who started it. */
    val startedBy: UserId,
    /** Whether the call rings the other side, rather than only notifying. */
    val ring: Boolean,
    /** Until when it rings, in ms since the epoch. */
    val ringUntil: Long?,
    /** The time now, in ms since the epoch. */
    val now: Long,
    /** Who is in the call right now. */
    val inCall: List<UserId>,
    /** Whether the user is in the call themselves. */
    val joined: Boolean,
    /** Whether the user may join calls in the room. */
    val canJoin: Boolean,
    /** Whether the call was declined: in a direct chat by either side, and in any room by the user themselves. */
    val declined: Boolean,
    /** When the call started, in ms since the epoch. */
    val startTs: Long,
    /** What the room's history tells of the call, if it tells anything. */
    val history: CallHistory?,
)

/** What a call's tile shows. */
@Immutable
data class CallTileOutcome(
    val state: CallTileState,
    /** How long the call took, in ms, for one that is over and whose end is known. */
    val durationMillis: Long? = null,
    /** The tile's button, if it has one. */
    val button: CallTileButton? = null,
    /** Whether the button can be used now. */
    val isButtonEnabled: Boolean = true,
    /** Whether the tile offers Decline before its button: a call ringing for the user, as on the desktop. */
    val canDecline: Boolean = false,
)

/**
 * The state mapping: what the tile of a call says, from what is known of the call.
 *
 * - A running call is [CallTileState.Ongoing]; while it rings and nobody but the caller is in it,
 *   [CallTileState.Ringing]. The user can join it, unless they are in it; a call ringing for the user can also be
 *   declined, which ends its ringing for them.
 * - A call that is over was [CallTileState.Declined] if somebody declined it; [CallTileState.Missed] if it rang
 *   and nobody but the caller was ever in it; otherwise [CallTileState.Ended], with how long it took where the
 *   room's history shows its end.
 */
internal fun callTileOutcome(facts: CallFacts): CallTileOutcome {
    if (facts.ongoing) {
        val othersInCall = facts.inCall.any { it != facts.startedBy }
        val ringing = facts.ring && !facts.declined && !othersInCall && facts.ringUntil != null && facts.now < facts.ringUntil
        val state = if (ringing) CallTileState.Ringing else CallTileState.Ongoing
        return if (facts.joined) {
            CallTileOutcome(state)
        } else {
            CallTileOutcome(
                state = state,
                button = CallTileButton.Join,
                isButtonEnabled = facts.canJoin,
                canDecline = ringing && !facts.outgoing,
            )
        }
    }
    if (facts.declined) return CallTileOutcome(CallTileState.Declined)

    val history = facts.history
    val answered = history?.joinedUserIds?.any { it != facts.startedBy } ?: false
    // Only what the history shows from start to end tells that nobody picked up.
    if (facts.ring && history?.endTs != null && !answered) {
        val callBack = !facts.outgoing && facts.canJoin
        return CallTileOutcome(CallTileState.Missed, button = CallTileButton.CallBack.takeIf { callBack })
    }
    val duration = history?.endTs?.let { it - facts.startTs }?.takeIf { it > 0 }
    return CallTileOutcome(CallTileState.Ended, durationMillis = duration)
}

/**
 * Whether the content of a call membership event says that the device is in the call: one that left has an empty
 * content (or, in the oldest form, an empty list of memberships).
 */
internal fun isActiveCallMembership(content: JsonObject?): Boolean {
    if (content == null || content.isEmpty()) return false
    val memberships = content["memberships"]
    if (memberships is JsonArray) return memberships.isNotEmpty()
    return true
}

/**
 * Follows a call from its first membership to the moment nobody is left in it.
 *
 * @param startTs when the call started.
 * @param changes the membership changes of the room from the one that started the call on, in order.
 */
internal fun summariseCall(startTs: Long, changes: List<CallMembershipChange>): CallHistory {
    val inCall = mutableSetOf<String>()
    val joinedUserIds = mutableListOf<UserId>()
    for (change in changes) {
        if (change.joined) {
            inCall.add(change.key)
            if (change.userId !in joinedUserIds) joinedUserIds.add(change.userId)
        } else if (inCall.remove(change.key) && inCall.isEmpty()) {
            return CallHistory(startTs = startTs, endTs = change.ts, joinedUserIds = joinedUserIds)
        }
    }
    return CallHistory(startTs = startTs, endTs = null, joinedUserIds = joinedUserIds)
}

/**
 * The changes that tell what became of the call a notification announced, from the membership the call started
 * with: the one the notification points at, or else the latest membership of its sender that joined at most
 * [CALL_MERGE_WINDOW_MILLIS] before it. Null when the history does not hold that membership.
 *
 * @param changes every membership change of the loaded history, in order.
 * @param notificationTs when the notification was sent.
 * @param sender who sent the notification, and so started the call.
 * @param membershipEventId the membership the notification points at, if it points at one.
 */
internal fun historyOfCall(
    changes: List<CallMembershipChange>,
    notificationTs: Long,
    sender: UserId,
    membershipEventId: EventId?,
): CallHistory? {
    var start = membershipEventId?.let { id -> changes.indexOfFirst { it.eventId == id } } ?: -1
    if (start < 0) {
        start = changes.indexOfLast { change ->
            change.joined && change.userId == sender && change.ts <= notificationTs && notificationTs - change.ts <= CALL_MERGE_WINDOW_MILLIS
        }
    }
    if (start < 0) return null
    return summariseCall(changes[start].ts, changes.subList(start, changes.size))
}

/** A notification's tile, for the merge rule. */
internal data class CallTileCandidate(
    val sender: UserId,
    val ts: Long,
)

/**
 * The merge rule: which of the timeline's rows are left out because the row next to them shows the same call.
 *
 * @param rows the rows the timeline shows, oldest first: a candidate for a call's tile, or null for any other row
 *     (which parts two tiles: only neighbours are merged).
 * @param windowMillis how far apart two notifications of one call can be.
 * @return the indexes of the rows that get no tile of their own: of two notifications the earlier one, as the
 *     later one is the one the running call belongs to.
 */
internal fun mergedCallTiles(rows: List<CallTileCandidate?>, windowMillis: Long = CALL_MERGE_WINDOW_MILLIS): Set<Int> {
    val hidden = mutableSetOf<Int>()
    var kept: Int? = null
    rows.forEachIndexed { index, row ->
        val keptIndex = kept
        val previous = keptIndex?.let { rows[it] }
        if (row == null || previous == null || !isSameCall(previous, row, windowMillis)) {
            kept = row?.let { index }
            return@forEachIndexed
        }
        hidden.add(keptIndex)
        kept = index
    }
    return hidden
}

private fun isSameCall(earlier: CallTileCandidate, later: CallTileCandidate, windowMillis: Long): Boolean =
    earlier.sender == later.sender && kotlin.math.abs(later.ts - earlier.ts) <= windowMillis

/**
 * What a call notification's event says of the call, from its JSON: the membership it points at, whether it rings
 * and for how long. Null if the JSON cannot be read.
 */
internal fun callNotificationInfoOf(eventJson: String?): CallNotificationInfo? {
    val event = parseObject(eventJson) ?: return null
    val content = event["content"] as? JsonObject ?: return null
    val relatesTo = content["m.relates_to"] as? JsonObject
    val membershipEventId = (relatesTo?.get("event_id") as? JsonPrimitive)?.takeIf { it.isString }?.content
    val isRing = (content["notification_type"] as? JsonPrimitive)?.content == "ring"
    val serverTs = (event["origin_server_ts"] as? JsonPrimitive)?.longOrNull
    val senderTs = (content["sender_ts"] as? JsonPrimitive)?.longOrNull
    // The sender's clock, unless it is far from the server's.
    val announcedAt = when {
        senderTs != null && serverTs != null && kotlin.math.abs(senderTs - serverTs) <= 20_000 -> senderTs
        else -> serverTs
    }
    val lifetime = (content["lifetime"] as? JsonPrimitive)?.longOrNull ?: 0L
    val ringUntil = if (isRing && announcedAt != null) announcedAt + lifetime.coerceIn(0, MAX_RING_MILLIS) else null
    return CallNotificationInfo(
        membershipEventId = membershipEventId?.let { runCatchingExceptions { EventId(it) }.getOrNull() },
        isRing = isRing,
        ringUntilMillis = ringUntil,
    )
}

/** Whether a call membership event's JSON says the device is in the call, or null if it cannot be read. */
internal fun isJoinedCallMembership(eventJson: String?): Boolean? {
    val event = parseObject(eventJson) ?: return null
    return isActiveCallMembership(event["content"] as? JsonObject)
}

private val json = Json { ignoreUnknownKeys = true }

private fun parseObject(eventJson: String?): JsonObject? {
    if (eventJson.isNullOrBlank()) return null
    return runCatchingExceptions { json.parseToJsonElement(eventJson) as? JsonObject }.getOrNull()
}

/** The counter of a running call: "0:06", "4:12", "1:02:03". Never negative. */
internal fun formatCallClock(elapsedMillis: Long): String {
    val totalSeconds = (elapsedMillis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = totalSeconds % 3600 / 60
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$seconds" else "$minutes:$seconds"
}

/** How long a call lasted, as the tile says it: seconds under a minute, minutes under an hour, then hours and minutes. */
internal sealed interface CallDuration {
    data class Seconds(val seconds: Long) : CallDuration
    data class Minutes(val minutes: Long) : CallDuration
    data class Hours(val hours: Long, val minutes: Long) : CallDuration
}

/** Seconds and minutes are rounded down; a call of less than a second is one second. */
internal fun callDurationOf(durationMillis: Long): CallDuration {
    val totalSeconds = (durationMillis / 1000).coerceAtLeast(1)
    if (totalSeconds < 60) return CallDuration.Seconds(totalSeconds)
    val totalMinutes = totalSeconds / 60
    if (totalMinutes < 60) return CallDuration.Minutes(totalMinutes)
    return CallDuration.Hours(totalMinutes / 60, totalMinutes % 60)
}
