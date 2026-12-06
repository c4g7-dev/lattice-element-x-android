/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.openid

/**
 * Lattice: an OpenID token from the homeserver, which another service checks with the homeserver to learn who the user is.
 *
 * @property accessToken the token, a secret: [toString] leaves it out.
 * @property tokenType the token's type, `Bearer`.
 * @property matrixServerName the server the service asks about the token.
 * @property expiresInSeconds how long the token is valid, from when it was requested.
 */
data class OpenIdToken(
    val accessToken: String,
    val tokenType: String,
    val matrixServerName: String,
    val expiresInSeconds: Long,
) {
    override fun toString(): String = "OpenIdToken(matrixServerName=$matrixServerName, expiresInSeconds=$expiresInSeconds)"
}
