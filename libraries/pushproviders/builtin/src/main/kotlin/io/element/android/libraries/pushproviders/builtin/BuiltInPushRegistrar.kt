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
import io.element.android.libraries.pushproviders.api.PusherSubscriber
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.connection.builtInPushLoggerTag
import io.element.android.libraries.pushproviders.builtin.service.BuiltInPushServiceStarter
import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolver
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import io.element.android.services.toolbox.api.systemclock.SystemClock
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

interface BuiltInPushRegistrar {
    /**
     * Subscribes the session with [clientSecret] to a topic of the current push server, and registers it as the session's
     * pusher. A session keeps its topic, unless the push server changed.
     */
    suspend fun register(matrixClient: MatrixClient, clientSecret: String): Result<Unit>

    /** Removes the session's pusher from the homeserver, then its subscription. */
    suspend fun unregister(matrixClient: MatrixClient, clientSecret: String): Result<Unit>

    /** Removes the session's subscription. */
    fun cleanup(clientSecret: String)

    /**
     * Returns the address of the push server [input] as it is stored, if it is one with a Matrix push gateway, as ntfy servers
     * have; else a failure with [InvalidPushServerException].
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
) : BuiltInPushRegistrar {
    override suspend fun register(matrixClient: MatrixClient, clientSecret: String): Result<Unit> {
        val serverUrl = store.getServerUrl()
        val previous = store.getRegistration(clientSecret)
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
    }

    override suspend fun checkServer(input: String): Result<String> {
        val serverUrl = NtfyTopics.normalizeServerUrl(input)
            ?: return Result.failure(InvalidPushServerException(isInvalidUrl = true))
        return when (gatewayResolver.getGateway(NtfyTopics.endpoint(serverUrl, NtfyTopics.newTopic()))) {
            is UnifiedPushGatewayResolverResult.Success -> Result.success(serverUrl)
            else -> Result.failure(InvalidPushServerException(isInvalidUrl = false))
        }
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
    }
}
