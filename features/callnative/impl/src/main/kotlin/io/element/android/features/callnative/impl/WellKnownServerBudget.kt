/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.impl

import io.element.android.call.api.ElementCallServerBudget
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import timber.log.Timber

/**
 * Lattice: the budget the session's homeserver publishes for calls, as the desktop reads it: in its
 * `.well-known/matrix/client`, `"io.lattice.media": { "server_egress_budget_mbps": <number> }`, how much its media server
 * can send to calls, in Mbit/s. Lattice Server publishes 80 % of its uplink there.
 *
 * The Rust SDK keeps no part of the client well-known it does not know, so it is fetched here, with the session's own
 * HTTP client, from the server name of the user's id (as the spec's discovery does), once per call. Anything but a JSON
 * number from 0.001 to 100 000 is no budget, as is a server without the file or the key: the call is then sent as it is
 * without one.
 */
class WellKnownServerBudget(private val client: MatrixClient) : ElementCallServerBudget {
    override suspend fun egressBudgetMbps(): Double? {
        val url = clientWellKnownUrl(client.userIdServerName())
        return client.getUrl(url)
            .map { parseServerEgressBudget(it.decodeToString()) }
            .onFailure { Timber.w(it, "NativeCall: could not read the server's well-known for its call budget") }
            .getOrNull()
    }

    companion object {
        /** The key Lattice Server publishes its media settings under. */
        const val MEDIA_KEY = "io.lattice.media"
        const val EGRESS_BUDGET_KEY = "server_egress_budget_mbps"

        /** The least a budget may be, 1 kbit/s, and the most, 100 Gbit/s: anything else is a mistake, and no budget. */
        const val MIN_EGRESS_BUDGET_MBPS = 0.001
        const val MAX_EGRESS_BUDGET_MBPS = 100_000.0

        /** A JSON number, and only that: no sign but a minus, no leading zeros, no `NaN`, no suffix. */
        private val JSON_NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")

        /** Where the client well-known of [serverName] is: on its host name, without the port, over HTTPS. */
        fun clientWellKnownUrl(serverName: String): String = "https://${hostOf(serverName)}/.well-known/matrix/client"

        /** The host name of a server name: an IPv6 literal with its brackets, anything else up to its port. */
        internal fun hostOf(serverName: String): String = if (serverName.startsWith("[")) {
            serverName.substringBefore("]") + "]"
        } else {
            serverName.substringBefore(":")
        }

        /** The budget in a client well-known's [json], or null where there is none or what is there is not one. */
        fun parseServerEgressBudget(json: String): Double? {
            val root = runCatchingExceptions { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return null
            val media = root[MEDIA_KEY] as? JsonObject ?: return null
            val value = media[EGRESS_BUDGET_KEY] as? JsonPrimitive ?: return null
            if (value.isString || !JSON_NUMBER.matches(value.content)) return null
            return value.content.toDoubleOrNull()?.takeIf { it.isFinite() && it >= MIN_EGRESS_BUDGET_MBPS && it <= MAX_EGRESS_BUDGET_MBPS }
        }
    }
}
