/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.FakeMatrixClient
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultInviteAccessTokensTest {
    @Test
    fun `the access token is given for a service on the homeserver's origin only`() = runTest {
        val asked = mutableListOf<Boolean>()
        val client = FakeMatrixClient(homeserverUrl = "https://Matrix.example.org/").apply {
            currentAccessTokenLambda = { renew ->
                asked += renew
                Result.success("an_access_token")
            }
        }
        val http = FakeInviteHttp { answer(200, """{"links": []}""") }
        val tokens = DefaultInviteAccessTokens(client)
        val own = InvitesApi("https://matrix.example.org:443/_lattice/invites", http)
        assertThat(tokens.get(own, renew = false)).isEqualTo(AccessTokenAuth(own.baseUrl, "an_access_token"))
        val elsewhere = listOf(
            "https://invites.elsewhere.net/_lattice/invites",
            "https://example.org/_lattice/invites",
            "https://matrix.example.org:8448/_lattice/invites",
            "http://matrix.example.org/_lattice/invites",
            "https://matrix.example.org.elsewhere.net/_lattice/invites",
        )
        elsewhere.forEach { baseUrl ->
            val api = InvitesApi(baseUrl, http)
            assertThat(failureOf { tokens.get(api, renew = false) }).isInstanceOf(IllegalStateException::class.java)
            assertThat(failureOf { tokens.withAccessToken(api) { auth -> api.listLinks(A_SPACE_ID, auth) } })
                .isInstanceOf(IllegalStateException::class.java)
        }
        assertThat(asked).containsExactly(false)
        assertThat(http.requests).isEmpty()
    }

    @Test
    fun `a refused access token is renewed once, and one refused twice gives up`() = runTest {
        var renewals = 0
        val client = FakeMatrixClient(homeserverUrl = A_HOMESERVER).apply {
            currentAccessTokenLambda = { renew ->
                if (renew) renewals++
                Result.success("access_$renewals")
            }
        }
        val tokens = DefaultInviteAccessTokens(client)
        val unauthorized = answer(401, """{"errcode": "M_UNKNOWN_TOKEN", "error": "Unknown token"}""")
        val http = fakeInviteHttpAnswering(unauthorized, answer(200, """{"links": []}"""), unauthorized, unauthorized)
        val api = InvitesApi(A_BASE_URL, http)
        assertThat(tokens.withAccessToken(api) { auth -> api.listLinks(A_SPACE_ID, auth) }).isEmpty()
        val refused = failureOf { tokens.withAccessToken(api) { auth -> api.listLinks(A_SPACE_ID, auth) } } as InviteServiceException
        assertThat(refused.status).isEqualTo(401)
        assertThat(renewals).isEqualTo(2)
        assertThat(http.requests.map { it.headers["Authorization"] })
            .containsExactly("Bearer access_0", "Bearer access_1", "Bearer access_1", "Bearer access_2")
            .inOrder()
        assertThat(http.requests.none { it.headers.containsKey("X-Matrix-Server-Name") }).isTrue()
    }

    @Test
    fun `origins are scheme, host and port`() {
        assertThat(originOf("https://Matrix.Example.org/_lattice/invites")).isEqualTo("https://matrix.example.org:443")
        assertThat(originOf("http://localhost:8080/x")).isEqualTo("http://localhost:8080")
        assertThat(originOf("matrix.example.org")).isNull()
        assertThat(originOf("not a url")).isNull()
        assertThat(isSameOrigin("https://matrix.example.org", "https://matrix.example.org:443/_lattice/invites")).isTrue()
        assertThat(isSameOrigin("matrix.example.org", "matrix.example.org")).isFalse()
    }
}
