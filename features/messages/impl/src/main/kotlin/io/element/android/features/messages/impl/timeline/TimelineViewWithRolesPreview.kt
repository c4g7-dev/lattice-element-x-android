/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import io.element.android.features.messages.impl.timeline.di.LocalTimelineItemPresenterFactories
import io.element.android.features.messages.impl.timeline.di.aFakeTimelineItemPresenterFactories
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.messages.impl.timeline.protection.aTimelineProtectionState
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.roles.LocalLatticeRoles
import io.element.android.libraries.matrix.ui.roles.aLatticeRolesPreview
import kotlinx.collections.immutable.persistentListOf

/**
 * Lattice: a conversation in a room of a made-up space with roles: the names of Ada (Admin), Bruno (Moderator), Dmitri
 * (Regulars) and Elif (Night owls, a colour too dark for the dark theme, made lighter there) in their roles' colours, and
 * Fiona's, who has no role, in Element's colour for her user id.
 */
@Composable
private fun TimelineViewWithRoles() {
    fun message(userId: String, name: String, body: String, isMine: Boolean = false): TimelineItem.Event {
        val senderId = UserId(userId)
        return aTimelineItemEvent(
            isMine = isMine,
            senderId = senderId,
            senderDisplayName = name,
            content = aTimelineItemTextContent(body = body),
            timelineItemReactions = aTimelineItemReactions(count = 0),
        ).copy(senderAvatar = AvatarData(senderId.value, name, size = AvatarSize.TimelineSender))
    }
    // Newest first, as the timeline holds them.
    val timelineItems = persistentListOf(
        message("@me:example.org", "Me", "See you all there!", isMine = true),
        message("@fiona:example.org", "Fiona", "What did I miss?"),
        message("@elif:example.org", "Elif", "Same, after midnight as usual 🌙"),
        message("@dmitri:example.org", "Dmitri", "Count me in."),
        message("@bruno:example.org", "Bruno", "The voice channel is open tonight 🎧"),
        message("@ada:example.org", "Ada", "Welcome! Roles are live in the space now."),
        aTimelineItemDaySeparator(),
    )
    CompositionLocalProvider(
        LocalTimelineItemPresenterFactories provides aFakeTimelineItemPresenterFactories(),
        LocalLatticeRoles provides aLatticeRolesPreview(),
    ) {
        TimelineView(
            state = aTimelineState(timelineItems = timelineItems),
            timelineProtectionState = aTimelineProtectionState(),
            onUserDataClick = {},
            onLinkClick = {},
            onContentClick = {},
            onMessageLongClick = {},
            onSwipeToReply = {},
            onReactionClick = { _, _ -> },
            onReactionLongClick = { _, _ -> },
            onJoinCallClick = {},
            onMoreReactionsClick = {},
            onReadReceiptClick = {},
            onGalleryItemClick = { _, _ -> },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun TimelineViewWithRolesPreview() = ElementPreview {
    TimelineViewWithRoles()
}
