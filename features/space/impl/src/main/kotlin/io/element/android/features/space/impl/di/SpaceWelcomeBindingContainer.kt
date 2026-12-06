/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import io.element.android.features.space.impl.welcome.SpaceWelcomePresenter
import io.element.android.features.space.impl.welcome.SpaceWelcomeState
import io.element.android.libraries.architecture.Presenter

/** Lattice: a space's welcome screen, part of the space's screen. */
@ContributesTo(SpaceFlowScope::class)
@BindingContainer
interface SpaceWelcomeBindingContainer {
    @Binds
    fun bindSpaceWelcomePresenter(presenter: SpaceWelcomePresenter): Presenter<SpaceWelcomeState>
}
