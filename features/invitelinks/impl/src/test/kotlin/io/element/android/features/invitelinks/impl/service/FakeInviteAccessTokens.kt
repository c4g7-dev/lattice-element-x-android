/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

/** Gives the access token `an_access_token` for any service, and records which services asked, and whether renewed. */
class FakeInviteAccessTokens : InviteAccessTokens {
    val requests = mutableListOf<Pair<String, Boolean>>()

    override suspend fun get(api: InvitesApi, renew: Boolean): AccessTokenAuth {
        requests += api.baseUrl to renew
        return AccessTokenAuth(serviceBaseUrl = api.baseUrl, token = AN_ACCESS_AUTH.token)
    }
}
