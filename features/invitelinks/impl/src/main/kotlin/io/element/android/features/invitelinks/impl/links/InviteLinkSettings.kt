/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.links

import io.element.android.features.invitelinks.impl.service.InviteLinkObject
import io.element.android.libraries.matrix.api.room.RoomInfo
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Lattice: how long a new invite link lasts, and how often it can be used; null means never and no limit.
 */
data class InviteLinkSettings(
    val expiresInS: Long?,
    val maxUses: Long?,
) {
    companion object {
        /** 7 days, no limit: the first link of a space, as the spec says. */
        val DEFAULT = InviteLinkSettings(expiresInS = 604_800L, maxUses = null)

        /** The choices of "Expire after", which the service accepts, with null for "Never". */
        val EXPIRY_CHOICES: List<Long?> = listOf(1800L, 3600L, 21_600L, 43_200L, 86_400L, 604_800L, null)

        /** The choices of "Max number of uses", with null for "No limit". */
        val MAX_USES_CHOICES: List<Long?> = listOf(null, 1L, 5L, 10L, 25L, 50L, 100L)
    }
}

/** How long a link has left, or lasts, in the largest unit that fits. */
data class InviteRemainingTime(
    val unit: InviteTimeUnit,
    val count: Long,
)

enum class InviteTimeUnit {
    Days,
    Hours,
    Minutes,
}

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS
private const val MILLIS_PER_SECOND = 1000L

/** The settings a link was made with. */
fun InviteLinkObject.settings(): InviteLinkSettings = InviteLinkSettings(
    expiresInS = expiresAt?.let { ((it - createdAt).toDouble() / MILLIS_PER_SECOND).roundToLong() },
    maxUses = maxUses,
)

/** Whether a link still works: not expired, not used up. */
fun InviteLinkObject.isActive(now: Long): Boolean {
    if (expiresAt != null && expiresAt <= now) return false
    return maxUses == null || uses < maxUses
}

/**
 * The link to show rather than a new one: the newest active link of [userId] with the same [settings] and, if it
 * expires, at least half its lifetime left, so opening the screen twice doesn't make two links, and a link shown
 * doesn't run out right after it is sent. The service lists the newest first.
 */
fun pickReusableLink(links: List<InviteLinkObject>, userId: String, settings: InviteLinkSettings, now: Long): InviteLinkObject? {
    return links.firstOrNull { link ->
        if (link.createdBy != userId || !link.isActive(now) || link.settings() != settings) return@firstOrNull false
        val expiresAt = link.expiresAt ?: return@firstOrNull true
        (expiresAt - now) * 2 >= expiresAt - link.createdAt
    }
}

/** How long a link that expires at [expiresAt] has left, or null if it never expires. */
fun remainingTime(expiresAt: Long?, now: Long): InviteRemainingTime? {
    if (expiresAt == null) return null
    val left = max(0L, expiresAt - now)
    return when {
        left >= DAY_MS - HOUR_MS / 2 -> InviteRemainingTime(InviteTimeUnit.Days, max(1L, roundDiv(left, DAY_MS)))
        left >= HOUR_MS - MINUTE_MS / 2 -> InviteRemainingTime(InviteTimeUnit.Hours, max(1L, roundDiv(left, HOUR_MS)))
        else -> InviteRemainingTime(InviteTimeUnit.Minutes, max(1L, roundDiv(left, MINUTE_MS)))
    }
}

/** The length of a choice of "Expire after", in the largest unit it is a whole number of. */
fun durationOf(seconds: Long): InviteRemainingTime = when {
    seconds % (DAY_MS / MILLIS_PER_SECOND) == 0L -> InviteRemainingTime(InviteTimeUnit.Days, seconds / (DAY_MS / MILLIS_PER_SECOND))
    seconds % (HOUR_MS / MILLIS_PER_SECOND) == 0L -> InviteRemainingTime(InviteTimeUnit.Hours, seconds / (HOUR_MS / MILLIS_PER_SECOND))
    else -> InviteRemainingTime(InviteTimeUnit.Minutes, seconds / (MINUTE_MS / MILLIS_PER_SECOND))
}

/** Rounds half up, as `Math.round` in JavaScript. */
private fun roundDiv(value: Long, divisor: Long): Long = (value.toDouble() / divisor + 0.5).toLong()

/** The `matrix.to` link of a space's address, which anyone can join a public space with; null if it has none. */
fun RoomInfo.addressLink(): String? {
    val alias = canonicalAlias ?: alternativeAliases.firstOrNull() ?: return null
    return "https://matrix.to/#/${alias.value}"
}

/** A local part for a new address, from the space's name: "Harbour Club" gives `harbour-club`. */
fun localpartFromName(name: String): String = name
    .trim()
    .lowercase()
    .replace(Regex("\\s+"), "-")
    .replace(Regex("[^a-z0-9_-]+"), "")

/** What the user may type as a local part: spaces, colons and hashes become dashes. */
fun cleanLocalpart(text: String): String = text.replace(Regex("[\\s:#]+"), "-")
