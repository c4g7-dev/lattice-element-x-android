/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room.state

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.api.room.state.RoomStateReader
import io.element.android.libraries.matrix.impl.util.cancelAndDestroy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeToSequence
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.RoomStateEvent
import org.matrix.rustcomponents.sdk.RoomStateEventsListener
import timber.log.Timber
import uniffi.ruma_events.stateEventTypeFromString
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Lattice: [RoomStateReader] on the Rust SDK. The local side reads the SDK's store, and state is sent through it; the fetches are requests of their own
 * to the homeserver's client-server API, on the session's access token, as [TypedRoomCreator][io.element.android.libraries.matrix.impl.createroom.TypedRoomCreator]
 * creates rooms: the SDK has no call that reads a room's state from the server.
 *
 * The token is the one the SDK holds at that moment. An expired one is answered with 401: then [refreshSession] has the
 * SDK make an authenticated request of its own, which renews the token where the server issues refresh tokens, and the
 * request is sent once more with the token the session has then. The token is never logged.
 */
internal class RustRoomStateReader(
    private val client: Client,
    private val dispatcher: CoroutineDispatcher,
    private val session: suspend () -> Session = { client.session().let { Session(homeserverUrl = it.homeserverUrl, accessToken = it.accessToken) } },
    private val refreshSession: suspend () -> Unit = { runCatchingExceptions { client.requestOpenidToken() } },
    private val http: HttpGet = UrlConnectionGet,
) : RoomStateReader {
    data class Session(val homeserverUrl: String, val accessToken: String)

    /** A GET with a bearer token, whose answer's body is read by `read` with the status code. */
    interface HttpGet {
        fun <T> get(url: String, accessToken: String, read: (code: Int, body: InputStream?) -> T): T
    }

    class StateRequestException(message: String) : IOException(message)

    override suspend fun fetchStateEvent(roomId: RoomId, eventType: String, stateKey: String): Result<String?> = withContext(dispatcher) {
        runCatchingExceptions {
            val path = "rooms/${encode(roomId.value)}/state/${encode(eventType)}/${encode(stateKey)}"
            authenticatedGet(path) { code, body ->
                when {
                    code in HTTP_SUCCESS -> body?.bufferedReader()?.use { it.readText() }.orEmpty()
                    code == HttpURLConnection.HTTP_NOT_FOUND -> null
                    else -> throw StateRequestException("Reading $eventType in $roomId: HTTP $code")
                }
            }
        }
    }

    override suspend fun fetchStateEvents(roomId: RoomId, eventTypes: Set<String>): Result<List<RawStateEvent>> = withContext(dispatcher) {
        runCatchingExceptions {
            authenticatedGet("rooms/${encode(roomId.value)}/state") { code, body ->
                if (code !in HTTP_SUCCESS || body == null) {
                    throw StateRequestException("Reading the state of $roomId: HTTP $code")
                }
                parseStateEvents(body, eventTypes)
            }
        }
    }

    override suspend fun localStateEvents(roomId: RoomId, eventType: String): List<RawStateEvent> = withContext(dispatcher) {
        runCatchingExceptions {
            client.getRoom(roomId.value)?.use { room ->
                room.stateEvents(stateEventTypeFromString(eventType)).map { it.toRawStateEvent(eventType) }
            }.orEmpty()
        }
            .onFailure { Timber.w(it, "Could not read the local $eventType of $roomId") }
            .getOrDefault(emptyList())
    }

    override fun localStateEventsFlow(roomId: RoomId, eventType: String): Flow<List<RawStateEvent>> = callbackFlow {
        val room = runCatchingExceptions { client.getRoom(roomId.value) }.getOrNull()
        val taskHandle = room?.let {
            runCatchingExceptions {
                it.subscribeToStateEvents(
                    stateEventTypeFromString(eventType),
                    object : RoomStateEventsListener {
                        override fun onUpdate(events: List<RoomStateEvent>) {
                            trySend(events.map { event -> event.toRawStateEvent(eventType) })
                        }
                    },
                )
            }
                .onFailure { Timber.w(it, "Could not follow the local $eventType of $roomId") }
                .getOrNull()
        }
        awaitClose {
            taskHandle?.cancelAndDestroy()
            room?.destroy()
        }
    }
        .buffer(Channel.CONFLATED)
        .flowOn(dispatcher)

    override suspend fun sendStateEvent(roomId: RoomId, eventType: String, stateKey: String, contentJson: String): Result<Unit> =
        withContext(dispatcher) {
            runCatchingExceptions {
                val room = client.getRoom(roomId.value) ?: throw StateRequestException("Sending $eventType in $roomId: the room is not known")
                room.use { it.sendStateEventRaw(eventType, stateKey, contentJson, null) }
                Unit
            }
        }

    private suspend fun <T> authenticatedGet(path: String, read: (code: Int, body: InputStream?) -> T): T {
        return try {
            send(path) { code, body -> if (code == HttpURLConnection.HTTP_UNAUTHORIZED) throw UnauthorizedException() else read(code, body) }
        } catch (_: UnauthorizedException) {
            Timber.i("Reading room state: the access token was refused, renewing it")
            refreshSession()
            send(path, read)
        }
    }

    private suspend fun <T> send(path: String, read: (code: Int, body: InputStream?) -> T): T {
        val current = session()
        val url = current.homeserverUrl.trimEnd('/') + CLIENT_API_PREFIX + path
        return http.get(url, current.accessToken, read)
    }

    private class UnauthorizedException : IOException("Unauthorized")

    companion object {
        const val CLIENT_API_PREFIX = "/_matrix/client/v3/"
        private const val TIMEOUT_MS = 30_000
        private val HTTP_SUCCESS = 200..299

        /** A path segment: everything but unreserved characters percent-encoded, a space as `%20`. */
        fun encode(segment: String): String = URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")

        /**
         * The events of the types [eventTypes] in the JSON array of state events [body] (the answer to `GET /rooms/{id}/state`),
         * read one event at a time, so that a room with many members is not held in memory as a whole. An event without a
         * string type, a string state key or an object content is skipped.
         */
        @OptIn(ExperimentalSerializationApi::class)
        fun parseStateEvents(body: InputStream, eventTypes: Set<String>): List<RawStateEvent> {
            return Json.decodeToSequence(body, JsonElement.serializer(), DecodeSequenceMode.ARRAY_WRAPPED)
                .mapNotNull { element ->
                    val event = element as? JsonObject ?: return@mapNotNull null
                    val type = event.string("type")?.takeIf { it in eventTypes } ?: return@mapNotNull null
                    val stateKey = event.string("state_key") ?: return@mapNotNull null
                    val content = event["content"] as? JsonObject ?: return@mapNotNull null
                    RawStateEvent(type = type, stateKey = stateKey, contentJson = content.toString())
                }
                .toList()
        }

        private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
    }

    private object UrlConnectionGet : HttpGet {
        override fun <T> get(url: String, accessToken: String, read: (code: Int, body: InputStream?) -> T): T {
            val connection = URL(url).openConnection() as HttpURLConnection
            return try {
                connection.requestMethod = "GET"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
                val code = connection.responseCode
                val stream = if (code in HTTP_SUCCESS) connection.inputStream else connection.errorStream
                stream.use { read(code, it) }
            } finally {
                connection.disconnect()
            }
        }
    }
}

/** The subscribed type rather than the event's own: the SDK hands it back as a `StateEventType` whose custom variant has no readable string. */
private fun RoomStateEvent.toRawStateEvent(eventType: String) = RawStateEvent(type = eventType, stateKey = stateKey, contentJson = contentJson)
