/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

class FakeInviteOpenIdTokens(
    private val auth: OpenIdAuth = AN_AUTH,
) : InviteOpenIdTokens {
    var clears = 0
        private set

    override suspend fun get(): OpenIdAuth = auth

    override fun clear() {
        clears++
    }
}
