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

/**
 * Lattice: the OpenID tokens that prove the user to invite services, as the desktop's `OpenIdTokenCache`.
 */
interface InviteOpenIdTokens {
    /** A token, the last one while it has more than a minute left, else a new one from the homeserver. */
    suspend fun get(): OpenIdAuth

    /** Forgets the last token, which a service refused. */
    fun clear()
}

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultInviteOpenIdTokens(
    private val client: MatrixClient,
    private val clock: SystemClock,
) : InviteOpenIdTokens {
    private val lock = Mutex()

    @Volatile
    private var cached: CachedToken? = null

    override suspend fun get(): OpenIdAuth = lock.withLock {
        val current = cached
        if (current != null && clock.epochMillis() < current.useUntil) return@withLock current.auth
        val requestedAt = clock.epochMillis()
        val token = client.requestOpenIdToken().getOrThrow()
        val auth = OpenIdAuth(accessToken = token.accessToken, matrixServerName = token.matrixServerName)
        cached = CachedToken(auth = auth, useUntil = requestedAt + token.expiresInSeconds * MILLIS_PER_SECOND - MARGIN_MS)
        auth
    }

    override fun clear() {
        cached = null
    }

    private class CachedToken(val auth: OpenIdAuth, val useUntil: Long)

    private companion object {
        const val MILLIS_PER_SECOND = 1000L
        const val MARGIN_MS = 60_000L
    }
}

/**
 * Calls an invite service with a token, and once more with a new one if the service refuses it (401): the
 * homeserver may have forgotten the token before its time.
 */
suspend fun <T> InviteOpenIdTokens.withOpenId(call: suspend (OpenIdAuth) -> T): T {
    return try {
        call(get())
    } catch (e: InviteServiceException) {
        if (e.status != HTTP_UNAUTHORIZED) throw e
        clear()
        call(get())
    }
}

private const val HTTP_UNAUTHORIZED = 401
