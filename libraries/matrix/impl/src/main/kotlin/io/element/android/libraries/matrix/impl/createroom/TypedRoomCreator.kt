/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.createroom

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.createroom.CreateRoomParameters
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lattice: creates a room of a type the SDK cannot create (see [TypedRoomRequest]) with a request of its own, on the
 * session's access token.
 *
 * The token is the one the SDK holds at that moment. An expired one is answered with 401: then [refreshSession] has the
 * SDK make an authenticated request of its own, which renews the token where the server issues refresh tokens, and the
 * request is sent once more with the token the session has then.
 */
internal class TypedRoomCreator(
    private val session: suspend () -> Session,
    private val refreshSession: suspend () -> Unit,
    private val post: suspend (url: String, accessToken: String, body: String) -> Response = ::postJson,
) {
    data class Session(val homeserverUrl: String, val accessToken: String)

    data class Response(val code: Int, val body: String)

    class CreateRoomException(message: String) : IOException(message)

    suspend fun create(params: CreateRoomParameters, roomType: String): RoomId {
        val body = TypedRoomRequest.body(params, roomType)
        var response = send(body)
        if (response.code == HttpURLConnection.HTTP_UNAUTHORIZED) {
            Timber.i("Creating a room of type $roomType: the access token was refused, renewing it")
            refreshSession()
            response = send(body)
        }
        val json = runCatchingExceptions { Json.parseToJsonElement(response.body).jsonObject }.getOrNull()
        val roomId = json?.get("room_id")?.jsonPrimitive?.contentOrNull
        if (response.code in 200..299 && roomId != null) {
            return RoomId(roomId)
        }
        val errcode = json?.get("errcode")?.jsonPrimitive?.contentOrNull
        val error = json?.get("error")?.jsonPrimitive?.contentOrNull
        throw CreateRoomException("Could not create a room of type $roomType: HTTP ${response.code} $errcode $error")
    }

    private suspend fun send(body: String): Response {
        val current = session()
        val url = current.homeserverUrl.trimEnd('/') + CREATE_ROOM_PATH
        return post(url, current.accessToken, body)
    }

    companion object {
        const val CREATE_ROOM_PATH = "/_matrix/client/v3/createRoom"
        private const val TIMEOUT_MS = 30_000

        private fun postJson(url: String, accessToken: String, body: String): Response {
            val connection = URL(url).openConnection() as HttpURLConnection
            return try {
                connection.requestMethod = "POST"
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                Response(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
            } finally {
                connection.disconnect()
            }
        }
    }
}
