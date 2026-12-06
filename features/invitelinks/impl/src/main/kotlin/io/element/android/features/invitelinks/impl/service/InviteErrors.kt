/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import io.element.android.features.invitelinks.impl.helper.HelperTimeoutException
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.exception.ErrorKind
import io.element.android.libraries.matrix.api.room.join.JoinRoom

/** Lattice: what went wrong with an invite link, for the one-liner the user sees. */
enum class InviteErrorKind {
    /** This invite is invalid or has expired. */
    Invalid,

    /** You were banned from this space. */
    Banned,

    /** Too many tries, wait a minute. */
    RateLimited,

    /** Can't reach the server of this invite. */
    Unreachable,

    /** This invite only works for accounts on its own server. */
    OwnServerOnly,

    /** You may not do that in this space. */
    Forbidden,

    /** Lattice Server's helper account didn't join. */
    HelperTimeout,

    /** That address is taken. */
    AddressTaken,

    /** Something went wrong. */
    Failed,
}

/** What the user was doing, which tells some errors apart: a 403 on redeem is a ban, on create it is a missing right. */
enum class InviteAction {
    Preview,
    Redeem,
    Create,
    List,
    Revoke,
}

private const val ERRCODE_INVITE_INVALID = "LATTICE_INVITE_INVALID"
private const val ERRCODE_BOT_NOT_IN_SPACE = "LATTICE_BOT_NOT_IN_SPACE"
private const val ERRCODE_LIMIT_EXCEEDED = "M_LIMIT_EXCEEDED"
private const val ERRCODE_FORBIDDEN = "M_FORBIDDEN"
private const val ERRCODE_NOT_FOUND = "M_NOT_FOUND"
private val OWN_USERS_REGEX = Regex("own users", RegexOption.IGNORE_CASE)

/** The actions on a link someone was given, where a link the service no longer knows is just invalid. */
private val LINK_ACTIONS = setOf(InviteAction.Redeem, InviteAction.Preview)
private val GONE_ERRCODES = setOf(ERRCODE_BOT_NOT_IN_SPACE, ERRCODE_NOT_FOUND)

/**
 * Lattice: the kind of an error of the invite service, or of the homeserver while joining, as the desktop's
 * `inviteErrorKind`.
 *
 * @param error what went wrong.
 * @param action what the user was doing.
 * @param isBanned whether the user is banned from the space, as the client knows it: a 403 on redeem is then a ban,
 * whatever the service says.
 */
fun inviteErrorKind(error: Throwable, action: InviteAction, isBanned: () -> Boolean = { false }): InviteErrorKind {
    return when (error) {
        is HelperTimeoutException -> InviteErrorKind.HelperTimeout
        is InviteServiceException -> serviceErrorKind(error, action, isBanned)
        is JoinRoom.Failures.UnauthorizedJoin -> if (action == InviteAction.Redeem) InviteErrorKind.Banned else InviteErrorKind.Forbidden
        is ClientException.MatrixApi -> homeserverErrorKind(error.kind, action)
        else -> InviteErrorKind.Failed
    }
}

private fun homeserverErrorKind(kind: ErrorKind, action: InviteAction): InviteErrorKind {
    return if (kind is ErrorKind.LimitExceeded) {
        InviteErrorKind.RateLimited
    } else if (kind == ErrorKind.Forbidden) {
        if (action == InviteAction.Redeem) InviteErrorKind.Banned else InviteErrorKind.Forbidden
    } else {
        InviteErrorKind.Failed
    }
}

private fun serviceErrorKind(error: InviteServiceException, action: InviteAction, isBanned: () -> Boolean): InviteErrorKind {
    val status = error.status
    val errcode = error.errcode
    return when {
        errcode == ERRCODE_INVITE_INVALID || status == 410 -> InviteErrorKind.Invalid
        errcode == ERRCODE_LIMIT_EXCEEDED || status == 429 -> InviteErrorKind.RateLimited
        error.isUnreachable() -> InviteErrorKind.Unreachable
        errcode == ERRCODE_FORBIDDEN || status == 403 -> when {
            action != InviteAction.Redeem -> InviteErrorKind.Forbidden
            isBanned() -> InviteErrorKind.Banned
            error.message?.let { OWN_USERS_REGEX.containsMatchIn(it) } == true -> InviteErrorKind.OwnServerOnly
            else -> InviteErrorKind.Banned
        }
        action in LINK_ACTIONS && errcode in GONE_ERRCODES -> InviteErrorKind.Invalid
        else -> InviteErrorKind.Failed
    }
}

private fun InviteServiceException.isUnreachable(): Boolean {
    if (status == 0 || status >= 500) return true
    return status == 401 || errcode == InviteServiceException.NOT_A_SERVICE
}

/** Whether the service says its helper account isn't in the space, or may not invite. */
fun Throwable.isHelperNotInSpace(): Boolean = this is InviteServiceException && errcode == ERRCODE_BOT_NOT_IN_SPACE
