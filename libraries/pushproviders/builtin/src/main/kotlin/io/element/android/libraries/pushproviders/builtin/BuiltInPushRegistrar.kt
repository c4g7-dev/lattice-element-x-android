/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.pushproviders.api.InvalidPushServerException
import io.element.android.libraries.pushproviders.api.PushServer
import io.element.android.libraries.pushproviders.api.PushServerSource
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnectionState
import io.element.android.libraries.pushproviders.builtin.connection.ConnectionEnd
import io.element.android.libraries.pushproviders.builtin.connection.NtfyEvent
import io.element.android.libraries.pushproviders.builtin.connection.NtfyHttpException
import io.element.android.libraries.pushproviders.builtin.connection.NtfySubscriber
import io.element.android.libraries.pushproviders.builtin.connection.ServerConnectionState
import io.element.android.libraries.pushproviders.builtin.connection.builtInPushLoggerTag
import io.element.android.libraries.pushproviders.builtin.service.BuiltInPushServiceStarter
import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolver
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.IOException
import java.net.HttpURLConnection
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

interface BuiltInPushRegistrar {
    /**
     * Subscribes the session with [clientSecret] to a topic of its push server, and registers it as the session's pusher. A
     * session keeps its topic, unless its push server changed.
     *
     * The push server is the one the user picked; else the one the session's homeserver advertises, which is read again
     * each time, so when the app starts; else ntfy.sh. A server the homeserver advertises is checked before a subscription
     * moves to it, and ntfy.sh is used instead if it can't be used, until it is tried again a day later at the earliest.
     * Once there, the subscription stays through outages: it only moves when the homeserver advertises another server, or
     * none, or when the server refuses the subscription.
     */
    suspend fun register(matrixClient: MatrixClient, clientSecret: String): Result<Unit>

    /** Removes the session's pusher from the homeserver, then its subscription. */
    suspend fun unregister(matrixClient: MatrixClient, clientSecret: String): Result<Unit>

    /** Removes the session's subscription. */
    fun cleanup(clientSecret: String)

    /**
     * Returns the address of the push server [input] as it is stored, if it is one with a Matrix push gateway, as ntfy servers
     * have, which lets the phone subscribe without an account; else a failure with [InvalidPushServerException].
     */
    suspend fun checkServer(input: String): Result<String>
}

