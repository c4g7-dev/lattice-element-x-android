/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * Lattice: the HTTP requests to invite services. Not through the homeserver: a link's service can be on any server.
 */
interface InviteHttp {
    /**
     * @return the answer, whatever its status.
     * @throws IOException if the service can't be reached, or doesn't answer in time.
     */
    suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): InviteHttpAnswer
}

data class InviteHttpAnswer(
    val code: Int,
    val body: String,
)

@ContributesBinding(AppScope::class)
class DefaultInviteHttp(
    private val dispatchers: CoroutineDispatchers,
) : InviteHttp {
    override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): InviteHttpAnswer = withContext(dispatchers.io) {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            // A redirect could take the token elsewhere: an answer that isn't the service's is not followed.
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            val stream = if (code in HTTP_SUCCESS) connection.inputStream else connection.errorStream
            InviteHttpAnswer(code = code, body = stream?.use { it.readText() }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.readText(): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            if (output.size() > MAX_ANSWER_BYTES) throw IOException("The answer is too large")
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val TIMEOUT_MS = 20_000
        const val MAX_ANSWER_BYTES = 1 shl 20
        const val BUFFER_BYTES = 8192
        val HTTP_SUCCESS = 200..299
    }
}
