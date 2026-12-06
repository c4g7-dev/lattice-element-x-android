/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.pushproviders.api.Config
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.PersistentConnectionPushProvider
import io.element.android.libraries.pushproviders.api.PushServer
import io.element.android.libraries.pushproviders.builtin.service.BuiltInPushService
import io.element.android.libraries.pushproviders.builtin.service.connectionChannelSettingsIntent
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.services.toolbox.api.strings.StringProvider

/**
 * Lattice: notifications through a connection the app keeps itself to an ntfy server: the one the user chose, else the one
 * the homeserver advertises, else ntfy.sh. It needs no distributor app and no Google services, so it is chosen when no
 * UnifiedPush distributor is installed.
 */
@ContributesIntoSet(AppScope::class)
class BuiltInPushProvider(
    @ApplicationContext private val context: Context,
    private val store: BuiltInPushStore,
    private val registrar: BuiltInPushRegistrar,
    private val pushClientSecret: PushClientSecret,
    private val batteryOptimization: BuiltInPushBatteryOptimization,
    private val stringProvider: StringProvider,
) : PersistentConnectionPushProvider {
    override val index = BuiltInPushConfig.INDEX
    override val name = BuiltInPushConfig.NAME
    override val supportMultipleDistributors = false
    override val defaultServerUrl = BuiltInPushConfig.DEFAULT_SERVER_URL

    override fun getDistributors(): List<Distributor> = listOf(distributor())

    override suspend fun registerWith(matrixClient: MatrixClient, distributor: Distributor): Result<Unit> {
        val clientSecret = pushClientSecret.getSecretForUser(matrixClient.sessionId)
        return registrar.register(matrixClient, clientSecret)
            .onSuccess {
                store.setDistributorValue(matrixClient.sessionId, distributor.value)
            }
    }

    override suspend fun getCurrentDistributorValue(sessionId: SessionId): String? {
        return store.getDistributorValue(sessionId)
    }

    override suspend fun getCurrentDistributor(sessionId: SessionId): Distributor? {
        val distributorValue = store.getDistributorValue(sessionId)
        return getDistributors().find { it.value == distributorValue }
    }

    override suspend fun unregister(matrixClient: MatrixClient): Result<Unit> {
        val clientSecret = pushClientSecret.getSecretForUser(matrixClient.sessionId)
        return registrar.unregister(matrixClient, clientSecret)
            .onSuccess {
                store.setDistributorValue(matrixClient.sessionId, null)
            }
    }

    override suspend fun onSessionDeleted(sessionId: SessionId) {
        val clientSecret = pushClientSecret.getSecretForUser(sessionId)
        registrar.cleanup(clientSecret)
        store.setDistributorValue(sessionId, null)
    }

    override suspend fun getPushConfig(sessionId: SessionId): Config? {
        val clientSecret = pushClientSecret.getSecretForUser(sessionId)
        val registration = store.getRegistration(clientSecret) ?: return null
        return Config(
            url = registration.gateway ?: return null,
            pushKey = registration.endpoint ?: return null,
        )
    }

    override fun canRotateToken(): Boolean = false

    override suspend fun getServer(sessionId: SessionId): PushServer {
        val clientSecret = pushClientSecret.getSecretForUser(sessionId)
        return choosePushServer(store.getChosenServerUrl(), store.getAdvertisedServer(clientSecret))
    }

    override suspend fun setServerUrl(matrixClient: MatrixClient, serverUrl: String?): Result<Unit> {
        if (serverUrl.isNullOrBlank()) {
            store.setChosenServerUrl(null)
            // The user asks for the automatic choice: the homeserver's server is checked again, even if it failed before.
            val clientSecret = pushClientSecret.getSecretForUser(matrixClient.sessionId)
            store.getAdvertisedServer(clientSecret)?.let { store.setAdvertisedServer(clientSecret, it.copy(lastFailureMillis = null)) }
        } else {
            val newServerUrl = registrar.checkServer(serverUrl).getOrElse { return Result.failure(it) }
            if (newServerUrl == store.getChosenServerUrl()) return Result.success(Unit)
            store.setChosenServerUrl(newServerUrl)
        }
        return registerWith(matrixClient, distributor())
    }

    override fun isIgnoringBatteryOptimizations(): Boolean = batteryOptimization.isIgnoringBatteryOptimizations()

    override fun requestIgnoringBatteryOptimizations(): Boolean = batteryOptimization.requestIgnoringBatteryOptimizations()

    override fun openConnectionNotificationSettings() {
        runCatchingExceptions {
            // The channel must exist for its settings to open.
            BuiltInPushService.createNotificationChannel(context)
            connectionChannelSettingsIntent(context)?.let { context.startActivity(it) }
        }
    }

    // Without the server: it depends on the session, and the settings show it below the distributor.
    private fun distributor() = Distributor(
        value = BuiltInPushConfig.DISTRIBUTOR_VALUE,
        name = stringProvider.getString(R.string.lattice_builtin_push_distributor_name),
    )
}
