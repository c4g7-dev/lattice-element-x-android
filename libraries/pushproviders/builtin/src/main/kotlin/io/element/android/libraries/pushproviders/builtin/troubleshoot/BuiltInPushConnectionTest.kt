/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.troubleshoot

import dev.zacsweers.metro.ContributesIntoSet
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.pushproviders.builtin.BuiltInPushConfig
import io.element.android.libraries.pushproviders.builtin.BuiltInPushStore
import io.element.android.libraries.pushproviders.builtin.R
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnection
import io.element.android.libraries.pushproviders.builtin.connection.BuiltInPushConnectionState
import io.element.android.libraries.pushproviders.builtin.connection.ConnectionEnd
import io.element.android.libraries.pushproviders.builtin.connection.ServerConnectionState
import io.element.android.libraries.pushproviders.builtin.service.BuiltInPushServiceStarter
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootNavigator
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTest
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTestDelegate
import io.element.android.libraries.troubleshoot.api.test.NotificationTroubleshootTestState
import io.element.android.libraries.troubleshoot.api.test.TestFilterData
import io.element.android.services.toolbox.api.strings.StringProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Lattice: checks that the built-in push connection of the session is open.
 */
@ContributesIntoSet(SessionScope::class)
class BuiltInPushConnectionTest(
    private val matrixClient: MatrixClient,
    private val pushService: PushService,
    private val pushClientSecret: PushClientSecret,
    private val store: BuiltInPushStore,
    private val connection: BuiltInPushConnection,
    private val serviceStarter: BuiltInPushServiceStarter,
    private val stringProvider: StringProvider,
) : NotificationTroubleshootTest {
    override val order = 400
    private val delegate = NotificationTroubleshootTestDelegate(
        defaultName = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_title),
        defaultDescription = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_description),
        visibleWhenIdle = false,
        fakeDelay = NotificationTroubleshootTestDelegate.SHORT_DELAY,
    )
    override val state: StateFlow<NotificationTroubleshootTestState> = delegate.state

    override fun isRelevant(data: TestFilterData): Boolean {
        return data.currentPushProviderName == BuiltInPushConfig.NAME
    }

    override suspend fun run(coroutineScope: CoroutineScope) {
        delegate.start()
        val clientSecret = pushClientSecret.getSecretForUser(matrixClient.sessionId)
        val registration = store.getRegistration(clientSecret)
        if (registration == null) {
            delegate.updateState(
                description = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_not_subscribed),
                status = NotificationTroubleshootTestState.Status.Failure(hasQuickFix = true),
            )
            return
        }
        serviceStarter.ensureRunning()
        val isSubscribed = connection.awaitSubscribed(registration.serverUrl, registration.topic, TIMEOUT)
        val host = registration.serverUrl.toHttpUrlOrNull()?.host ?: registration.serverUrl
        if (isSubscribed) {
            delegate.updateState(
                description = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_success, host),
                status = NotificationTroubleshootTestState.Status.Success,
            )
        } else {
            delegate.updateState(
                description = failureDescription(connection.state.value, registration.serverUrl, host),
                status = NotificationTroubleshootTestState.Status.Failure(
                    hasQuickFix = true,
                    quickFixButtonString = stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_quick_fix),
                ),
            )
        }
    }

    private fun failureDescription(state: BuiltInPushConnectionState, serverUrl: String, host: String): String {
        if (state is BuiltInPushConnectionState.WaitingForNetwork) {
            return stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_no_network)
        }
        val serverState = (state as? BuiltInPushConnectionState.Running)?.servers?.get(serverUrl)
        val end = (serverState as? ServerConnectionState.WaitingToReconnect)?.end
        return if (end is ConnectionEnd.HttpError) {
            stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_refused, host, end.code)
        } else {
            stringProvider.getString(R.string.lattice_troubleshoot_builtin_push_connection_failure, host)
        }
    }

    override suspend fun reset() = delegate.reset()

    override suspend fun quickFix(
        coroutineScope: CoroutineScope,
        navigator: NotificationTroubleshootNavigator,
    ) {
        val clientSecret = pushClientSecret.getSecretForUser(matrixClient.sessionId)
        if (store.getRegistration(clientSecret) == null) {
            pushService.ensurePusherIsRegistered(matrixClient)
        } else {
            connection.reconnectNow()
        }
        run(coroutineScope)
    }

    private companion object {
        val TIMEOUT = 10.seconds
    }
}
