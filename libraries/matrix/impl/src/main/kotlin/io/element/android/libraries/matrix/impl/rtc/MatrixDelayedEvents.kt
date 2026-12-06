/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.rtc

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.matrix.rtc.FfiBackendException
import timber.log.Timber
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/**
 * Lattice: MSC4140 delayed events, the call's dead man's switch, as requests of their own to the homeserver's client-server
 * API on the session's access token: the SDK bindings have none (matrix-rust-sdk#6973). [RustRoomStateReader]
 * [io.element.android.libraries.matrix.impl.room.state.RustRoomStateReader] reads room state the same way.
 *
 * The RTC core decides when: it schedules the delayed leave before it joins, restarts it on every keep-alive beat, and
 * cancels it after its own leave. This only carries those requests, as matrix-js-sdk carries them for Element Call on the
 * desktop:
 * - Nothing is sent before `/versions` says that the server has delayed events (`org.matrix.msc4140`, and `org.matrix.msc4354`
 *   for a sticky one): a server without them would take the delay for an unknown query parameter and send the leave at once.
 *   Without them the answer is `M_UNRECOGNIZED`, on which the core joins without a delayed leave for the rest of the session,
 *   as it did before this existed.
 * - A delayed event is scheduled on MSC4140's own endpoint, and on the send endpoints with the delay as a query parameter
 *   where the server does not know that one (an older revision); a restart or cancel likewise, per action or with the action
 *   in the body.
 * - The server's maximum delay is kept to: read from a refusal (`M_MAX_DELAY_EXCEEDED` with its maximum, or `M_DELAY_TOO_LARGE`
 *   and the maximum from the capabilities), the delay is shortened to it and sent again, and every later one is sent within
 *   it. A maximum too short for the keep-alive to restart the delay before it fires ([MIN_USABLE_DELAY_MS]) is taken as no
 *   delayed events.
 *
 * An expired token is answered with 401: [refreshSession] then has the SDK renew it, and the request is sent once more. The
 * token is never logged. Every failure is an [FfiBackendException] with the server's errcode and status, which is what the
 * core classifies on.
 */
