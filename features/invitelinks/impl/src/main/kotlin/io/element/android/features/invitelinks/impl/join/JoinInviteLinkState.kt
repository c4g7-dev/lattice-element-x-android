/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

import io.element.android.features.invitelinks.impl.service.InviteErrorKind
import io.element.android.features.invitelinks.impl.service.InvitePreview

/**
 * @property text what the field holds.
 * @property status how far the field's link or address got.
 * @property preview the space of the invite link, once the service told.
 * @property isAddress whether the field holds a space's `matrix.to` address rather than an invite link.
 * @property foreignHost the host of the invite link, when it isn't the user's homeserver: the user joins through it.
 * @property error why the preview or the join failed, if it did.
 * @property eventSink the screen's events.
 */
data class JoinInviteLinkState(
    val text: String,
    val status: JoinInviteLinkStatus,
    val preview: InvitePreview?,
    val isAddress: Boolean,
    val foreignHost: String?,
    val error: InviteErrorKind?,
    val eventSink: (JoinInviteLinkEvent) -> Unit,
) {
    /** Join is offered for a link with its preview, or an address, also again after a failed join. */
    val canJoin: Boolean = when (status) {
        JoinInviteLinkStatus.Ready -> true
        JoinInviteLinkStatus.Failed -> preview != null || isAddress
        else -> false
    }
}

enum class JoinInviteLinkStatus {
    /** Nothing typed yet. */
    Empty,

    /** What was typed is neither an invite link nor an address; a bare code is not enough. */
    NotALink,

    /** The invite link's service is asked for its preview. */
    Loading,

    /** The preview is there, or the address: Join. */
    Ready,

    /** Redeeming the link, then joining the space. */
    Joining,

    /** The preview, or the join, failed: see the error. */
    Failed,
}
