/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import kotlinx.coroutines.flow.Flow

/**
 * Each subscription takes the next of [subscriptions]; the last one is repeated.
 */
class FakeNtfySubscriber(
    private val subscriptions: List<() -> Flow<NtfyEvent>>,
) : NtfySubscriber {
    data class Subscription(val serverUrl: String, val topics: List<String>, val since: String?)

    val subscribed = mutableListOf<Subscription>()

    override fun subscribe(serverUrl: String, topics: List<String>, since: String?): Flow<NtfyEvent> {
        val subscription = Subscription(serverUrl, topics, since)
        val index = subscribed.size.coerceAtMost(subscriptions.lastIndex)
        subscribed += subscription
        return subscriptions[index]()
    }
}
