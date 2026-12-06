/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.element.android.features.invitelinks.impl.R
import io.element.android.features.invitelinks.impl.links.InviteRemainingTime
import io.element.android.features.invitelinks.impl.links.InviteTimeUnit
import io.element.android.features.invitelinks.impl.links.durationOf
import io.element.android.features.invitelinks.impl.service.InviteErrorKind

/** The one-liner of an error, with no codes. */
@Composable
internal fun inviteErrorText(kind: InviteErrorKind): String = stringResource(
    when (kind) {
        InviteErrorKind.Invalid -> R.string.lattice_invites_error_invalid
        InviteErrorKind.Banned -> R.string.lattice_invites_error_banned
        InviteErrorKind.RateLimited -> R.string.lattice_invites_error_rate_limited
        InviteErrorKind.Unreachable -> R.string.lattice_invites_error_unreachable
        InviteErrorKind.OwnServerOnly -> R.string.lattice_invites_error_own_server_only
        InviteErrorKind.Forbidden -> R.string.lattice_invites_error_forbidden
        InviteErrorKind.HelperTimeout -> R.string.lattice_invites_error_helper_timeout
        InviteErrorKind.AddressTaken -> R.string.lattice_invites_error_address_taken
        InviteErrorKind.Failed -> R.string.lattice_invites_error_failed
    }
)

/** How long a link has left, as in "expires in 7 days". */
@Composable
private fun remainingTimeText(time: InviteRemainingTime): String {
    val count = time.count.toInt()
    val id = when (time.unit) {
        InviteTimeUnit.Days -> R.plurals.lattice_invites_time_days
        InviteTimeUnit.Hours -> R.plurals.lattice_invites_time_hours
        InviteTimeUnit.Minutes -> R.plurals.lattice_invites_time_minutes
    }
    return pluralStringResource(id, count, count)
}

/** A choice of "Expire after": "7 days", or "Never". */
@Composable
internal fun expiryChoiceText(expiresInS: Long?): String {
    if (expiresInS == null) return stringResource(R.string.lattice_invites_never)
    val duration = durationOf(expiresInS)
    val count = duration.count.toInt()
    val id = when (duration.unit) {
        InviteTimeUnit.Days -> R.plurals.lattice_invites_duration_days
        InviteTimeUnit.Hours -> R.plurals.lattice_invites_duration_hours
        InviteTimeUnit.Minutes -> R.plurals.lattice_invites_duration_minutes
    }
    return pluralStringResource(id, count, count)
}

/** A choice of "Max number of uses": "10 uses", or "No limit". */
@Composable
internal fun maxUsesChoiceText(maxUses: Long?): String {
    if (maxUses == null) return stringResource(R.string.lattice_invites_no_limit)
    val count = maxUses.toInt()
    return pluralStringResource(R.plurals.lattice_invites_uses, count, count)
}

/** "Your invite link expires in 7 days or after 10 uses.", or "never expires". */
@Composable
internal fun lifetimeText(remainingTime: InviteRemainingTime?, maxUses: Long?): String {
    val uses = maxUses?.toInt()
    return when {
        remainingTime != null && uses != null -> pluralStringResource(
            R.plurals.lattice_invites_lifetime_time_uses,
            uses,
            remainingTimeText(remainingTime),
            uses,
        )
        remainingTime != null -> stringResource(R.string.lattice_invites_lifetime_time, remainingTimeText(remainingTime))
        uses != null -> pluralStringResource(R.plurals.lattice_invites_lifetime_uses, uses, uses)
        else -> stringResource(R.string.lattice_invites_lifetime_never)
    }
}
