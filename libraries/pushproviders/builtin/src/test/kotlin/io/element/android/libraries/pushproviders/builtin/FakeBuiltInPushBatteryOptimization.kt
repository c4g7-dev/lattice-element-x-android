/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

class FakeBuiltInPushBatteryOptimization(
    var isIgnoringBatteryOptimizationsResult: Boolean = false,
    private val requestResult: () -> Boolean = { true },
) : BuiltInPushBatteryOptimization {
    override fun isIgnoringBatteryOptimizations() = isIgnoringBatteryOptimizationsResult

    override fun requestIgnoringBatteryOptimizations() = requestResult()
}
