/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.welcome

import io.element.android.libraries.matrix.api.core.RoomId

/**
 * Lattice: which spaces' welcome screens the user has seen, kept in the account data `io.lattice.welcome_seen` (see
 * [io.element.android.libraries.matrix.api.welcome.LatticeWelcomeSeenContent]), so that each is shown once per account.
 */
interface LatticeWelcomeSeen {
    /**
     * On the first start of the session on this device with welcome screens: once its first sync is done, marks every
     * space joined then as seen, without showing anything. Afterwards it does nothing.
     */
    suspend fun markJoinedSpacesOnFirstStart()

    /**
     * Whether [spaceId]'s welcome screen is to be shown when the space is opened: not before the spaces already joined
     * were marked on the first start, and not once it was seen, on any device.
     */
    suspend fun shouldShow(spaceId: RoomId): Boolean

    /** Marks [spaceId]'s welcome screen as seen, keeping every other key of the account data. */
    suspend fun markSeen(spaceId: RoomId)
}
