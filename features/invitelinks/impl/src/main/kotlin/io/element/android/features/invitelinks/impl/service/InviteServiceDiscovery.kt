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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import timber.log.Timber
import java.net.URI
import java.net.URISyntaxException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

/**
 * The invite service of the user's homeserver.
 *
 * @property api the service's client.
 * @property info the service's info, or null if it didn't answer: then no link can be made.
 */
data class InviteServiceHandle(
    val api: InvitesApi,
    val info: InviteServiceInfo?,
)

/**
 * Lattice: finds the invite service of the user's own homeserver, which makes the user's links, as the desktop's
 * `InviteDiscovery`: Lattice Server advertises it in the homeserver's client well-known. The service is given the
 * user's access token, so it must be on the homeserver's own origin (scheme, host and port); one elsewhere is taken
 * for none.
 */
interface InviteServiceDiscovery {
    /** The service, or null if the homeserver has none. */
    suspend fun find(): InviteServiceHandle?
}

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultInviteServiceDiscovery(
    private val client: MatrixClient,
    private val http: InviteHttp,
) : InviteServiceDiscovery {
    private val lock = Mutex()

    /** The base URL of the homeserver's service, once the well-known was read; empty when it has none. */
    @Volatile
    private var knownBaseUrl: String? = null
    private val infos = ConcurrentHashMap<String, InviteServiceInfo>()

    override suspend fun find(): InviteServiceHandle? {
        val baseUrl = baseUrl()?.takeIf { it.isNotEmpty() } ?: return null
        val api = InvitesApi(baseUrl, http)
        val info = infos[baseUrl] ?: try {
            api.info().also { infos[baseUrl] = it }
        } catch (e: InviteServiceException) {
            Timber.w("Lattice invites: the invite service did not answer (HTTP ${e.status})")
            null
        }
        return InviteServiceHandle(api = api, info = info)
    }

    private suspend fun baseUrl(): String? = lock.withLock {
        val known = knownBaseUrl
        if (known != null) return@withLock known
        val url = clientWellKnownUrl(client.userIdServerName())
        val wellKnown = withTimeoutOrNull(WELL_KNOWN_TIMEOUT) { client.getUrl(url) }
            ?.onFailure { Timber.w("Lattice invites: could not read the homeserver's well-known") }
            ?.getOrNull()
            ?: return@withLock null
        // The well-known was read: whether it names a service or not, that is known for the session.
        val advertised = parseInvitesBaseUrl(wellKnown.toString(Charsets.UTF_8))
        val baseUrl = if (advertised != null && !isSameOrigin(advertised, client.homeserverUrl)) {
            Timber.w("Lattice invites: the advertised invite service is not on the homeserver's origin, so it is not used")
            ""
        } else {
            advertised.orEmpty()
        }
        knownBaseUrl = baseUrl
        baseUrl
    }

    companion object {
        private val WELL_KNOWN_TIMEOUT = 10.seconds
        private const val WELL_KNOWN_KEY = "io.lattice.invites"

        /** The client well-known of a server name, as the call budget reads it. */
        fun clientWellKnownUrl(serverName: String): String = "https://${hostOf(serverName)}/.well-known/matrix/client"

        /** The host name of a server name: an IPv6 literal with its brackets, anything else up to its port. */
        private fun hostOf(serverName: String): String = if (serverName.startsWith("[")) {
            serverName.substringBefore("]") + "]"
        } else {
            serverName.substringBefore(":")
        }

        /**
         * The invite service's base URL in a client well-known, without its trailing slashes; https only, or http on
         * this device.
         */
        fun parseInvitesBaseUrl(json: String): String? {
            val root = try {
                Json.parseToJsonElement(json) as? JsonObject
            } catch (e: SerializationException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            } ?: return null
            val entry = root[WELL_KNOWN_KEY] as? JsonObject ?: return null
            val baseUrl = (entry["base_url"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            val uri = try {
                URI(baseUrl)
            } catch (e: URISyntaxException) {
                return null
            }
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase() ?: return null
            if (!isAllowedScheme(scheme, host) || uri.rawUserInfo != null) return null
            return baseUrl.trimEnd('/')
        }

        private fun isAllowedScheme(scheme: String?, host: String): Boolean {
            if (scheme == "https") return true
            return scheme == "http" && (host == "localhost" || host == "127.0.0.1")
        }
    }
}
