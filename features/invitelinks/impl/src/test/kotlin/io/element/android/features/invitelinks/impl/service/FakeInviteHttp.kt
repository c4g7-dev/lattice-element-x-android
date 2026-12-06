/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

/**
 * Answers requests with [handler], and records them. The handler may throw an IOException, as when the service can't
 * be reached.
 */
class FakeInviteHttp(
    private val handler: (RecordedInviteRequest) -> InviteHttpAnswer = { error("No answer for ${it.method} ${it.url}") },
) : InviteHttp {
    val requests = mutableListOf<RecordedInviteRequest>()

    override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): InviteHttpAnswer {
        val request = RecordedInviteRequest(method, url, headers, body)
        requests += request
        return handler(request)
    }
}

data class RecordedInviteRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val body: String?,
) {
    /** The path under the service's base URL. */
    val path: String get() = url.substringAfter("/_lattice/invites")
}

/** Answers the requests in order, each with an answer, or by throwing an exception. */
fun fakeInviteHttpAnswering(vararg answers: Any): FakeInviteHttp {
    val queue = ArrayDeque(answers.toList())
    return FakeInviteHttp { request ->
        when (val answer = queue.removeFirstOrNull() ?: error("No answer left for ${request.method} ${request.url}")) {
            is InviteHttpAnswer -> answer
            is Throwable -> throw answer
            else -> error("Not an answer: $answer")
        }
    }
}

fun answer(code: Int, body: String) = InviteHttpAnswer(code = code, body = body)

const val A_BASE_URL = "https://matrix.example.org/_lattice/invites"
const val A_SPACE_ID = "!harbour:example.org"
const val A_CODE = "Ab3dE9xY"
const val A_HOMESERVER = "https://matrix.example.org"
val AN_OPENID_AUTH = OpenIdAuth(serviceBaseUrl = A_BASE_URL, token = "an_openid_token", matrixServerName = "example.org")
val AN_ACCESS_AUTH = AccessTokenAuth(serviceBaseUrl = A_BASE_URL, token = "an_access_token")

fun aLinkJson(
    code: String = A_CODE,
    createdBy: String = "@alice:example.org",
    createdAt: Long = 1_000_000L,
    expiresAt: String = "${1_000_000L + 604_800_000L}",
    maxUses: String = "null",
    uses: Long = 0,
) = """{"code": "$code", "url": "https://matrix.example.org/invite/$code", "space_id": "$A_SPACE_ID", "created_by": "$createdBy",
    |"created_at": $createdAt, "expires_at": $expiresAt, "max_uses": $maxUses, "uses": $uses}""".trimMargin()
