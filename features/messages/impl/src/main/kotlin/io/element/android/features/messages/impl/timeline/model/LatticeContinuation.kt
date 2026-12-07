/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model

import androidx.compose.runtime.Immutable

/**
 * Lattice: how a message follows the one shown before it, in the Lattice layout: whether it starts a group of its own,
 * with its sender's avatar, name and time, or goes on under the previous one without them. Decided by the desktop's
 * rules (see `latticeContinuationOf`); Element's bubbles keep their own grouping, [TimelineItem.Event.groupPosition].
 */
@Immutable
enum class LatticeContinuation {
    /** The message starts a group. */
    StartsGroup,

    /** The message goes on under the previous one. */
    Continues,

    /**
     * As [Continues], unless thread summaries are shown: one of the two messages is the root of a thread, and its summary
     * would sit between them.
     */
    ContinuesUnlessThreadSummaries;

    /**
     * Whether the message starts a group, its sender's avatar, name and time shown above it.
     *
     * @param showsThreadSummaries whether the timeline shows the summaries of threads under their roots.
     */
    fun startsGroup(showsThreadSummaries: Boolean): Boolean = when (this) {
        StartsGroup -> true
        Continues -> false
        ContinuesUnlessThreadSummaries -> showsThreadSummaries
    }
}
