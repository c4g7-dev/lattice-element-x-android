/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.welcome

import io.element.android.libraries.matrix.api.core.RoomId

/**
 * Lattice: a space's welcome screen, as its `io.lattice.welcome` event describes it (see [LatticeWelcomeParser]), shown
 * the first time someone opens the space after joining it, as on the desktop.
 *
 * @property description the description: trimmed, cut at 300 characters with "…", plain text with its line breaks. Null
 * for none.
 * @property channels the channels to get started in, in order: the first five valid entries, one per room. Read from the
 * event alone, every entry is there; once [withChildLinks] has kept those whose room is a child of the space, only they
 * are, each with the `via` of its link.
 */
data class LatticeWelcome(
    val description: String?,
    val channels: List<LatticeWelcomeChannel>,
) {
    /** Whether there is anything to show: a description or a channel. Without either, no welcome screen is shown. */
    val hasSomethingToShow: Boolean
        get() = description != null || channels.isNotEmpty()

    /**
     * The welcome screen as it is shown: of [channels], those whose room [links] names as a child of the space (see
     * [LatticeWelcomeParser.childLinks]), each with the servers of its link to join it through.
     */
    fun withChildLinks(links: Map<RoomId, List<String>>): LatticeWelcome = copy(
        channels = channels.mapNotNull { channel -> links[channel.roomId]?.let { via -> channel.copy(via = via) } },
    )
}

/**
 * Lattice: a channel of a space's welcome screen.
 *
 * @property roomId the room, a child of the space.
 * @property title what the row says, 1 to 40 characters.
 * @property emoji drawn as text where a channel otherwise has a `#` or a speaker; null for none.
 * @property via the servers to join the room through, from the space's `m.space.child` link to it; empty before
 * [LatticeWelcome.withChildLinks].
 */
data class LatticeWelcomeChannel(
    val roomId: RoomId,
    val title: String,
    val emoji: String?,
    val via: List<String> = emptyList(),
)
