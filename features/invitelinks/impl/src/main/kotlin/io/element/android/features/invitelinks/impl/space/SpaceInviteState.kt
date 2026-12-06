/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.space

import androidx.compose.runtime.Immutable
import io.element.android.features.invitelinks.impl.links.InviteLinkSettings
import io.element.android.features.invitelinks.impl.links.InviteRemainingTime
import io.element.android.features.invitelinks.impl.service.InviteErrorKind

/**
 * @property spaceName the space's name, or null if it has none.
 * @property canInviteByName whether the user may invite people by name, in Element's invite screen.
 * @property mode what the screen shows.
 * @property isLinkCopied whether the main Copy button shows "Copied", for 2 seconds after a copy.
 * @property isAddressCopied whether "Copy the space's address instead" shows that it copied, for 2 seconds.
 * @property eventSink the screen's events.
 */
data class SpaceInviteState(
    val spaceName: String?,
    val canInviteByName: Boolean,
    val mode: SpaceInviteMode,
    val isLinkCopied: Boolean,
    val isAddressCopied: Boolean,
    val eventSink: (SpaceInviteEvent) -> Unit,
)

/** What the screen shows, which depends on the space and its server, as in the spec. */
@Immutable
sealed interface SpaceInviteMode {
    data object Loading : SpaceInviteMode

    /**
     * The invite link of Lattice Server's invite service.
     *
     * @property url the link.
     * @property remainingTime how long the link has left, or null if it never expires.
     * @property settings what the link was made with.
     * @property addressLink the space's address, when it is public and has one, to copy instead.
     * @property editor the choices of "Edit invite link" while it is open, else null.
     * @property isBusy whether a new link is being made.
     * @property error why the last action failed, if it did.
     */
    data class Link(
        val url: String,
        val remainingTime: InviteRemainingTime?,
        val settings: InviteLinkSettings,
        val addressLink: String?,
        val editor: InviteLinkSettings?,
        val isBusy: Boolean,
        val error: InviteErrorKind?,
    ) : SpaceInviteMode

    /** The service is there, but its helper account isn't in the space, and the user may invite it. */
    data class TurnOn(
        val isWorking: Boolean,
        val error: InviteErrorKind?,
    ) : SpaceInviteMode

    /** The service is there, but its helper account isn't in the space, and the user may not invite it. */
    data object AskAdmin : SpaceInviteMode

    /** No service, and the space is public: its address, which never expires. */
    data class Address(val addressLink: String) : SpaceInviteMode

    /**
     * No service, and the space is public, but it has no address yet.
     *
     * @property canCreate whether the user may give the space an address.
     * @property localpart the address's local part, as typed.
     * @property serverName the user's server, the address's domain.
     * @property isWorking whether the address is being made.
     * @property error why making it failed, if it did.
     */
    data class CreateAddress(
        val canCreate: Boolean,
        val localpart: String,
        val serverName: String,
        val isWorking: Boolean,
        val error: InviteErrorKind?,
    ) : SpaceInviteMode

    /** No service, and the space isn't public: people can still be invited by name. */
    data object Private : SpaceInviteMode

    /** The link couldn't be made or shown. */
    data class Failed(val error: InviteErrorKind) : SpaceInviteMode
}
