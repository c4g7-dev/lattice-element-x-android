/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.tests.testutils.lambda.lambdaError

class FakeBuiltInPushRegistrar(
    private val registerResult: (MatrixClient, String) -> Result<Unit> = { _, _ -> lambdaError() },
    private val unregisterResult: (MatrixClient, String) -> Result<Unit> = { _, _ -> lambdaError() },
    private val cleanupLambda: (String) -> Unit = { lambdaError() },
    private val checkServerResult: (String) -> Result<String> = { lambdaError() },
) : BuiltInPushRegistrar {
    override suspend fun register(matrixClient: MatrixClient, clientSecret: String) = registerResult(matrixClient, clientSecret)

    override suspend fun unregister(matrixClient: MatrixClient, clientSecret: String) = unregisterResult(matrixClient, clientSecret)

    override fun cleanup(clientSecret: String) = cleanupLambda(clientSecret)

    override suspend fun checkServer(input: String) = checkServerResult(input)
}
