/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/**
 * Lattice: the topics, endpoints and server addresses of the built-in push connection, the way the ntfy app makes them for
 * UnifiedPush.
 */
object NtfyTopics {
    private const val TOPIC_PREFIX = "up"

    /**
     * ntfy charges the pushes of a topic to the phone that subscribed to it, and not to the homeserver that publishes for all of
     * its users, only for the topics of `up` and 12 more characters (`isUnifiedPushTopic` in ntfy's server).
     */
    private const val TOPIC_RANDOM_LENGTH = 12
    private const val TOPIC_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

    /**
     * A new topic: anybody who knows it can read the pushes, so it is long and random (62^12, about 71 bits).
     */
    fun newTopic(random: Random = SecureRandom().asKotlinRandom()): String {
        return TOPIC_PREFIX + (1..TOPIC_RANDOM_LENGTH).map { TOPIC_ALPHABET[random.nextInt(TOPIC_ALPHABET.length)] }.joinToString("")
    }

    fun isValidTopic(topic: String): Boolean {
        return topic.length == TOPIC_PREFIX.length + TOPIC_RANDOM_LENGTH &&
            topic.startsWith(TOPIC_PREFIX) &&
            topic.all { it in TOPIC_ALPHABET }
    }

    /**
     * The push key of the pusher. ntfy's Matrix gateway publishes to the topic it names, as long as it starts with the server's
     * base URL; `up=1` makes ntfy pass the push on unchanged, and charge it to the subscriber.
     */
    fun endpoint(serverUrl: String, topic: String): String = "$serverUrl/$topic?up=1"

    /**
     * Returns the address of an ntfy server as it is stored, without a trailing slash, or null if [input] is not one. Without a
     * scheme, https is meant.
     */
    fun normalizeServerUrl(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val url = withScheme.toHttpUrlOrNull() ?: return null
        val hasCredentials = url.username.isNotEmpty() || url.password.isNotEmpty()
        val hasExtras = url.querySize > 0 || url.fragment != null
        if (url.host.isEmpty() || hasCredentials || hasExtras) return null
        val path = url.encodedPath.trimEnd('/')
        val port = if (url.port == defaultPort(url.scheme)) "" else ":${url.port}"
        val host = if (url.host.contains(':')) "[${url.host}]" else url.host
        return "${url.scheme}://$host$port$path"
    }

    private fun defaultPort(scheme: String) = if (scheme == "http") 80 else 443
}
