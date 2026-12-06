/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

/** Gives each service a token of its own, `an_openid_token` at [A_BASE_URL], and records which services asked. */
class FakeInviteOpenIdTokens : InviteOpenIdTokens {
    val requestedFor = mutableListOf<String>()
    val clearedFor = mutableListOf<String>()

    override suspend fun get(serviceBaseUrl: String): OpenIdAuth {
        requestedFor += serviceBaseUrl
        val token = if (serviceBaseUrl == A_BASE_URL) AN_OPENID_AUTH.token else "an_openid_token_for_$serviceBaseUrl"
        return OpenIdAuth(serviceBaseUrl = serviceBaseUrl, token = token, matrixServerName = AN_OPENID_AUTH.matrixServerName)
    }

    override fun clear(serviceBaseUrl: String) {
        clearedFor += serviceBaseUrl
    }
}
