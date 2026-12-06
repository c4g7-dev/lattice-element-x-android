/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import io.element.android.features.messages.impl.timeline.calls.CallHistory
import io.element.android.features.messages.impl.timeline.calls.CallNotificationInfo
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.timeline.item.event.EventType

// State of the call, for now only isDeclined but in the future could be missed, active.
sealed interface RtcNotificationState {
    /** Call is currently active. **/
    data class Active(
        val joinedMemberIds: List<UserId>,
        val isJoined: Boolean,
        val callStartTsMillis: Long?,
        val callIntent: CallIntent,
        /** Lattice: whether the user declined it while it still runs, so that it no longer rings for them. */
        val isDeclinedByMe: Boolean = false,
    ) : RtcNotificationState

    /** Some users have declined, byMe indicates if the current user is one of them. */
    data class Declined(val byMe: Boolean) : RtcNotificationState, Tombstoned

    object Started : RtcNotificationState, Tombstoned

    /**
     * Tag for Tombstoned/Past calls.
     */
    interface Tombstoned
}

data class TimelineItemRtcNotificationContent(
    val callIntent: CallIntent,
    val state: RtcNotificationState,
    /** Lattice: what the notification's event says of itself (whether it rings, the membership it points at). */
    val info: CallNotificationInfo? = null,
    /** Lattice: what the room's loaded history tells of the call: who was in it and when it ended. */
    val history: CallHistory? = null,
) : TimelineItemEventContent {
    override val type: String = EventType.RTC_NOTIFICATION
}