internal class MatrixDelayedEvents(
    private val session: suspend () -> Session,
    private val refreshSession: suspend () -> Unit,
    private val http: Http = UrlConnectionHttp,
    private val newTransactionId: () -> String = { "lattice-delayed-${UUID.randomUUID()}" },
) {
    data class Session(val homeserverUrl: String, val accessToken: String)

    /** One request with a bearer token and, for a PUT or a POST, a JSON body. */
    interface Http {
        fun request(method: String, url: String, accessToken: String, body: String?): Answer
    }

    /** The status, the body (empty when there is none) and the `Retry-After` header in ms, if any. */
    data class Answer(val code: Int, val body: String, val retryAfterMs: Long? = null)

    /** What the server said of itself in `/versions`; asked once, the first time it is needed. */
    private data class Support(val delayedEvents: Boolean, val stickyEvents: Boolean)

    private val supportMutex = Mutex()

    @Volatile
    private var support: Support? = null

    /** Set once MSC4140's own scheduling endpoint has been answered `M_UNRECOGNIZED`: from then on the send endpoints. */
    @Volatile
    private var schedulesOnSendEndpoints = false

    /** Set once a per-action update endpoint has been answered `M_UNRECOGNIZED`: from then on the action goes in the body. */
    @Volatile
    private var updatesWithActionInBody = false

    /** The longest delay the server accepts, once it has said. */
    @Volatile
    var maxDelayMs: Long? = null
        private set

    /** A delayed state event: the room-state membership format's delayed leave. Returns its delay id. */
    suspend fun scheduleStateEvent(roomId: String, eventType: String, stateKey: String, contentJson: String, delayMs: Long): String {
        requireSupport(sticky = false)
        val content = parseContent(contentJson)
        return scheduleWithinMaximum(delayMs) { delay ->
            val transactionId = newTransactionId()
            scheduleOnBestEndpoint(
                dedicatedPath = delayedEventPath(roomId, eventType, transactionId),
                dedicatedBody = buildJsonObject {
                    put("delay_ms", delay)
                    put("content", content)
                    put("state_key", stateKey)
                },
                legacyPath = "$CLIENT_V3/rooms/${encode(roomId)}/state/${encode(eventType)}/${encode(stateKey)}?$DELAY_PARAMETER=$delay",
                legacyBody = contentJson,
            )
        }
    }

    /** A delayed sticky event (MSC4354): the sticky membership formats' delayed leave. Returns its delay id. */
    suspend fun scheduleStickyEvent(roomId: String, eventType: String, contentJson: String, stickyDurationMs: Long, delayMs: Long): String {
        requireSupport(sticky = true)
        val content = parseContent(contentJson)
        return scheduleWithinMaximum(delayMs) { delay ->
            val transactionId = newTransactionId()
            scheduleOnBestEndpoint(
                dedicatedPath = delayedEventPath(roomId, eventType, transactionId),
                dedicatedBody = buildJsonObject {
                    put("delay_ms", delay)
                    put("content", content)
                    put(STICKY_DURATION_PARAMETER, stickyDurationMs)
                },
                legacyPath = "$CLIENT_V3/rooms/${encode(roomId)}/send/${encode(eventType)}/${encode(transactionId)}" +
                    "?$DELAY_PARAMETER=$delay&$STICKY_DURATION_PARAMETER=$stickyDurationMs",
                legacyBody = contentJson,
            )
        }
    }

    /** Starts the delay of [delayId] over. `M_NOT_FOUND` when it is gone: it fired, or was cancelled. */
    suspend fun restart(delayId: String) = update(delayId, ACTION_RESTART)

    /** Drops [delayId] without sending it. `M_NOT_FOUND` when it is gone. */
    suspend fun cancel(delayId: String) = update(delayId, ACTION_CANCEL)

    /** Sends [delayId] now rather than when its delay runs out. `M_NOT_FOUND` when it is gone. */
    suspend fun send(delayId: String) = update(delayId, ACTION_SEND)

    private suspend fun update(delayId: String, action: String) {
        // A delay id can only come from a server that has delayed events, but one restored without asking is asked too.
        requireSupport(sticky = false)
        if (!updatesWithActionInBody) {
            val answer = authenticated("POST", "$MSC4140_PREFIX/delayed_events/${encode(delayId)}/$action", EMPTY_OBJECT)
            if (!answer.isUnrecognized()) {
                answer.orThrow("$action of a delayed event")
                return
            }
            Timber.i("MatrixRTC delayed events: the server has no per-action update endpoint, sending the action in the body")
            updatesWithActionInBody = true
        }
        val body = buildJsonObject { put("action", action) }.toString()
        authenticated("POST", "$MSC4140_PREFIX/delayed_events/${encode(delayId)}", body).orThrow("$action of a delayed event")
    }

    /**
     * Sends [schedule] with the delay held to the server's maximum, and once more, shorter, when the server refuses it as too
     * long. Refused below [MIN_USABLE_DELAY_MS], it is as if the server had no delayed events.
     */
    private suspend fun scheduleWithinMaximum(requestedDelayMs: Long, schedule: suspend (delayMs: Long) -> Answer): String {
        // A call that asks for less than the usable minimum itself is not second-guessed: only a shortening can refuse.
        val shortest = minOf(MIN_USABLE_DELAY_MS, requestedDelayMs)
        var delay = maxDelayMs?.let { minOf(it, requestedDelayMs) } ?: requestedDelayMs
        repeat(MAX_SHORTENINGS + 1) {
            if (delay < shortest) throw unusableMaximum(delay)
            val answer = schedule(delay)
            if (answer.code in HTTP_SUCCESS) {
                return answer.json()?.string("delay_id") ?: throw answer.failure("scheduling a delayed event: no delay_id in the answer")
            }
            val maximum = maximumFrom(answer) ?: answer.throwFailure("scheduling a delayed event")
            val shorter = maximum.takeIf { it < delay } ?: delay / 2
            Timber.i("MatrixRTC delayed events: a delay of $delay ms is too long for the server, trying $shorter ms")
            maxDelayMs = shorter
            delay = shorter
        }
        throw unusableMaximum(delay)
    }

    /**
     * MSC4140's own endpoint, or the send endpoint with the delay as a query parameter once the server has said it does not
     * know the first. The answer is returned as it is, failures included, for [scheduleWithinMaximum] to read.
     */
    private suspend fun scheduleOnBestEndpoint(dedicatedPath: String, dedicatedBody: JsonObject, legacyPath: String, legacyBody: String): Answer {
        if (!schedulesOnSendEndpoints) {
            val answer = authenticated("PUT", dedicatedPath, dedicatedBody.toString())
            if (!answer.isUnrecognized()) return answer
            Timber.i("MatrixRTC delayed events: the server has no delayed_event endpoint, scheduling on the send endpoints")
            schedulesOnSendEndpoints = true
        }
        return authenticated("PUT", legacyPath, legacyBody)
    }

    /**
     * The server's maximum from a refusal for a delay too long: the number in Synapse's older `M_MAX_DELAY_EXCEEDED`, or for
     * `M_DELAY_TOO_LARGE` the one in the capabilities. Null when the answer is not such a refusal; [Long.MAX_VALUE] for one
     * whose maximum cannot be found, and then the delay is halved.
     */
    private suspend fun maximumFrom(answer: Answer): Long? {
        val json = answer.json() ?: return null
        val maximum = when (json.string("errcode")) {
            "M_UNKNOWN" -> if (json.string(LEGACY_ERRCODE_FIELD) == "M_MAX_DELAY_EXCEEDED") json.long(LEGACY_MAX_DELAY_FIELD) else return null
            "M_DELAY_TOO_LARGE", "ORG.MATRIX.MSC4140_DELAY_TOO_LARGE" -> capabilityMaxDelay()
            else -> return null
        }
        // MSC4140's capability says 0 where delayed events are turned off.
        if (maximum == 0L) throw unsupported("The homeserver's delayed events are turned off (a maximum delay of 0)")
        return maximum?.takeIf { it > 0 } ?: Long.MAX_VALUE
    }

    /** The maximum delay of the `m.delayed_events` capability, or null when the capabilities cannot be read or have none. */
    private suspend fun capabilityMaxDelay(): Long? {
        val answer = try {
            authenticated("GET", "$CLIENT_V3/capabilities", null)
        } catch (failure: FfiBackendException) {
            Timber.i(failure, "MatrixRTC delayed events: could not read the capabilities for the maximum delay")
            return null
        }
        if (answer.code !in HTTP_SUCCESS) return null
        val capabilities = answer.json()?.get("capabilities") as? JsonObject ?: return null
        val capability = (capabilities[STABLE_CAPABILITY] ?: capabilities[UNSTABLE_CAPABILITY]) as? JsonObject ?: return null
        return capability.long("max_delay_ms")
    }

    /** Throws `M_UNRECOGNIZED` unless `/versions` says that the server has delayed events, and sticky events for a sticky one. */
    private suspend fun requireSupport(sticky: Boolean) {
        val known = this.support ?: supportMutex.withLock {
            this.support ?: readSupport().also {
                Timber.i("MatrixRTC delayed events: the server has delayed events ${it.delayedEvents}, sticky events ${it.stickyEvents}")
                this.support = it
            }
        }
        if (!known.delayedEvents) throw unsupported("The homeserver does not advertise delayed events (MSC4140)")
        if (sticky && !known.stickyEvents) throw unsupported("The homeserver does not advertise sticky events (MSC4354)")
    }

    private suspend fun readSupport(): Support {
        val answer = request("GET", "/_matrix/client/versions", null)
        if (answer.code !in HTTP_SUCCESS) answer.throwFailure("reading the server's versions")
        val features = answer.json()?.get("unstable_features") as? JsonObject
        return Support(
            delayedEvents = features.flag(MSC4140),
            stickyEvents = features.flag(MSC4354),
        )
    }

    /** A request on the session's token, sent once more on a renewed one when the token is refused as expired. */
    private suspend fun authenticated(method: String, path: String, body: String?): Answer {
        val answer = request(method, path, body)
        if (answer.code != HttpURLConnection.HTTP_UNAUTHORIZED) return answer
        Timber.i("MatrixRTC delayed events: the access token was refused, renewing it")
        refreshSession()
        return request(method, path, body)
    }

    private suspend fun request(method: String, path: String, body: String?): Answer {
        val current = session()
        val url = current.homeserverUrl.trimEnd('/') + path
        return try {
            http.request(method, url, current.accessToken, body)
        } catch (failure: IOException) {
            throw FfiBackendException.Failed(
                errcode = null,
                status = null,
                retryAfterMs = null,
                permanent = false,
                reason = "Delayed events: ${failure.message ?: failure.javaClass.simpleName}",
            )
        }
    }

    private fun parseContent(contentJson: String): JsonElement = try {
        Json.parseToJsonElement(contentJson)
    } catch (failure: IllegalArgumentException) {
        throw FfiBackendException.Failed(errcode = null, status = null, retryAfterMs = null, permanent = true, reason = "Not JSON content: ${failure.message}")
    }

    private fun delayedEventPath(roomId: String, eventType: String, transactionId: String) =
        "$MSC4140_PREFIX/rooms/${encode(roomId)}/delayed_event/${encode(eventType)}/${encode(transactionId)}"

    /** A server that does not know the endpoint: `M_UNRECOGNIZED`, or a 404 or 405 that is not a Matrix error at all. */
    private fun Answer.isUnrecognized(): Boolean {
        val errcode = json()?.string("errcode")
        return errcode == "M_UNRECOGNIZED" || errcode == null && (code == HttpURLConnection.HTTP_NOT_FOUND || code == HttpURLConnection.HTTP_BAD_METHOD)
    }

    private fun Answer.orThrow(what: String) {
        if (code !in HTTP_SUCCESS) throwFailure(what)
    }

    private fun Answer.throwFailure(what: String): Nothing = throw failure("$what: HTTP $code")

    private fun Answer.failure(what: String): FfiBackendException {
        val json = json()
        return FfiBackendException.Failed(
            errcode = json?.string("errcode"),
            status = code.toUShort(),
            retryAfterMs = (json?.long("retry_after_ms") ?: retryAfterMs)?.toULong(),
            permanent = false,
            reason = json?.string("error")?.let { "$what, $it" } ?: what,
        )
    }

    private fun Answer.json(): JsonObject? = try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun unusableMaximum(delayMs: Long) =
        unsupported("The homeserver's maximum delay, $delayMs ms or less, is too short to keep a call's delayed leave alive")

    /** As the core reads a server without delayed events, and as this backend answered before it had them. */
    private fun unsupported(reason: String) = FfiBackendException.Failed(
        errcode = "M_UNRECOGNIZED",
        status = HttpURLConnection.HTTP_NOT_FOUND.toUShort(),
        retryAfterMs = null,
        permanent = false,
        reason = reason,
    )

    companion object {
        /**
         * The shortest delay a call can live with: the call restarts it every 10 s (half of its 20 s keep-alive), so a
         * shorter maximum would let the delayed leave fire between two restarts.
         */
        const val MIN_USABLE_DELAY_MS = 15_000L

        /** How many times a delay is shortened for a refusal before the server is taken to have no usable delayed events. */
        private const val MAX_SHORTENINGS = 4

        private const val CLIENT_V3 = "/_matrix/client/v3"
        private const val MSC4140 = "org.matrix.msc4140"
        private const val MSC4354 = "org.matrix.msc4354"
        private const val MSC4140_PREFIX = "/_matrix/client/unstable/$MSC4140"
        private const val DELAY_PARAMETER = "$MSC4140.delay"
        private const val STICKY_DURATION_PARAMETER = "$MSC4354.sticky_duration_ms"
        private const val LEGACY_ERRCODE_FIELD = "$MSC4140.errcode"
        private const val LEGACY_MAX_DELAY_FIELD = "$MSC4140.max_delay"
        private const val STABLE_CAPABILITY = "m.delayed_events"
        private const val UNSTABLE_CAPABILITY = "$MSC4140.delayed_events"
        private const val ACTION_RESTART = "restart"
        private const val ACTION_CANCEL = "cancel"
        private const val ACTION_SEND = "send"
        private const val EMPTY_OBJECT = "{}"
        private const val TIMEOUT_MS = 30_000
        private val HTTP_SUCCESS = 200..299

        /** A path segment: everything but unreserved characters percent-encoded, a space as `%20`. */
        fun encode(segment: String): String = URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")

        private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

        private fun JsonObject?.flag(key: String): Boolean = (this?.get(key) as? JsonPrimitive)?.booleanOrNull == true
    }

    private object UrlConnectionHttp : Http {
        override fun request(method: String, url: String, accessToken: String, body: String?): Answer {
            val connection = URL(url).openConnection() as HttpURLConnection
            return try {
                connection.requestMethod = method
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
                if (body != null) {
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val code = connection.responseCode
                val stream = if (code in HTTP_SUCCESS) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val retryAfterMs = connection.getHeaderField("Retry-After")?.trim()?.toLongOrNull()?.times(1000)
                Answer(code = code, body = text, retryAfterMs = retryAfterMs)
            } finally {
                connection.disconnect()
            }
        }
    }
}
