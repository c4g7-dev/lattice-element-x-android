/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.calls

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test

class CallTilesTest {
    private val ada = UserId("@ada:example.org")
    private val ben = UserId("@ben:example.org")
    private val cleo = UserId("@cleo:example.org")

    private fun facts(
        ongoing: Boolean = false,
        outgoing: Boolean = false,
        ring: Boolean = false,
        ringUntil: Long? = null,
        now: Long = 10_000,
        inCall: List<UserId> = emptyList(),
        joined: Boolean = false,
        canJoin: Boolean = true,
        declined: Boolean = false,
        history: CallHistory? = null,
    ) = CallFacts(
        ongoing = ongoing,
        outgoing = outgoing,
        startedBy = ada,
        ring = ring,
        ringUntil = ringUntil,
        now = now,
        inCall = inCall,
        joined = joined,
        canJoin = canJoin,
        declined = declined,
        startTs = 1_000,
        history = history,
    )

    @Test
    fun `a running call can be joined`() {
        val outcome = callTileOutcome(facts(ongoing = true, inCall = listOf(ada, ben)))
        assertThat(outcome).isEqualTo(CallTileOutcome(CallTileState.Ongoing, button = CallTileButton.Join))
    }

    @Test
    fun `a running call the user is in has no button`() {
        val outcome = callTileOutcome(facts(ongoing = true, inCall = listOf(ada, ben), joined = true))
        assertThat(outcome).isEqualTo(CallTileOutcome(CallTileState.Ongoing))
    }

    @Test
    fun `a running call the user may not join has its button disabled`() {
        val outcome = callTileOutcome(facts(ongoing = true, inCall = listOf(ada), canJoin = false))
        assertThat(outcome.button).isEqualTo(CallTileButton.Join)
        assertThat(outcome.isButtonEnabled).isFalse()
    }

