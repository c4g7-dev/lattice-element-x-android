/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

sealed interface SpaceRailEvent {
    /** Show the channels of Home or of a space. */
    data class Select(val selection: RailSelection) : SpaceRailEvent

    /** Fold or unfold a category of the selection's channels. */
    data class ToggleCategory(val category: ChannelCategory) : SpaceRailEvent
}
