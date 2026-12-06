/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import java.net.URI
import java.net.URISyntaxException

/**
 * Lattice: the user's Matrix access token for the management calls (create, list, revoke) of the homeserver's own
 * invite service, which checks it with the homeserver. It is only given for a service on the homeserver's own origin.
 */
interface InviteAccessTokens {
    /**
     * The session's current access token, for [api].
     *
     * @param api the service, which must be on the homeserver's origin.
     * @param renew whether the service refused the last token: the SDK renews it first.
     * @throws IllegalStateException if [api] is not on the homeserver's origin.
     */
    suspend fun get(api: InvitesApi, renew: Boolean): AccessTokenAuth
}

@ContributesBinding(SessionScope::class)
class DefaultInviteAccessTokens(
    private val client: MatrixClient,
) : InviteAccessTokens {
    override suspend fun get(api: InvitesApi, renew: Boolean): AccessTokenAuth {
        check(isSameOrigin(api.baseUrl, client.homeserverUrl)) { "The invite service is not on the homeserver's origin" }
        val token = client.currentAccessToken(renew).getOrThrow()
        return AccessTokenAuth(serviceBaseUrl = api.baseUrl, token = token)
    }
}

/**
 * Calls the homeserver's own invite service [api] with the user's access token, and once more if the service refuses
 * it (401), after the SDK renewed it: it may have expired.
 */
suspend fun <T> InviteAccessTokens.withAccessToken(api: InvitesApi, call: suspend (AccessTokenAuth) -> T): T {
    return try {
        call(get(api, renew = false))
    } catch (e: InviteServiceException) {
        if (e.status != HTTP_UNAUTHORIZED) throw e
        call(get(api, renew = true))
    }
}

/** The origin of a URL, `scheme://host:port` with the default port written out, or null if it has no scheme or host. */
fun originOf(url: String): String? {
    val uri = try {
        URI(url.trim())
    } catch (e: URISyntaxException) {
        return null
    }
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val port = when {
        uri.port != -1 -> uri.port
        scheme == "https" -> HTTPS_PORT
        scheme == "http" -> HTTP_PORT
        else -> return null
    }
    return "$scheme://$host:$port"
}

/** Whether two URLs have the same origin: scheme, host and port. */
fun isSameOrigin(first: String, second: String): Boolean {
    val origin = originOf(first) ?: return false
    return origin == originOf(second)
}

private const val HTTPS_PORT = 443
private const val HTTP_PORT = 80