@ContributesBinding(AppScope::class)
class DefaultBuiltInPushRegistrar(
    private val store: BuiltInPushStore,
    private val connection: BuiltInPushConnection,
    private val serviceStarter: BuiltInPushServiceStarter,
    private val pusherSubscriber: PusherSubscriber,
    private val gatewayResolver: UnifiedPushGatewayResolver,
    private val defaultPushGatewayHttpUrlProvider: DefaultPushGatewayHttpUrlProvider,
    private val systemClock: SystemClock,
    private val serverDiscovery: PushServerDiscovery,
    private val subscriber: NtfySubscriber,
) : BuiltInPushRegistrar {
    override suspend fun register(matrixClient: MatrixClient, clientSecret: String): Result<Unit> {
        val previous = store.getRegistration(clientSecret)
        val serverUrl = findPushServer(matrixClient, clientSecret, previous).url
        if (previous != null && previous.serverUrl != serverUrl) {
            Timber.tag(builtInPushLoggerTag.value).i("Moving to another push server")
            unregisterPusher(matrixClient, previous)
        }
        val registration = previous?.takeIf { it.serverUrl == serverUrl && NtfyTopics.isValidTopic(it.topic) }
            ?: BuiltInPushRegistration(
                clientSecret = clientSecret,
                serverUrl = serverUrl,
                topic = NtfyTopics.newTopic(),
                createdAtSeconds = systemClock.epochMillis() / 1000,
            )
        store.saveRegistration(registration)
        serviceStarter.ensureRunning()
        // ntfy only accepts the pushes of a topic someone subscribed to, so subscribe before the homeserver sends any. If the
        // server is slow, register anyway: the subscription then gets what was published since the topic was made.
        if (!connection.awaitSubscribed(serverUrl, registration.topic, SUBSCRIPTION_TIMEOUT)) {
            Timber.tag(builtInPushLoggerTag.value).w("The push server did not confirm the subscription in time")
        }
        val endpoint = NtfyTopics.endpoint(serverUrl, registration.topic)
        val gateway = resolveGateway(endpoint, previousGateway = registration.gateway)
        return pusherSubscriber.registerPusher(matrixClient, endpoint, gateway)
            .onSuccess {
                // Not saveRegistration(registration.copy(...)): the subscription may have changed meanwhile.
                store.getRegistration(clientSecret)
                    ?.takeIf { it.topic == registration.topic }
                    ?.let { store.saveRegistration(it.copy(endpoint = endpoint, gateway = gateway)) }
            }
    }

    override suspend fun unregister(matrixClient: MatrixClient, clientSecret: String): Result<Unit> {
        val registration = store.getRegistration(clientSecret)
        if (registration == null) {
            Timber.tag(builtInPushLoggerTag.value).w("No subscription for this session")
            return Result.success(Unit)
        }
        return unregisterPusher(matrixClient, registration)
            .onSuccess { cleanup(clientSecret) }
    }

    override fun cleanup(clientSecret: String) {
        store.removeRegistration(clientSecret)
        store.setAdvertisedServer(clientSecret, null)
    }

    override suspend fun checkServer(input: String): Result<String> {
        val serverUrl = NtfyTopics.normalizeServerUrl(input)
            ?: return Result.failure(InvalidPushServerException(isInvalidUrl = true))
        val problem = findProblem(serverUrl)
        if (problem != null) {
            Timber.tag(builtInPushLoggerTag.value).w("The push server can't be used: $problem")
            return Result.failure(InvalidPushServerException(isInvalidUrl = false))
        }
        return Result.success(serverUrl)
    }

    private suspend fun findPushServer(matrixClient: MatrixClient, clientSecret: String, previous: BuiltInPushRegistration?): PushServer {
        val chosenServerUrl = store.getChosenServerUrl()
        // What the homeserver advertises only matters when the user picked no server.
        if (chosenServerUrl == null) refreshAdvertisedServer(matrixClient, clientSecret)
        val advertisedServer = store.getAdvertisedServer(clientSecret)
        // A server which could not be used is tried again, a day later at the earliest.
        val isRetry = chosenServerUrl == null && advertisedServer != null && isDueForRetry(advertisedServer)
        val choice = choosePushServer(chosenServerUrl, if (isRetry) advertisedServer?.copy(lastFailureMillis = null) else advertisedServer)
        if (choice.source != PushServerSource.Homeserver) return choice
        val problem = if (previous?.serverUrl == choice.url && !isRetry) {
            // The subscription is there already: it stays through outages, and only leaves a server which refuses it.
            refusalOf(choice.url)
        } else {
            findProblem(choice.url)
        }
        if (problem == null) {
            if (isRetry) {
                Timber.tag(builtInPushLoggerTag.value).i("The push server of the homeserver can be used again")
                store.setAdvertisedServer(clientSecret, AdvertisedPushServer(choice.url))
            }
            return choice
        }
        Timber.tag(builtInPushLoggerTag.value)
            .w("The push server of the homeserver can't be used ($problem): using the default one, and trying it again in a day")
        store.setAdvertisedServer(clientSecret, AdvertisedPushServer(choice.url, lastFailureMillis = systemClock.epochMillis()))
        return choosePushServer(chosenServerUrl = null, advertisedServer = store.getAdvertisedServer(clientSecret))
    }

    /** Whether [advertisedServer] could not be used, a day ago or longer, or at a time the phone's clock has not reached. */
    private fun isDueForRetry(advertisedServer: AdvertisedPushServer): Boolean {
        val lastFailureMillis = advertisedServer.lastFailureMillis ?: return false
        val elapsedMillis = systemClock.epochMillis() - lastFailureMillis
        return elapsedMillis >= RETRY_INTERVAL.inWholeMilliseconds || elapsedMillis < 0
    }

    /** Reads what the homeserver advertises now; if it can't be read, what it advertised before is kept. */
    private suspend fun refreshAdvertisedServer(matrixClient: MatrixClient, clientSecret: String) {
        serverDiscovery.findAdvertisedServer(matrixClient)
            .onSuccess { serverUrl ->
                if (serverUrl != store.getAdvertisedServer(clientSecret)?.serverUrl) {
                    Timber.tag(builtInPushLoggerTag.value).i(
                        if (serverUrl == null) "The homeserver no longer advertises a push server" else "The homeserver advertises a new push server"
                    )
                    store.setAdvertisedServer(clientSecret, serverUrl?.let { AdvertisedPushServer(it) })
                }
            }
            .onFailure {
                Timber.tag(builtInPushLoggerTag.value).w("Could not read the homeserver's well-known: ${it.javaClass.simpleName}")
            }
    }

    /** Why the subscription to the server at [serverUrl] is refused, as the connection last saw it; null if it is not. */
    private fun refusalOf(serverUrl: String): String? {
        val serverState = (connection.state.value as? BuiltInPushConnectionState.Running)?.servers?.get(serverUrl)
        val end = (serverState as? ServerConnectionState.WaitingToReconnect)?.end as? ConnectionEnd.HttpError ?: return null
        return if (end.code in REFUSED_CODES) "HTTP ${end.code}" else null
    }

    /** Why the server at [serverUrl] can't be used: it has no Matrix gateway, or it doesn't let the phone subscribe; null if it can. */
    private suspend fun findProblem(serverUrl: String): String? {
        return when (gatewayResolver.getGateway(NtfyTopics.endpoint(serverUrl, NtfyTopics.newTopic()))) {
            is UnifiedPushGatewayResolverResult.Success -> trySubscribing(serverUrl)
            is UnifiedPushGatewayResolverResult.Error -> "its Matrix gateway did not answer"
            UnifiedPushGatewayResolverResult.ErrorInvalidUrl,
            UnifiedPushGatewayResolverResult.NoMatrixGateway -> "it has no Matrix gateway"
        }
    }

    /** Subscribes to a new topic for a moment, as the connection will: null if the server lets the phone, else why not. */
    private suspend fun trySubscribing(serverUrl: String): String? = try {
        val open = withTimeoutOrNull(PROBE_TIMEOUT) {
            subscriber.subscribe(serverUrl, listOf(NtfyTopics.newTopic()), since = null).first { it is NtfyEvent.Open }
        }
        if (open == null) "no answer in time" else null
    } catch (e: NtfyHttpException) {
        "it refused the subscription with HTTP ${e.code}"
    } catch (e: IOException) {
        "the subscription failed: ${e.javaClass.simpleName}"
    } catch (e: NoSuchElementException) {
        "it ended the subscription at once: ${e.javaClass.simpleName}"
    }

    private suspend fun unregisterPusher(matrixClient: MatrixClient, registration: BuiltInPushRegistration): Result<Unit> {
        val endpoint = registration.endpoint
        val gateway = registration.gateway
        if (endpoint == null || gateway == null) {
            // The homeserver never accepted this subscription.
            return Result.success(Unit)
        }
        return pusherSubscriber.unregisterPusher(matrixClient, endpoint, gateway)
    }

    /**
     * As the UnifiedPush receiver does, except that an ntfy server is known to be its own gateway when it can't be asked.
     */
    private suspend fun resolveGateway(endpoint: String, previousGateway: String?): String {
        return when (val result = gatewayResolver.getGateway(endpoint)) {
            is UnifiedPushGatewayResolverResult.Success -> result.gateway
            is UnifiedPushGatewayResolverResult.Error -> previousGateway ?: result.gateway
            UnifiedPushGatewayResolverResult.ErrorInvalidUrl,
            UnifiedPushGatewayResolverResult.NoMatrixGateway -> defaultPushGatewayHttpUrlProvider.provide()
        }
    }

    private companion object {
        val SUBSCRIPTION_TIMEOUT = 10.seconds
        val PROBE_TIMEOUT = 10.seconds

        /** How long a server the homeserver advertises, which could not be used, is left alone before it is tried again. */
        val RETRY_INTERVAL = 24.hours

        /** The answers of a server which wants an account, as a private ntfy without anonymous access to `up*` topics. */
        val REFUSED_CODES = setOf(HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN)
    }
}
