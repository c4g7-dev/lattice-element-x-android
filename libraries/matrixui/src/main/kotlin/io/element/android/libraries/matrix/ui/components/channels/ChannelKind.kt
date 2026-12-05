/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components.channels

/** Lattice: what a channel is, for the icon that stands where a room has its avatar. */
enum class ChannelKind {
    /** A room to write in: a `#`. */
    Text,

    /** A room that is its call: a speaker. */
    Voice,
}
