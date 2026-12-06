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
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.pushproviders.builtin.BuiltInPushMessageHandler
import io.element.android.libraries.pushproviders.builtin.BuiltInPushRegistration
import io.element.android.libraries.pushproviders.builtin.BuiltInPushStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * The state of the built-in push connection.
 */
sealed interface BuiltInPushConnectionState {
    /** Not started, or no session uses the built-in connection. */
    data object Stopped : BuiltInPushConnectionState

    /** The phone has no network. */
    data object WaitingForNetwork : BuiltInPushConnectionState

    /** The subscriptions, by push server. */
    data class Running(val servers: Map<String, ServerConnectionState>) : BuiltInPushConnectionState
}

fun BuiltInPushConnectionState.isConnected(): Boolean {
    return this is BuiltInPushConnectionState.Running && servers.values.all { it is ServerConnectionState.Connected }
}

/**
 * Lattice: the subscriptions to the push servers of the sessions which use the built-in push connection.
 */
interface BuiltInPushConnection {
    val state: StateFlow<BuiltInPushConnectionState>

    /** Keeps the subscriptions open, following the registrations, from now on. Does nothing if already started. */
    fun start()

    /** Subscribes again now, without waiting for the next attempt. */
    fun reconnectNow()

    /** Waits until the server at [serverUrl] confirmed the subscription to [topic]; false if it did not within [timeout]. */
    suspend fun awaitSubscribed(serverUrl: String, topic: String, timeout: Duration): Boolean
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultBuiltInPushConnection(
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
    private val store: BuiltInPushStore,
    private val subscriber: NtfySubscriber,
    private val networkObserver: DefaultNetworkObserver,
    private val messageHandler: BuiltInPushMessageHandler,
) : BuiltInPushConnection {
    private val reconnectPolicy = ReconnectPolicy()
    private val reconnectRequests = MutableStateFlow(0)
    private val mutableState = MutableStateFlow<BuiltInPushConnectionState>(BuiltInPushConnectionState.Stopped)
    override val state: StateFlow<BuiltInPushConnectionState> = mutableState.asStateFlow()

    private var job: Job? = null

    override fun start() {
        synchronized(this) {
            if (job?.isActive == true) return
            job = coroutineScope.launch { keepSubscriptions() }
        }
    }

    override fun reconnectNow() {
        reconnectRequests.update { it + 1 }
    }

    override suspend fun awaitSubscribed(serverUrl: String, topic: String, timeout: Duration): Boolean {
        return withTimeoutOrNull(timeout) {
            state.first { state ->
                val serverState = (state as? BuiltInPushConnectionState.Running)?.servers?.get(serverUrl)
                serverState is ServerConnectionState.Connected && topic in serverState.topics
            }
        } != null
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun keepSubscriptions() {
        store.registrationsFlow
            .map { registrations -> registrations.topicsByServer() }
            .distinctUntilChanged()
            .flatMapLatest { topicsByServer ->
                if (topicsByServer.isEmpty()) {
                    flowOf(Plan(topicsByServer, hasNetwork = false))
                } else {
                    // A new network or a request starts every subscription again, without waiting.
                    combine(networkObserver.defaultNetwork(), reconnectRequests) { network, _ -> Plan(topicsByServer, network != null) }
                }
            }
            .collectLatest { plan ->
                when {
                    plan.topicsByServer.isEmpty() -> mutableState.value = BuiltInPushConnectionState.Stopped
                    !plan.hasNetwork -> mutableState.value = BuiltInPushConnectionState.WaitingForNetwork
                    else -> subscribe(plan.topicsByServer)
                }
            }
    }

    private suspend fun subscribe(topicsByServer: Map<String, List<String>>) = coroutineScope {
        mutableState.value = BuiltInPushConnectionState.Running(topicsByServer.mapValues { ServerConnectionState.Connecting })
        topicsByServer.forEach { (serverUrl, topics) ->
            launch {
                ServerSubscription(
                    serverUrl = serverUrl,
                    topics = topics,
                    subscriber = subscriber,
                    reconnectPolicy = reconnectPolicy,
                    since = { since(serverUrl) },
                    onState = { serverState -> updateServerState(serverUrl, serverState) },
                    onMessage = { message ->
                        messageHandler.handle(serverUrl, message)
                        store.setLastMessageId(serverUrl, message.id)
                    },
                ).run()
            }
        }
    }

    private fun since(serverUrl: String): String? {
        store.getLastMessageId(serverUrl)?.let { return it }
        // Nothing received from this server yet: what was published since the first topic was made.
        return store.registrationsFlow.value
            .filter { it.serverUrl == serverUrl && it.createdAtSeconds > 0 }
            .minOfOrNull { it.createdAtSeconds }
            ?.toString()
    }

    private fun updateServerState(serverUrl: String, serverState: ServerConnectionState) {
        mutableState.update { state ->
            if (state is BuiltInPushConnectionState.Running) {
                state.copy(servers = state.servers + (serverUrl to serverState))
            } else {
                state
            }
        }
    }

    private fun List<BuiltInPushRegistration>.topicsByServer(): Map<String, List<String>> {
        return groupBy(keySelector = { it.serverUrl }, valueTransform = { it.topic })
            .mapValues { (_, topics) -> topics.distinct().sorted() }
    }

    private data class Plan(
        val topicsByServer: Map<String, List<String>>,
        val hasNetwork: Boolean,
    )
}
