/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class ReconnectPolicyTest {
    private val policy = ReconnectPolicy()

    @Test
    fun `after an open subscription ended, subscribe again soon`() {
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.Closed, failures = 0)).isEqualTo(1.seconds)
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.NetworkError, failures = 0)).isEqualTo(1.seconds)
    }

    @Test
    fun `failures back off as the ntfy app does, up to two minutes`() {
        val delays = (1..10).map { policy.delayBeforeReconnecting(ConnectionEnd.NetworkError, failures = it) }
        assertThat(delays).containsExactly(
            5.seconds,
            10.seconds,
            15.seconds,
            20.seconds,
            30.seconds,
            45.seconds,
            60.seconds,
            120.seconds,
            120.seconds,
            120.seconds,
        ).inOrder()
    }

    @Test
    fun `too many requests waits at least five minutes, or as long as the server asks`() {
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.HttpError(429, retryAfter = null), failures = 1)).isEqualTo(5.minutes)
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.HttpError(429, retryAfter = 20.minutes), failures = 1)).isEqualTo(20.minutes)
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.HttpError(429, retryAfter = 1.seconds), failures = 8)).isEqualTo(120.seconds)
    }

    @Test
    fun `a refusal by the server waits ten minutes`() {
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.HttpError(403, retryAfter = null), failures = 1)).isEqualTo(10.minutes)
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.HttpError(401, retryAfter = null), failures = 3)).isEqualTo(10.minutes)
    }

    @Test
    fun `a server error backs off as a network error does, unless the server asks for longer`() {
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.HttpError(502, retryAfter = null), failures = 2)).isEqualTo(10.seconds)
        assertThat(policy.delayBeforeReconnecting(ConnectionEnd.HttpError(503, retryAfter = 3.minutes), failures = 2)).isEqualTo(3.minutes)
    }
}
