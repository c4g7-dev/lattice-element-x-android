/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.log.logger.LoggerTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import timber.log.Timber
import kotlin.time.Duration

internal val builtInPushLoggerTag = LoggerTag("BuiltInPush", LoggerTag.PushLoggerTag)

/**
 * The state of the subscription to one push server.
 */
sealed interface ServerConnectionState {
    data object Connecting : ServerConnectionState

    /** The server confirmed the subscription to [topics]. */
    data class Connected(val topics: Set<String>) : ServerConnectionState

    /** The subscription ended for the reason [end]; the next attempt is in [retryIn]. */
    data class WaitingToReconnect(val end: ConnectionEnd, val retryIn: Duration) : ServerConnectionState
}

/**
 * Keeps the subscription to [topics] of the push server at [serverUrl] open, until cancelled.
 *
 * @param serverUrl the push server.
 * @param topics the topics to subscribe to, all on [serverUrl].
 * @param subscriber opens the subscriptions.
 * @param reconnectPolicy how long to wait before subscribing again.
 * @param since where the first subscription starts: the newest message received before, or a time.
 * @param onState told of every change of the state of the subscription.
 * @param onMessage given each push once, in order.
 */
class ServerSubscription(
    private val serverUrl: String,
    private val topics: List<String>,
    private val subscriber: NtfySubscriber,
    private val reconnectPolicy: ReconnectPolicy,
    private val since: () -> String?,
    private val onState: (ServerConnectionState) -> Unit,
    private val onMessage: suspend (NtfyEvent.Message) -> Unit,
) {
    // ntfy may send a message again when a subscription resumes from an id it no longer knows.
    private val recentMessageIds = object : LinkedHashMap<String, Unit>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > RECENT_MESSAGE_IDS
    }

    suspend fun run(): Nothing {
        var failures = 0
        while (true) {
            onState(ServerConnectionState.Connecting)
            var isOpen = false
            val end = try {
                subscriber.subscribe(serverUrl, topics, since()).collect { event ->
                    when (event) {
                        is NtfyEvent.Open -> {
                            isOpen = true
                            failures = 0
                            Timber.tag(builtInPushLoggerTag.value).i("Subscribed to ${topics.size} topic(s)")
                            onState(ServerConnectionState.Connected(topics.toSet()))
                        }
                        is NtfyEvent.Message -> onNewMessage(event)
                        NtfyEvent.Keepalive,
                        is NtfyEvent.Other,
                        NtfyEvent.Invalid -> Unit
                    }
                }
                ConnectionEnd.Closed
            } catch (e: CancellationException) {
                throw e
            } catch (e: NtfyHttpException) {
                ConnectionEnd.HttpError(e.code, e.retryAfter)
            } catch (e: Exception) {
                Timber.tag(builtInPushLoggerTag.value).d("Subscription failed: ${e.javaClass.simpleName}")
                ConnectionEnd.NetworkError
            }
            if (!isOpen) failures++
            val retryIn = reconnectPolicy.delayBeforeReconnecting(end, failures)
            Timber.tag(builtInPushLoggerTag.value).i("Subscription ended ($end), subscribing again in $retryIn")
            onState(ServerConnectionState.WaitingToReconnect(end, retryIn))
            delay(retryIn)
        }
    }

    private suspend fun onNewMessage(message: NtfyEvent.Message) {
        if (recentMessageIds.put(message.id, Unit) != null) {
            Timber.tag(builtInPushLoggerTag.value).d("Ignoring a push received before")
            return
        }
        runCatchingExceptions { onMessage(message) }
            .onFailure { Timber.tag(builtInPushLoggerTag.value).e(it, "Failed to handle a push") }
    }

    private companion object {
        const val RECENT_MESSAGE_IDS = 100
    }
}
