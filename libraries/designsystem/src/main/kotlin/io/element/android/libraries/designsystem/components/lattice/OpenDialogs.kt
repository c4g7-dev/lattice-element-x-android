/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.lattice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lattice: whether one of the dialogs that count is open, so that a dialog that opens by itself, as a space's welcome
 * screen does, waits rather than opening over it. A dialog counts while it calls [Track]: the update's card and What's
 * new, and on a space's screen its menu, its description and its confirmations.
 */
object OpenDialogs {
    private val count = AtomicInteger(0)

    /** Whether a dialog that counts is open now. */
    val isAnyOpen: Boolean
        get() = count.get() > 0

    /** Counts the caller as an open dialog for as long as it is in the composition. */
    @Composable
    fun Track() {
        DisposableEffect(Unit) {
            count.incrementAndGet()
            onDispose { count.decrementAndGet() }
        }
    }
}
