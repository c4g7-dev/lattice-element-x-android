/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.api

import kotlinx.coroutines.flow.Flow

/**
 * Lattice: opens the "Join with an invite link" screen of the session for an invite link tapped in a message.
 */
interface InviteLinkOpener {
    /** The invite links to open, each once. */
    val links: Flow<String>

    /** Opens the Join screen for [link], an invite link that [InviteLinks.isLatticeInviteLink] accepts. */
    fun open(link: String)
}
