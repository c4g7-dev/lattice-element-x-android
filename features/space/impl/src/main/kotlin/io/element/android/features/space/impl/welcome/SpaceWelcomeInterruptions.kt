/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.welcome

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.designsystem.components.lattice.OpenDialogs
import io.element.android.services.appnavstate.api.AppForegroundStateService

/** Lattice: what keeps a space's welcome screen from opening by itself. It is then shown the next time the space is opened. */
fun interface SpaceWelcomeInterruptions {
    /** Whether a call is ringing, or a dialog is open (see [OpenDialogs]). */
    fun isInterrupted(): Boolean
}

@ContributesBinding(AppScope::class)
class DefaultSpaceWelcomeInterruptions(
    private val appForegroundStateService: AppForegroundStateService,
) : SpaceWelcomeInterruptions {
    override fun isInterrupted(): Boolean = appForegroundStateService.hasRingingCall.value || OpenDialogs.isAnyOpen
}