    @Test
    fun `a call rings while only the caller is in it and its lifetime lasts`() {
        assertThat(callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada))).state)
            .isEqualTo(CallTileState.Ringing)
        // Picked up
        assertThat(callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada, ben))).state)
            .isEqualTo(CallTileState.Ongoing)
        // Rung out
        assertThat(callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 5_000, inCall = listOf(ada))).state)
            .isEqualTo(CallTileState.Ongoing)
        // Declined
        assertThat(callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada), declined = true)).state)
            .isEqualTo(CallTileState.Ongoing)
    }

    @Test
    fun `a call ringing for the user can be declined or joined`() {
        val outcome = callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada)))
        assertThat(outcome).isEqualTo(
            CallTileOutcome(CallTileState.Ringing, button = CallTileButton.Join, canDecline = true)
        )
    }

    @Test
    fun `only a call that rings for the user, who is not in it, offers Decline`() {
        // The user's own call ringing the other side
        assertThat(callTileOutcome(facts(ongoing = true, outgoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada), joined = true)).canDecline)
            .isFalse()
        assertThat(callTileOutcome(facts(ongoing = true, outgoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada))).canDecline)
            .isFalse()
        // Answered on another device of the user's
        assertThat(callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada), joined = true)).canDecline)
            .isFalse()
        // Picked up by somebody else, rung out, or only notifying
        assertThat(callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada, ben))).canDecline).isFalse()
        assertThat(callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 5_000, inCall = listOf(ada))).canDecline).isFalse()
        assertThat(callTileOutcome(facts(ongoing = true, ring = false, inCall = listOf(ada))).canDecline).isFalse()
    }

    @Test
    fun `a call the user declined while it still runs stops ringing and can still be joined`() {
        val outcome = callTileOutcome(facts(ongoing = true, ring = true, ringUntil = 20_000, inCall = listOf(ada), declined = true))
        assertThat(outcome).isEqualTo(CallTileOutcome(CallTileState.Ongoing, button = CallTileButton.Join))
    }

    @Test
    fun `a call that is over and was declined says so, without a button`() {
        assertThat(callTileOutcome(facts(declined = true))).isEqualTo(CallTileOutcome(CallTileState.Declined))
    }

    @Test
    fun `a call that is over says how long it took when the history shows its end`() {
        val outcome = callTileOutcome(facts(history = CallHistory(startTs = 1_000, endTs = 7_500, joinedUserIds = listOf(ada, ben))))
        assertThat(outcome).isEqualTo(CallTileOutcome(CallTileState.Ended, durationMillis = 6_500))
    }

    @Test
    fun `a call that is over without its end in the history is only ended`() {
        assertThat(callTileOutcome(facts())).isEqualTo(CallTileOutcome(CallTileState.Ended))
        val open = CallHistory(startTs = 1_000, endTs = null, joinedUserIds = listOf(ada))
        assertThat(callTileOutcome(facts(history = open))).isEqualTo(CallTileOutcome(CallTileState.Ended))
    }

    @Test
    fun `a ringing call nobody answered is missed, and can be called back by the one who was called`() {
        val history = CallHistory(startTs = 1_000, endTs = 31_000, joinedUserIds = listOf(ada))
        assertThat(callTileOutcome(facts(ring = true, history = history)))
            .isEqualTo(CallTileOutcome(CallTileState.Missed, button = CallTileButton.CallBack))
        // The caller sees "No answer", without a button
        assertThat(callTileOutcome(facts(ring = true, outgoing = true, history = history)))
            .isEqualTo(CallTileOutcome(CallTileState.Missed))
        // Not allowed to call
        assertThat(callTileOutcome(facts(ring = true, canJoin = false, history = history)))
            .isEqualTo(CallTileOutcome(CallTileState.Missed))
    }

    @Test
    fun `a call that only notified is not missed when nobody came`() {
        val history = CallHistory(startTs = 1_000, endTs = 31_000, joinedUserIds = listOf(ada))
        assertThat(callTileOutcome(facts(ring = false, history = history)).state).isEqualTo(CallTileState.Ended)
    }

    @Test
    fun `a ringing call that was answered ended`() {
        val history = CallHistory(startTs = 1_000, endTs = 61_000, joinedUserIds = listOf(ada, ben))
        assertThat(callTileOutcome(facts(ring = true, history = history)))
            .isEqualTo(CallTileOutcome(CallTileState.Ended, durationMillis = 60_000))
    }

    @Test
    fun `a call ends when the last device leaves`() {
        val changes = listOf(
            change("a1", ts = 1_000, ada, "_ada_A", joined = true),
            change("b1", ts = 2_000, ben, "_ben_B", joined = true),
            change("a2", ts = 3_000, ada, "_ada_A", joined = false),
            // Ben's second device
            change("b2", ts = 4_000, ben, "_ben_C", joined = true),
            change("b3", ts = 5_000, ben, "_ben_B", joined = false),
            change("b4", ts = 6_000, ben, "_ben_C", joined = false),
            // A later call
            change("c1", ts = 9_000, cleo, "_cleo_D", joined = true),
        )
        assertThat(summariseCall(1_000, changes)).isEqualTo(CallHistory(startTs = 1_000, endTs = 6_000, joinedUserIds = listOf(ada, ben)))
    }

    @Test
    fun `a leave of a device that was not in the call does not end it`() {
        val changes = listOf(
            change("a1", ts = 1_000, ada, "_ada_A", joined = true),
            change("x1", ts = 2_000, ben, "_ben_B", joined = false),
        )
        assertThat(summariseCall(1_000, changes).endTs).isNull()
    }

    @Test
    fun `the history of a call starts at the membership its notification points at`() {
        val changes = listOf(
            change("old", ts = 100, ada, "_ada_A", joined = true),
            change("old2", ts = 200, ada, "_ada_A", joined = false),
            change("start", ts = 1_000, ada, "_ada_A", joined = true),
            change("end", ts = 4_000, ada, "_ada_A", joined = false),
        )
        val history = historyOfCall(changes, notificationTs = 1_100, sender = ada, membershipEventId = EventId("\$start"))
        assertThat(history).isEqualTo(CallHistory(startTs = 1_000, endTs = 4_000, joinedUserIds = listOf(ada)))
    }

    @Test
    fun `without the membership it points at, the sender's latest join before the notification starts the call`() {
        val changes = listOf(
            change("old", ts = 100, ada, "_ada_A", joined = true),
            change("old2", ts = 200, ada, "_ada_A", joined = false),
            change("start", ts = 1_000, ada, "_ada_A", joined = true),
            change("b", ts = 2_000, ben, "_ben_B", joined = true),
            change("end1", ts = 3_000, ada, "_ada_A", joined = false),
            change("end2", ts = 8_000, ben, "_ben_B", joined = false),
        )
        val history = historyOfCall(changes, notificationTs = 1_100, sender = ada, membershipEventId = null)
        assertThat(history).isEqualTo(CallHistory(startTs = 1_000, endTs = 8_000, joinedUserIds = listOf(ada, ben)))
    }

    @Test
    fun `a call whose start is not in the loaded history has no history`() {
        val changes = listOf(change("late", ts = 90_000, ada, "_ada_A", joined = true))
        assertThat(historyOfCall(changes, notificationTs = 1_000, sender = ada, membershipEventId = EventId("\$gone"))).isNull()
    }

    @Test
    fun `two notifications of one sender close together are one tile, the later one`() {
        val rows = listOf(
            CallTileCandidate(ada, ts = 1_000),
            CallTileCandidate(ada, ts = 20_000),
            null,
            CallTileCandidate(ada, ts = 25_000),
            CallTileCandidate(ben, ts = 26_000),
            CallTileCandidate(ben, ts = 90_000),
        )
        assertThat(mergedCallTiles(rows)).containsExactly(0)
    }

    @Test
    fun `a membership with content is joined, an empty one left`() {
        assertThat(isActiveCallMembership(JsonObject(mapOf("application" to JsonPrimitive("m.call"))))).isTrue()
        assertThat(isActiveCallMembership(JsonObject(emptyMap()))).isFalse()
        assertThat(isActiveCallMembership(null)).isFalse()
        assertThat(isActiveCallMembership(JsonObject(mapOf("memberships" to JsonArray(emptyList()))))).isFalse()
        assertThat(isActiveCallMembership(JsonObject(mapOf("memberships" to JsonArray(listOf(JsonObject(emptyMap()))))))).isTrue()
    }

    @Test
    fun `a membership event's JSON says whether the device joined`() {
        assertThat(isJoinedCallMembership("""{"type":"org.matrix.msc3401.call.member","content":{"application":"m.call","call_id":""}}""")).isTrue()
        assertThat(isJoinedCallMembership("""{"type":"org.matrix.msc3401.call.member","content":{}}""")).isFalse()
        assertThat(isJoinedCallMembership("not json")).isNull()
        assertThat(isJoinedCallMembership(null)).isNull()
    }

    @Test
    fun `a ringing notification's JSON gives the membership it points at and until when it rings`() {
        val json = """
            {"type":"org.matrix.msc4075.rtc.notification","origin_server_ts":1000000,
             "content":{"notification_type":"ring","lifetime":30000,"sender_ts":1000500,
                        "m.relates_to":{"rel_type":"m.reference","event_id":"${'$'}membership"}}}
        """.trimIndent()
        assertThat(callNotificationInfoOf(json)).isEqualTo(
            CallNotificationInfo(membershipEventId = EventId("\$membership"), isRing = true, ringUntilMillis = 1_030_500)
        )
    }

    @Test
    fun `a notifying notification does not ring, and a lifetime is capped`() {
        val notify = """{"origin_server_ts":1000,"content":{"notification_type":"notify"}}"""
        assertThat(callNotificationInfoOf(notify)).isEqualTo(CallNotificationInfo(membershipEventId = null, isRing = false, ringUntilMillis = null))
        // A sender's clock far off is not trusted; an endless lifetime rings two minutes at most
        val ring = """{"origin_server_ts":1000000,"content":{"notification_type":"ring","lifetime":99999999,"sender_ts":5}}"""
        assertThat(callNotificationInfoOf(ring)?.ringUntilMillis).isEqualTo(1_000_000 + MAX_RING_MILLIS)
    }

    @Test
    fun `the clock of a running call`() {
        assertThat(formatCallClock(6_400)).isEqualTo("0:06")
        assertThat(formatCallClock(252_000)).isEqualTo("4:12")
        assertThat(formatCallClock(3_723_000)).isEqualTo("1:02:03")
        assertThat(formatCallClock(-5_000)).isEqualTo("0:00")
    }

    @Test
    fun `how long a call lasted`() {
        assertThat(callDurationOf(300)).isEqualTo(CallDuration.Seconds(1))
        assertThat(callDurationOf(6_900)).isEqualTo(CallDuration.Seconds(6))
        assertThat(callDurationOf(4 * 60_000L + 59_000)).isEqualTo(CallDuration.Minutes(4))
        assertThat(callDurationOf(60 * 60_000L)).isEqualTo(CallDuration.Hours(1, 0))
        assertThat(callDurationOf(72 * 60_000L)).isEqualTo(CallDuration.Hours(1, 12))
    }

    private fun change(id: String, ts: Long, userId: UserId, key: String, joined: Boolean) =
        CallMembershipChange(eventId = EventId("\$$id"), ts = ts, userId = userId, key = key, joined = joined)
}
