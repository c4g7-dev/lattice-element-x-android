/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.IOException

class InvitesApiTest {
    @Test
    fun `info gives the helper account and where links point`() = runTest {
        val http = fakeInviteHttpAnswering(
            answer(200, """{"version": 1, "bot_user_id": "@lattice-invites:example.org", "link_base": "https://matrix.example.org/invite/"}""")
        )
        val info = InvitesApi(A_BASE_URL, http).info()
        assertThat(info).isEqualTo(InviteServiceInfo(botUserId = "@lattice-invites:example.org", linkBase = "https://matrix.example.org/invite/"))
        val request = http.requests.single()
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.url).isEqualTo("$A_BASE_URL/v1/info")
        assertThat(request.headers).containsExactly("Accept", "application/json")
        assertThat(request.body).isNull()
    }

    @Test
    fun `an info without the helper account is not a service`() = runTest {
        val error = serviceError { InvitesApi(A_BASE_URL, fakeInviteHttpAnswering(answer(200, """{"version": 1}"""))).info() }
        assertThat(error.status).isEqualTo(502)
        assertThat(error.errcode).isEqualTo(InviteServiceException.NOT_A_SERVICE)
        assertThat(inviteErrorKind(error, InviteAction.Create)).isEqualTo(InviteErrorKind.Unreachable)
    }

    @Test
    fun `creating a link sends the access token, the settings, and the space in the path`() = runTest {
        val http = fakeInviteHttpAnswering(answer(201, aLinkJson(maxUses = "10")))
        val link = InvitesApi(A_BASE_URL, http).createLink(A_SPACE_ID, AN_ACCESS_AUTH, expiresInS = 604_800L, maxUses = 10L)
        assertThat(link.code).isEqualTo(A_CODE)
        assertThat(link.maxUses).isEqualTo(10L)
        assertThat(link.expiresAt).isEqualTo(1_000_000L + 604_800_000L)
        val request = http.requests.single()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.url).isEqualTo("$A_BASE_URL/v1/spaces/%21harbour%3Aexample.org/links")
        assertThat(request.headers).isEqualTo(
            mapOf(
                "Accept" to "application/json",
                "Content-Type" to "application/json",
                "Authorization" to "Bearer an_access_token",
            )
        )
        assertThat(Json.parseToJsonElement(request.body!!)).isEqualTo(Json.parseToJsonElement("""{"expires_in_s": 604800, "max_uses": 10}"""))
    }

    @Test
    fun `never and no limit are sent as null`() = runTest {
        val http = fakeInviteHttpAnswering(answer(201, aLinkJson(expiresAt = "null")))
        val link = InvitesApi(A_BASE_URL, http).createLink(A_SPACE_ID, AN_ACCESS_AUTH, expiresInS = null, maxUses = null)
        assertThat(link.expiresAt).isNull()
        assertThat(Json.parseToJsonElement(http.requests.single().body!!)).isEqualTo(Json.parseToJsonElement("""{"expires_in_s": null, "max_uses": null}"""))
    }

    @Test
    fun `a created link that isn't a link object is not the service's`() = runTest {
        val error = serviceError {
            InvitesApi(A_BASE_URL, fakeInviteHttpAnswering(answer(201, """{"code": "Ab3dE9xY"}"""))).createLink(A_SPACE_ID, AN_ACCESS_AUTH, null, null)
        }
        assertThat(error.errcode).isEqualTo(InviteServiceException.NOT_A_SERVICE)
    }

    @Test
    fun `the list keeps the link objects only`() = runTest {
        val http = fakeInviteHttpAnswering(
            answer(200, """{"links": [${aLinkJson(code = "Bc4eF5gH")}, {"code": 3}, ${aLinkJson(maxUses = "\"ten\"")}, ${aLinkJson(code = "Cd5fG6hJ")}]}""")
        )
        val links = InvitesApi(A_BASE_URL, http).listLinks(A_SPACE_ID, AN_ACCESS_AUTH)
        assertThat(links.map { it.code }).containsExactly("Bc4eF5gH", "Cd5fG6hJ").inOrder()
        assertThat(http.requests.single().method).isEqualTo("GET")
        assertThat(http.requests.single().headers).doesNotContainKey("Content-Type")
    }

    @Test
    fun `revoking an unknown code is 404, revoking twice is fine`() = runTest {
        val http = fakeInviteHttpAnswering(
            answer(200, "{}"),
            answer(200, "{}"),
            answer(404, """{"errcode": "M_NOT_FOUND", "error": "No such link"}"""),
        )
        val api = InvitesApi(A_BASE_URL, http)
        api.revokeLink(A_CODE, AN_ACCESS_AUTH)
        api.revokeLink(A_CODE, AN_ACCESS_AUTH)
        val error = serviceError { api.revokeLink("Zz9yX8wV", AN_ACCESS_AUTH) }
        assertThat(error.status).isEqualTo(404)
        assertThat(error.errcode).isEqualTo("M_NOT_FOUND")
        assertThat(http.requests.map { it.method }.toSet()).containsExactly("DELETE")
        assertThat(http.requests.last().path).isEqualTo("/v1/links/Zz9yX8wV")
        assertThat(inviteErrorKind(error, InviteAction.Revoke)).isEqualTo(InviteErrorKind.Failed)
    }

    @Test
    fun `the preview has no count when the service couldn't count, and the address as the name of a space without one`() = runTest {
        val http = fakeInviteHttpAnswering(
            answer(
                code = 200,
                body = """{"code": "Ab3dE9xY", "space_id": "!harbour:example.org", "name": "#harbour:example.org", "topic": "",
                    |"member_count": null, "expires_at": null}""".trimMargin(),
            )
        )
        val preview = InvitesApi(A_BASE_URL, http).preview(A_CODE)
        assertThat(preview).isEqualTo(
            InvitePreview(code = A_CODE, spaceId = A_SPACE_ID, name = "#harbour:example.org", topic = null, memberCount = null, expiresAt = null)
        )
        assertThat(http.requests.single().headers).doesNotContainKey("Authorization")
    }

    @Test
    fun `the preview takes the asked code when the answer has none`() = runTest {
        val http = fakeInviteHttpAnswering(
            answer(200, """{"space_id": "!harbour:example.org", "name": "Harbour Club", "topic": "Boats", "member_count": 42, "expires_at": 1700000000000}""")
        )
        val preview = InvitesApi(A_BASE_URL, http).preview(A_CODE)
        assertThat(preview.code).isEqualTo(A_CODE)
        assertThat(preview.memberCount).isEqualTo(42L)
        assertThat(preview.expiresAt).isEqualTo(1_700_000_000_000L)
    }

    @Test
    fun `an unknown code is invalid, for the preview and the redeem`() = runTest {
        val gone = """{"errcode": "LATTICE_INVITE_INVALID", "reason": "unknown", "error": "This invite is invalid"}"""
        val http = fakeInviteHttpAnswering(answer(410, gone), answer(410, gone))
        val api = InvitesApi(A_BASE_URL, http)
        val previewError = serviceError { api.preview(A_CODE) }
        assertThat(previewError.status).isEqualTo(410)
        assertThat(previewError.reason).isEqualTo("unknown")
        assertThat(inviteErrorKind(previewError, InviteAction.Preview)).isEqualTo(InviteErrorKind.Invalid)
        val redeemError = serviceError { api.redeem(A_CODE, AN_OPENID_AUTH) }
        assertThat(inviteErrorKind(redeemError, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Invalid)
    }

    @Test
    fun `redeeming gives the space and the servers to join through, also for a member already`() = runTest {
        val http = fakeInviteHttpAnswering(answer(200, """{"space_id": "!harbour:example.org", "via": ["example.org", 3, null]}"""))
        val redeemed = InvitesApi(A_BASE_URL, http).redeem(A_CODE, AN_OPENID_AUTH)
        assertThat(redeemed).isEqualTo(InviteRedeemed(spaceId = A_SPACE_ID, via = listOf("example.org")))
        val request = http.requests.single()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.path).isEqualTo("/v1/links/Ab3dE9xY/redeem")
        assertThat(request.body).isEqualTo("{}")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer an_openid_token")
        assertThat(request.headers["X-Matrix-Server-Name"]).isEqualTo("example.org")
    }

    @Test
    fun `a token is sent to its own service only`() = runTest {
        val http = FakeInviteHttp()
        val elsewhere = InvitesApi("https://invites.elsewhere.net/_lattice/invites", http)
        assertThat(failureOf { elsewhere.redeem(A_CODE, AN_OPENID_AUTH) }).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(failureOf { elsewhere.listLinks(A_SPACE_ID, AN_ACCESS_AUTH) }).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(failureOf { elsewhere.createLink(A_SPACE_ID, AN_ACCESS_AUTH, null, null) }).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(failureOf { elsewhere.revokeLink(A_CODE, AN_ACCESS_AUTH) }).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(http.requests).isEmpty()
        assertThat(AN_ACCESS_AUTH.toString()).doesNotContain(AN_ACCESS_AUTH.token)
        assertThat(AN_OPENID_AUTH.toString()).doesNotContain(AN_OPENID_AUTH.token)
    }

    @Test
    fun `a service that can't be reached has status 0`() = runTest {
        val error = serviceError { InvitesApi(A_BASE_URL, fakeInviteHttpAnswering(IOException("timeout"))).preview(A_CODE) }
        assertThat(error.status).isEqualTo(0)
        assertThat(error.errcode).isNull()
        assertThat(inviteErrorKind(error, InviteAction.Preview)).isEqualTo(InviteErrorKind.Unreachable)
    }

    @Test
    fun `a homeserver that can't be reached by the service is a 502`() = runTest {
        val unknown = """{"errcode": "M_UNKNOWN", "error": "The homeserver can't be reached"}"""
        val http = fakeInviteHttpAnswering(answer(502, unknown), answer(502, unknown), answer(502, unknown))
        val api = InvitesApi(A_BASE_URL, http)
        val createError = serviceError { api.createLink(A_SPACE_ID, AN_ACCESS_AUTH, null, null) }
        assertThat(createError.errcode).isEqualTo("M_UNKNOWN")
        assertThat(inviteErrorKind(createError, InviteAction.Create)).isEqualTo(InviteErrorKind.Unreachable)
        assertThat(inviteErrorKind(serviceError { api.listLinks(A_SPACE_ID, AN_ACCESS_AUTH) }, InviteAction.List)).isEqualTo(InviteErrorKind.Unreachable)
        assertThat(inviteErrorKind(serviceError { api.redeem(A_CODE, AN_OPENID_AUTH) }, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Unreachable)
    }

    @Test
    fun `a page that isn't the service's is not a service`() = runTest {
        val http = fakeInviteHttpAnswering(answer(404, "<html>Not found</html>"), answer(200, "<html>Hello</html>"), answer(200, "[1, 2]"))
        val api = InvitesApi(A_BASE_URL, http)
        val notFound = serviceError { api.preview(A_CODE) }
        assertThat(notFound.status).isEqualTo(404)
        assertThat(notFound.errcode).isEqualTo(InviteServiceException.NOT_A_SERVICE)
        assertThat(inviteErrorKind(notFound, InviteAction.Preview)).isEqualTo(InviteErrorKind.Unreachable)
        val html = serviceError { api.preview(A_CODE) }
        assertThat(html.status).isEqualTo(502)
        assertThat(html.errcode).isEqualTo(InviteServiceException.NOT_A_SERVICE)
        assertThat(serviceError { api.preview(A_CODE) }.errcode).isEqualTo(InviteServiceException.NOT_A_SERVICE)
    }

    @Test
    fun `too many tries carry when to try again`() = runTest {
        val http = fakeInviteHttpAnswering(answer(429, """{"errcode": "M_LIMIT_EXCEEDED", "error": "Too many", "retry_after_ms": 5000}"""))
        val error = serviceError { InvitesApi(A_BASE_URL, http).redeem(A_CODE, AN_OPENID_AUTH) }
        assertThat(error.retryAfterMs).isEqualTo(5000L)
        assertThat(inviteErrorKind(error, InviteAction.Redeem)).isEqualTo(InviteErrorKind.RateLimited)
    }

    @Test
    fun `a forbidden redeem is a ban, or the service's own users only, and a forbidden create is a missing right`() = runTest {
        val ownUsers = """{"errcode": "M_FORBIDDEN", "error": "This server's invite links are for its own users only"}"""
        val banned = """{"errcode": "M_FORBIDDEN", "error": "You are banned from this room"}"""
        val http = fakeInviteHttpAnswering(answer(403, ownUsers), answer(403, banned), answer(403, banned), answer(403, ownUsers))
        val api = InvitesApi(A_BASE_URL, http)
        assertThat(inviteErrorKind(serviceError { api.redeem(A_CODE, AN_OPENID_AUTH) }, InviteAction.Redeem)).isEqualTo(InviteErrorKind.OwnServerOnly)
        assertThat(inviteErrorKind(serviceError { api.redeem(A_CODE, AN_OPENID_AUTH) }, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Banned)
        val createError = serviceError { api.createLink(A_SPACE_ID, AN_ACCESS_AUTH, null, null) }
        assertThat(inviteErrorKind(createError, InviteAction.Create)).isEqualTo(InviteErrorKind.Forbidden)
        // Known to be banned, the user is told so, whatever the service says.
        assertThat(inviteErrorKind(serviceError { api.redeem(A_CODE, AN_OPENID_AUTH) }, InviteAction.Redeem) { true }).isEqualTo(InviteErrorKind.Banned)
    }

    @Test
    fun `the helper account missing from the space stops making links, and makes a redeemed link invalid`() = runTest {
        val notInSpace = """{"errcode": "LATTICE_BOT_NOT_IN_SPACE", "error": "The helper account is not in the space"}"""
        val http = fakeInviteHttpAnswering(answer(409, notInSpace), answer(409, notInSpace))
        val api = InvitesApi(A_BASE_URL, http)
        val createError = serviceError { api.createLink(A_SPACE_ID, AN_ACCESS_AUTH, null, null) }
        assertThat(createError.isHelperNotInSpace()).isTrue()
        assertThat(inviteErrorKind(createError, InviteAction.Create)).isEqualTo(InviteErrorKind.Failed)
        assertThat(inviteErrorKind(serviceError { api.redeem(A_CODE, AN_OPENID_AUTH) }, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Invalid)
    }

    @Test
    fun `a refused token is unreachable, after the retry`() = runTest {
        val http = fakeInviteHttpAnswering(answer(401, """{"errcode": "M_UNAUTHORIZED", "error": "Bad token"}"""))
        val error = serviceError { InvitesApi(A_BASE_URL, http).redeem(A_CODE, AN_OPENID_AUTH) }
        assertThat(error.status).isEqualTo(401)
        assertThat(inviteErrorKind(error, InviteAction.Redeem)).isEqualTo(InviteErrorKind.Unreachable)
    }

    private suspend fun serviceError(block: suspend () -> Unit): InviteServiceException = failureOf(block) as InviteServiceException
}
