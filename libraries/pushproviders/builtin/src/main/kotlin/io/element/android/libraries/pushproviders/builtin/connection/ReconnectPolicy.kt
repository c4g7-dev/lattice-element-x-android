/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Why a subscription to the push server ended.
 */
sealed interface ConnectionEnd {
    /** The server closed the stream normally, for instance when it restarted. */
    data object Closed : ConnectionEnd

    /** The connection failed or went silent, for instance when the network changed. */
    data object NetworkError : ConnectionEnd

    /** The server answered the subscription with an HTTP error. */
    data class HttpError(val code: Int, val retryAfter: Duration?) : ConnectionEnd
}

/**
 * How long to wait before subscribing again. The delays are those of the ntfy app, which keeps such a connection on millions of
 * phones: short at first, then at most two minutes, so a short outage is quickly over and a long one costs little battery.
 */
class ReconnectPolicy {
    /**
     * @param end why the last subscription ended.
     * @param failures how many subscriptions in a row failed before they were open, this one included; 0 when this one was open.
     */
    fun delayBeforeReconnecting(end: ConnectionEnd, failures: Int): Duration {
        val backoff = if (failures <= 0) {
            AFTER_OPEN_CONNECTION
        } else {
            DELAYS[(failures - 1).coerceAtMost(DELAYS.lastIndex)]
        }
        return when (end) {
            ConnectionEnd.Closed,
            ConnectionEnd.NetworkError -> backoff
            is ConnectionEnd.HttpError -> when (end.code) {
                HTTP_TOO_MANY_REQUESTS -> maxOf(backoff, end.retryAfter ?: TOO_MANY_REQUESTS_DELAY)
                // The server's rules, such as a login it requires: asking again soon won't help.
                in 400..499 -> maxOf(backoff, REFUSED_DELAY)
                else -> maxOf(backoff, end.retryAfter ?: Duration.ZERO)
            }
        }
    }

    companion object {
        private const val HTTP_TOO_MANY_REQUESTS = 429

        /** After an open subscription ended, which is not a failure of the server: soon, but not in a busy loop. */
        val AFTER_OPEN_CONNECTION = 1.seconds
        val DELAYS = listOf(5.seconds, 10.seconds, 15.seconds, 20.seconds, 30.seconds, 45.seconds, 60.seconds, 120.seconds)
        val TOO_MANY_REQUESTS_DELAY = 5.minutes
        val REFUSED_DELAY = 10.minutes
    }
}
