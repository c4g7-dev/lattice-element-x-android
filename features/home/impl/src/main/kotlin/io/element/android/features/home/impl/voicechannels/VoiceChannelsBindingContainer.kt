/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.voicechannels

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.ui.components.channels.VoiceChannelsSource

/** Lattice: the room list's voice channels' source is the space screen's too, one per session. */
@ContributesTo(SessionScope::class)
@BindingContainer
interface VoiceChannelsBindingContainer {
    @Binds
    fun bindVoiceChannelsSource(dataSource: VoiceChannelsDataSource): VoiceChannelsSource
}
