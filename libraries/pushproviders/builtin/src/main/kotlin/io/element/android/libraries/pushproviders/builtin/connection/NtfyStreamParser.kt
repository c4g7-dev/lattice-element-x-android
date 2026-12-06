/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

/**
 * One line of an ntfy JSON stream (`GET /<topics>/json`), see https://docs.ntfy.sh/subscribe/api/#json-message-format.
 */
sealed interface NtfyEvent {
    /** The subscription is open; [topics] are the topics of the request, which ntfy sends back comma-separated. */
    data class Open(val topics: List<String>) : NtfyEvent

    /** Sent by the server when nothing else was sent for a while (45 seconds on ntfy.sh), so the connection is known to be alive. */
    data object Keepalive : NtfyEvent

    /**
     * A push. [body] is what the push gateway published: ntfy sends it as text, or in base64 when it is not valid UTF-8.
     */
    class Message(
        val id: String,
        val time: Long,
        val topic: String,
        val body: ByteArray,
    ) : NtfyEvent

    /** An event this client has no use for, such as `poll_request`, `message_delete` or `message_clear`. */
    data class Other(val event: String) : NtfyEvent

    /** A line which is not an event. */
    data object Invalid : NtfyEvent
}

class NtfyStreamParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(line: String): NtfyEvent {
        val message = try {
            json.decodeFromString<NtfyJsonMessage>(line)
        } catch (_: IllegalArgumentException) {
            // SerializationException is an IllegalArgumentException
            return NtfyEvent.Invalid
        }
        return when (message.event) {
            EVENT_OPEN -> NtfyEvent.Open(topics = message.topic.orEmpty().split(',').filter { it.isNotEmpty() })
            EVENT_KEEPALIVE -> NtfyEvent.Keepalive
            EVENT_MESSAGE -> toMessage(message)
            null -> NtfyEvent.Invalid
            else -> NtfyEvent.Other(message.event)
        }
    }

    private fun toMessage(message: NtfyJsonMessage): NtfyEvent {
        val id = message.id?.takeIf { it.isNotEmpty() } ?: return NtfyEvent.Invalid
        val topic = message.topic?.takeIf { it.isNotEmpty() } ?: return NtfyEvent.Invalid
        val text = message.message.orEmpty()
        val body = when (message.encoding) {
            null, "" -> text.encodeToByteArray()
            ENCODING_BASE64 -> try {
                Base64.decode(text)
            } catch (_: IllegalArgumentException) {
                return NtfyEvent.Invalid
            }
            else -> return NtfyEvent.Invalid
        }
        return NtfyEvent.Message(
            id = id,
            time = message.time ?: 0,
            topic = topic,
            body = body,
        )
    }

    @Serializable
    private data class NtfyJsonMessage(
        @SerialName("id") val id: String? = null,
        @SerialName("time") val time: Long? = null,
        @SerialName("event") val event: String? = null,
        @SerialName("topic") val topic: String? = null,
        @SerialName("message") val message: String? = null,
        @SerialName("encoding") val encoding: String? = null,
    )

    private companion object {
        const val EVENT_OPEN = "open"
        const val EVENT_KEEPALIVE = "keepalive"
        const val EVENT_MESSAGE = "message"
        const val ENCODING_BASE64 = "base64"
    }
}
