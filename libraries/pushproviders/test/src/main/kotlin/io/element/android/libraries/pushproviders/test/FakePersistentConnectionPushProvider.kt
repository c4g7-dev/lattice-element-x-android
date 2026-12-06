/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.test

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.pushproviders.api.Config
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.api.PersistentConnectionPushProvider
import io.element.android.tests.testutils.lambda.lambdaError

class FakePersistentConnectionPushProvider(
    override val index: Int = 2,
    override val name: String = "Lattice",
    override val defaultServerUrl: String = "https://ntfy.sh",
    private val distributor: Distributor = Distributor("io.lattice.builtin", "Built-in connection via ntfy.sh"),
    var currentServerUrl: String = defaultServerUrl,
    var isIgnoringBatteryOptimizationsResult: Boolean = false,
    private val setServerUrlResult: (MatrixClient, String?) -> Result<Unit> = { _, _ -> lambdaError() },
    private val requestIgnoringBatteryOptimizationsResult: () -> Boolean = { lambdaError() },
    private val openConnectionNotificationSettingsLambda: () -> Unit = { lambdaError() },
) : PersistentConnectionPushProvider {
    override val supportMultipleDistributors = false

    override fun getDistributors(): List<Distributor> = listOf(distributor)

    override suspend fun registerWith(matrixClient: MatrixClient, distributor: Distributor): Result<Unit> = Result.success(Unit)

    override suspend fun getCurrentDistributorValue(sessionId: SessionId): String = distributor.value

    override suspend fun getCurrentDistributor(sessionId: SessionId): Distributor = distributor

    override suspend fun unregister(matrixClient: MatrixClient): Result<Unit> = Result.success(Unit)

    override suspend fun onSessionDeleted(sessionId: SessionId) = Unit

    override suspend fun getPushConfig(sessionId: SessionId): Config? = null

    override fun canRotateToken(): Boolean = false

    override fun getServerUrl(): String = currentServerUrl

    override suspend fun setServerUrl(matrixClient: MatrixClient, serverUrl: String?): Result<Unit> {
        return setServerUrlResult(matrixClient, serverUrl)
            .onSuccess { currentServerUrl = serverUrl ?: defaultServerUrl }
    }

    override fun isIgnoringBatteryOptimizations(): Boolean = isIgnoringBatteryOptimizationsResult

    override fun requestIgnoringBatteryOptimizations(): Boolean = requestIgnoringBatteryOptimizationsResult()

    override fun openConnectionNotificationSettings() = openConnectionNotificationSettingsLambda()
}
