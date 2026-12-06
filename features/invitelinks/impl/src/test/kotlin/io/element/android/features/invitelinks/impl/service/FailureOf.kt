/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

/** The exception [block] throws; fails the test if it throws none. */
suspend fun failureOf(block: suspend () -> Unit): Exception {
    try {
        block()
    } catch (e: Exception) {
        return e
    }
    throw AssertionError("No exception was thrown")
}
