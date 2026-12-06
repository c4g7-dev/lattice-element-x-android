/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import com.google.common.truth.Truth.assertThat
import io.element.android.features.invitelinks.impl.helper.HelperTimeoutException
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.exception.ErrorKind
import io.element.android.libraries.matrix.api.room.join.JoinRoom
import org.junit.Test

class InviteErrorsTest {
    @Test
    fun `the homeserver's errors while joining`() {
        val forbidden = ClientException.MatrixApi(ErrorKind.Forbidden, "M_FORBIDDEN", "Forbidden", null)
        val limited = ClientException.MatrixApi(ErrorKind.LimitExceeded(retryAfterMs = 1000), "M_LIMIT_EXCEEDED", "Slow down", null)
        val unknown = ClientException.MatrixApi(ErrorKind.Unknown, "M_UNKNOWN", "Oops", null)
        assertThat(inviteErrorKind(JoinRoom.Failures.UnauthorizedJoin, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Banned)
        assertThat(inviteErrorKind(forbidden, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Banned)
        assertThat(inviteErrorKind(forbidden, InviteAction.Create)).isEqualTo(InviteErrorKind.Forbidden)
        assertThat(inviteErrorKind(limited, InviteAction.Redeem)).isEqualTo(InviteErrorKind.RateLimited)
        assertThat(inviteErrorKind(unknown, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Failed)
    }

    @Test
    fun `the helper account that doesn't join, and anything else`() {
        assertThat(inviteErrorKind(HelperTimeoutException(), InviteAction.Create)).isEqualTo(InviteErrorKind.HelperTimeout)
        assertThat(inviteErrorKind(IllegalStateException("Oops"), InviteAction.Create)).isEqualTo(InviteErrorKind.Failed)
    }

    @Test
    fun `a 410 is invalid whatever its errcode, and a bad request is a failure`() {
        assertThat(inviteErrorKind(InviteServiceException(410, null), InviteAction.Redeem)).isEqualTo(InviteErrorKind.Invalid)
        assertThat(inviteErrorKind(InviteServiceException(400, "M_BAD_JSON"), InviteAction.Create)).isEqualTo(InviteErrorKind.Failed)
        assertThat(inviteErrorKind(InviteServiceException(404, "M_NOT_FOUND"), InviteAction.Preview)).isEqualTo(InviteErrorKind.Invalid)
        assertThat(inviteErrorKind(InviteServiceException(503, "M_UNKNOWN"), InviteAction.Preview)).isEqualTo(InviteErrorKind.Unreachable)
    }
}
