/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import java.util.concurrent.TimeoutException
import kotlin.time.Duration.Companion.seconds

/**
 * Lattice: finds the ntfy server the session's homeserver offers for the built-in push connection. Lattice Server advertises
 * its ntfy in its `.well-known/matrix/client`, as `"io.lattice.push": {"ntfy_url": "https://ntfy.example.org"}`.
 */
interface PushServerDiscovery {
    /**
     * Reads the homeserver's client well-known.
     *
     * @return the address of the ntfy server it advertises, as [NtfyTopics.normalizeServerUrl] stores it, or null if it
     * advertises none or something which is not one; a failure if the well-known could not be read.
     */
    suspend fun findAdvertisedServer(matrixClient: MatrixClient): Result<String?>
}

/**
 * The Rust SDK keeps no part of the client well-known it does not know, so it is fetched here, as the call budget and the
 * invite links do: with the session's own HTTP client, from the server name of the user's id, as the spec's discovery does.
 */
@ContributesBinding(AppScope::class)
class DefaultPushServerDiscovery : PushServerDiscovery {
    override suspend fun findAdvertisedServer(matrixClient: MatrixClient): Result<String?> {
        val url = clientWellKnownUrl(matrixClient.userIdServerName())
        val wellKnown = withTimeoutOrNull(WELL_KNOWN_TIMEOUT) { matrixClient.getUrl(url) }
            ?: return Result.failure(TimeoutException("The well-known did not arrive in time"))
        return wellKnown.map { parseNtfyServerUrl(it.decodeToString()) }
    }

    companion object {
        private val WELL_KNOWN_TIMEOUT = 10.seconds
        private const val MAX_URL_LENGTH = 2048

        /** The key Lattice Server advertises its push settings under. */
        const val PUSH_KEY = "io.lattice.push"
        const val NTFY_URL_KEY = "ntfy_url"

        /** Where the client well-known of [serverName] is: on its host name, without the port, over HTTPS. */
        fun clientWellKnownUrl(serverName: String): String = "https://${hostOf(serverName)}/.well-known/matrix/client"

        /** The host name of a server name: an IPv6 literal with its brackets, anything else up to its port. */
        private fun hostOf(serverName: String): String = if (serverName.startsWith("[")) {
            serverName.substringBefore("]") + "]"
        } else {
            serverName.substringBefore(":")
        }

        /**
         * The ntfy server in a client well-known's [json], or null where there is none or what is there is not one. Only an
         * `https` URL of a host, and an optional port, is one: no user, no path but `/`, no query, no fragment, nothing to
         * trim, as ntfy itself only serves at the root of its base URL.
         */
        fun parseNtfyServerUrl(json: String): String? {
            val root = runCatchingExceptions { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return null
            val push = root[PUSH_KEY] as? JsonObject ?: return null
            val value = (push[NTFY_URL_KEY] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            val hasStrayCharacters = value.any { it.isWhitespace() || it.isISOControl() }
            if (value.isEmpty() || value.length > MAX_URL_LENGTH || hasStrayCharacters) return null
            val uri = runCatchingExceptions { URI(value) }.getOrNull() ?: return null
            val isPlainServer = uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrEmpty() &&
                uri.rawUserInfo == null &&
                (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") &&
                uri.rawQuery == null &&
                uri.rawFragment == null
            if (!isPlainServer) return null
            return NtfyTopics.normalizeServerUrl(value)
        }
    }
}
