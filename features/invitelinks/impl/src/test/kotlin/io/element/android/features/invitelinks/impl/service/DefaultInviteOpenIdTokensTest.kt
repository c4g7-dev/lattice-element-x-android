/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.openid.OpenIdToken
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultInviteOpenIdTokensTest {
    @Test
    fun `a token is used until a minute before it expires`() = runTest {
        val clock = FakeSystemClock(epochMillisResult = 0L)
        val client = FakeMatrixClient()
        var requests = 0
        client.requestOpenIdTokenLambda = {
            requests++
            Result.success(OpenIdToken(accessToken = "token_$requests", tokenType = "Bearer", matrixServerName = "example.org", expiresInSeconds = 3600))
        }
        val tokens = DefaultInviteOpenIdTokens(client, clock)
        assertThat(tokens.get(A_BASE_URL)).isEqualTo(OpenIdAuth(A_BASE_URL, "token_1", "example.org"))
        clock.epochMillisResult = 3_540_000L - 1
        assertThat(tokens.get(A_BASE_URL).token).isEqualTo("token_1")
        clock.epochMillisResult = 3_540_000L
        assertThat(tokens.get(A_BASE_URL).token).isEqualTo("token_2")
        assertThat(requests).isEqualTo(2)
    }

    @Test
    fun `each service gets a token of its own, never one handed to another`() = runTest {
        val client = FakeMatrixClient()
        var requests = 0
        client.requestOpenIdTokenLambda = {
            requests++
            Result.success(OpenIdToken("token_$requests", "Bearer", "example.org", 3600))
        }
        val tokens = DefaultInviteOpenIdTokens(client, FakeSystemClock(0L))
        val elsewhere = "https://invites.elsewhere.net/_lattice/invites"
        val own = tokens.get(A_BASE_URL)
        val foreign = tokens.get(elsewhere)
        assertThat(own).isEqualTo(OpenIdAuth(A_BASE_URL, "token_1", "example.org"))
        assertThat(foreign).isEqualTo(OpenIdAuth(elsewhere, "token_2", "example.org"))
        assertThat(tokens.get(A_BASE_URL)).isEqualTo(own)
        assertThat(tokens.get(elsewhere)).isEqualTo(foreign)
        tokens.clear(elsewhere)
        assertThat(tokens.get(elsewhere).token).isEqualTo("token_3")
        assertThat(tokens.get(A_BASE_URL).token).isEqualTo("token_1")
        // Whichever service is asked first, the other never gets its token.
        val http = FakeInviteHttp { answer(200, """{"space_id": "!harbour:example.org", "via": ["example.org"]}""") }
        InvitesApi(elsewhere, http).let { api -> tokens.withOpenId(api) { auth -> api.redeem(A_CODE, auth) } }
        InvitesApi(A_BASE_URL, http).let { api -> tokens.withOpenId(api) { auth -> api.redeem(A_CODE, auth) } }
        assertThat(http.requests.map { it.url.substringBefore("/_lattice") to it.headers["Authorization"] }).containsExactly(
            "https://invites.elsewhere.net" to "Bearer token_3",
            "https://matrix.example.org" to "Bearer token_1",
        ).inOrder()
    }

    @Test
    fun `a cleared token is requested again, and a failure is passed on`() = runTest {
        val client = FakeMatrixClient()
        var requests = 0
        client.requestOpenIdTokenLambda = {
            requests++
            if (requests == 3) {
                Result.failure(IllegalStateException("No token"))
            } else {
                Result.success(OpenIdToken("token_$requests", "Bearer", "example.org", 3600))
            }
        }
        val tokens = DefaultInviteOpenIdTokens(client, FakeSystemClock(0L))
        assertThat(tokens.get(A_BASE_URL).token).isEqualTo("token_1")
        tokens.clear(A_BASE_URL)
        assertThat(tokens.get(A_BASE_URL).token).isEqualTo("token_2")
        tokens.clear(A_BASE_URL)
        assertThat(failureOf { tokens.get(A_BASE_URL) }).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `a refused token is retried once with a new one`() = runTest {
        val client = FakeMatrixClient()
        var requests = 0
        client.requestOpenIdTokenLambda = {
            requests++
            Result.success(OpenIdToken("token_$requests", "Bearer", "example.org", 3600))
        }
        val tokens = DefaultInviteOpenIdTokens(client, FakeSystemClock(0L))
        val unauthorized = """{"errcode": "M_UNAUTHORIZED", "error": "Unknown token"}"""
        val http = fakeInviteHttpAnswering(answer(401, unauthorized), answer(200, """{"space_id": "!harbour:example.org", "via": ["example.org"]}"""))
        val api = InvitesApi(A_BASE_URL, http)
        val redeemed = tokens.withOpenId(api) { auth -> api.redeem(A_CODE, auth) }
        assertThat(redeemed.spaceId).isEqualTo(A_SPACE_ID)
        assertThat(http.requests.map { it.headers["Authorization"] }).containsExactly("Bearer token_1", "Bearer token_2").inOrder()
    }

    @Test
    fun `a token refused twice gives up, and other errors are not retried`() = runTest {
        val client = FakeMatrixClient()
        client.requestOpenIdTokenLambda = { Result.success(OpenIdToken("token", "Bearer", "example.org", 3600)) }
        val tokens = DefaultInviteOpenIdTokens(client, FakeSystemClock(0L))
        val unauthorized = answer(401, """{"errcode": "M_UNAUTHORIZED", "error": "Unknown token"}""")
        val http = fakeInviteHttpAnswering(unauthorized, unauthorized, answer(403, """{"errcode": "M_FORBIDDEN", "error": "No"}"""))
        val api = InvitesApi(A_BASE_URL, http)
        val first = failureOf { tokens.withOpenId(api) { auth -> api.redeem(A_CODE, auth) } } as InviteServiceException
        assertThat(first.status).isEqualTo(401)
        assertThat(http.requests).hasSize(2)
        val second = failureOf { tokens.withOpenId(api) { auth -> api.redeem(A_CODE, auth) } } as InviteServiceException
        assertThat(second.status).isEqualTo(403)
        assertThat(http.requests).hasSize(3)
    }
}
