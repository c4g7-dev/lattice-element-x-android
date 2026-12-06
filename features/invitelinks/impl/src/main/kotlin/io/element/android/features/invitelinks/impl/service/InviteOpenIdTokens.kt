/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Lattice: the OpenID tokens that prove the user to an invite service when redeeming a link, as the desktop's
 * `OpenIdTokenCache`. An OpenID token has no audience, so a service could replay one to another: each token is kept for
 * the one service it was handed to, and never given to another.
 */
interface InviteOpenIdTokens {
    /**
     * A token for the service [serviceBaseUrl] only: its last one while it has more than a minute left, else a new one
     * from the homeserver.
     */
    suspend fun get(serviceBaseUrl: String): OpenIdAuth

    /** Forgets the last token of the service [serviceBaseUrl], which refused it. */
    fun clear(serviceBaseUrl: String)
}

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultInviteOpenIdTokens(
    private val client: MatrixClient,
    private val clock: SystemClock,
) : InviteOpenIdTokens {
    private val lock = Mutex()

    /** The last token of each service, by its base URL. */
    private val cached = ConcurrentHashMap<String, CachedToken>()

    override suspend fun get(serviceBaseUrl: String): OpenIdAuth = lock.withLock {
        val now = clock.epochMillis()
        cached.values.removeIf { now >= it.useUntil }
        cached[serviceBaseUrl]?.let { return@withLock it.auth }
        val token = client.requestOpenIdToken().getOrThrow()
        val auth = OpenIdAuth(serviceBaseUrl = serviceBaseUrl, token = token.accessToken, matrixServerName = token.matrixServerName)
        cached[serviceBaseUrl] = CachedToken(auth = auth, useUntil = now + token.expiresInSeconds * MILLIS_PER_SECOND - MARGIN_MS)
        auth
    }

    override fun clear(serviceBaseUrl: String) {
        cached.remove(serviceBaseUrl)
    }

    private class CachedToken(val auth: OpenIdAuth, val useUntil: Long)

    private companion object {
        const val MILLIS_PER_SECOND = 1000L
        const val MARGIN_MS = 60_000L
    }
}

/**
 * Calls the invite service [api] with an OpenID token of its own, and once more with a new one if the service refuses
 * it (401): the homeserver may have forgotten the token before its time.
 */
suspend fun <T> InviteOpenIdTokens.withOpenId(api: InvitesApi, call: suspend (OpenIdAuth) -> T): T {
    return try {
        call(get(api.baseUrl))
    } catch (e: InviteServiceException) {
        if (e.status != HTTP_UNAUTHORIZED) throw e
        clear(api.baseUrl)
        call(get(api.baseUrl))
    }
}

internal const val HTTP_UNAUTHORIZED = 401
