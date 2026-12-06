/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.meta.BuildMeta
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The push server refused the subscription.
 */
class NtfyHttpException(val code: Int, val retryAfter: Duration?) : IOException("HTTP $code")

interface NtfySubscriber {
    /**
     * Subscribes to [topics] of the ntfy server at [serverUrl], from the message [since] (an id or a Unix time) or from now if null.
     *
     * The flow completes when the server ends the stream, and fails with an [IOException], a [NtfyHttpException] if the server
     * refused the subscription, when the connection fails or stays silent for longer than the server's keepalive interval.
     */
    fun subscribe(serverUrl: String, topics: List<String>, since: String?): Flow<NtfyEvent>
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultNtfySubscriber(
    buildMeta: BuildMeta,
) : NtfySubscriber {
    private val parser = NtfyStreamParser()

    // Not the app's shared client: its logging interceptor reads whole bodies, which never end here, and its user agent names
    // the phone's model, which the push server has no need of.
    private val userAgent = "${buildMeta.applicationName}/${buildMeta.versionName}"
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // A little longer than ntfy's keepalive interval (45 seconds by default), as the ntfy app does.
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    override fun subscribe(serverUrl: String, topics: List<String>, since: String?): Flow<NtfyEvent> = callbackFlow {
        val url = buildString {
            append(serverUrl)
            append('/')
            append(topics.joinToString(","))
            append("/json")
            if (since != null) {
                append("?since=")
                append(since)
            }
        }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .build()
        val call = client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!response.isSuccessful) {
                        val retryAfter = response.header("Retry-After")?.toLongOrNull()?.seconds
                        close(NtfyHttpException(response.code, retryAfter))
                        return
                    }
                    try {
                        val source = response.body.source()
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            // Sending fails once the subscription is cancelled; the call is then cancelled too.
                            if (line.isNotBlank() && trySendBlocking(parser.parse(line)).isFailure) return
                        }
                        close()
                    } catch (e: IOException) {
                        close(e)
                    }
                }
            }
        })
        awaitClose { call.cancel() }
    }

    private companion object {
        const val CONNECT_TIMEOUT_SECONDS = 15L
        const val READ_TIMEOUT_SECONDS = 77L
    }
}
