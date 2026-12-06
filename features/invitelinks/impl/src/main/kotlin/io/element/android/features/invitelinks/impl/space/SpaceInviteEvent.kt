/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.space

sealed interface SpaceInviteEvent {
    /** Copies the link, or the address where there is no link. */
    data object CopyLink : SpaceInviteEvent

    /** Copies the space's address instead of the link. */
    data object CopyAddress : SpaceInviteEvent

    data object OpenEditor : SpaceInviteEvent

    data object CloseEditor : SpaceInviteEvent

    data class SetExpiry(val expiresInS: Long?) : SpaceInviteEvent

    data class SetMaxUses(val maxUses: Long?) : SpaceInviteEvent

    /** Makes a new link with the editor's choices, which are kept for the next links. */
    data object Generate : SpaceInviteEvent

    data object TurnOn : SpaceInviteEvent

    data class UpdateLocalpart(val text: String) : SpaceInviteEvent

    data object CreateAddress : SpaceInviteEvent

    data object Retry : SpaceInviteEvent
}
