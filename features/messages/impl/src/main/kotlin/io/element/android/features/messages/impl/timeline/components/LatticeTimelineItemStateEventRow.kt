/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.TimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.event.TimelineItemEventContentView
import io.element.android.features.messages.impl.timeline.components.receipt.ReadReceiptViewState
import io.element.android.features.messages.impl.timeline.components.receipt.TimelineItemReadReceiptView
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStateContent
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionState
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * Lattice: a state event in the Lattice layout, as the desktop's "info" lines: the person's small avatar at the end of the
 * avatars' column, then what happened in small secondary text, in the text column. Never part of a group.
 *
 * The parameters are [TimelineItemStateEventRow]'s, which calls it when the layout is chosen.
 */
@Composable
internal fun LatticeTimelineItemStateEventRow(
    event: TimelineItem.Event,
    isLastOutgoingMessage: Boolean,
    timelineRoomInfo: TimelineRoomInfo,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onReadReceiptsClick: (event: TimelineItem.Event) -> Unit,
    timelineProtectionState: TimelineProtectionState,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
                    indication = ripple(),
                    interactionSource = null,
                )
                .onKeyboardContextMenuAction(onLongClick)
                .padding(vertical = 3.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .width(LatticeGutter)
                    // On the first line of the text: its height (20 sp) less the avatar's, halved
                    .padding(top = 2.dp, end = 6.dp),
                contentAlignment = Alignment.TopEnd,
            ) {
                val avatarData = remember(event.senderAvatar) { event.senderAvatar.copy(size = AvatarSize.LatticeTimelineStateSender) }
                Avatar(
                    avatarData = avatarData,
                    avatarType = AvatarType.User,
                    modifier = Modifier.clearAndSetSemantics { hideFromAccessibility() },
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = LatticeContentEnd),
            ) {
                when (val content = event.content) {
                    is TimelineItemStateContent -> Text(
                        text = content.body,
                        style = ElementTheme.typography.fontBodySmRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                    // A call of the old kind: Element's view of it
                    else -> TimelineItemEventContentView(
                        eventId = event.eventId,
                        content = content,
                        onLinkClick = {},
                        onLinkLongClick = {},
                        timelineProtectionState = timelineProtectionState,
                        eventSink = eventSink,
                        onContentClick = null,
                        onGalleryItemClick = {},
                        onLongClick = null,
                    )
                }
            }
        }
        TimelineItemReadReceiptView(
            state = ReadReceiptViewState(
                sendState = event.localSendState,
                isLastOutgoingMessage = isLastOutgoingMessage,
                renderReadReceipts = timelineRoomInfo.renderReadReceipts,
                knownReceipts = event.readReceiptState.receipts,
            ),
            onReadReceiptsClick = { onReadReceiptsClick(event) },
        )
    }
}
