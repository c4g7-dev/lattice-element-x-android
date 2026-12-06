/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.welcome

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.welcome.LatticeWelcome

/** Lattice: a space's welcome screen, as on the desktop (see [io.element.android.libraries.matrix.api.welcome.LatticeWelcomeParser]). */
fun interface LatticeWelcomeSource {
    /**
     * What [spaceId]'s welcome screen shows now, as the homeserver has it: only the channels whose room is a child of the
     * space, each with the `via` to join it through. Null where the space has no welcome screen, or one with nothing to
     * show; a failure where the homeserver could not be asked.
     */
    suspend fun welcome(spaceId: RoomId): Result<LatticeWelcome?>
}
