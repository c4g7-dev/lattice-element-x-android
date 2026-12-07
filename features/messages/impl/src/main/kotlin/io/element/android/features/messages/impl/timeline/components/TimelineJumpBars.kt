/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * Lattice: the bar along the top of the timeline while unread messages are above what is shown, as in Discord and
 * Lattice's desktop app: "12 new messages since 14:32", which leads to the first of them, and **Mark as read**.
 *
 * @param count the room's unread messages, or 0 when unknown.
 * @param sinceTime when the first of them was sent, as the timeline shows it, if it is loaded.
 * @param onJumpToFirstUnread a tap on the bar: shows the first unread message.
 * @param onMarkAsRead a tap on **Mark as read**.
 * @param modifier the bar's modifier.
 */
@Composable
internal fun UnreadMessagesBar(
    count: Int,
    sinceTime: String?,
    onJumpToFirstUnread: () -> Unit,
    onMarkAsRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val text = when {
        count > 0 && sinceTime != null -> pluralStringResource(R.plurals.screen_room_unread_bar_new_messages_since, count, count, sinceTime)
        count > 0 -> pluralStringResource(R.plurals.screen_room_unread_bar_new_messages, count, count)
        else -> stringResource(R.string.screen_room_unread_bar_unread_messages)
    }
    val hairline = ElementTheme.colors.borderDisabled
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgSubtleTertiary)
            .drawBehind {
                drawLine(hairline, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            }
            .heightIn(min = 40.dp)
            .testTag(TestTags.jumpToUnreadButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClick = onJumpToFirstUnread)
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = CompoundIcons.ArrowUp(),
                contentDescription = null,
                tint = ElementTheme.colors.iconSecondary,
                modifier = Modifier.size(16.dp),
            )
            // On two lines rather than without the time, at a large font size.
            Text(
                text = text,
                style = ElementTheme.typography.fontBodyMdMedium,
                color = ElementTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(CommonStrings.action_mark_as_read),
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onMarkAsRead)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textActionAccent,
            maxLines = 1,
        )
    }
}

/**
 * Lattice: the bar above the composer while the timeline is far back (more than one and a half screens from the newest
 * message, or the newest messages are not loaded), as in Discord and Lattice's desktop app: what is below, and
 * **Jump to present**. A little way up the round button stays.
 */
@Composable
internal fun JumpToPresentBar(
    hasNewMessages: Boolean,
    onJumpToPresent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hairline = ElementTheme.colors.borderDisabled
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgSubtleTertiary)
            .drawBehind {
                drawLine(hairline, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx())
            }
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(
                if (hasNewMessages) R.string.screen_room_jump_bar_new_messages else R.string.screen_room_jump_bar_older_messages
            ),
            modifier = Modifier.weight(1f),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        // The button stays whole when the text gives way.
        Text(
            text = stringResource(R.string.screen_room_jump_bar_jump_to_present),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                // A step above the bar, as on the desktop.
                .background(ElementTheme.colors.bgSubtlePrimary)
                .border(1.dp, hairline, RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onJumpToPresent)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag(TestTags.jumpToBottomButton),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textActionAccent,
            maxLines = 1,
        )
    }
}

/**
 * Lattice: when the first unread message was sent, from the timeline's items, newest first, the read marker at
 * [markerIndex]: the first message after it is the one just before it in the list.
 */
internal fun List<TimelineItem>.firstUnreadSentTime(markerIndex: Int): String? {
    for (index in markerIndex.dec() downTo 0) {
        val item = getOrNull(index) ?: continue
        if (item is TimelineItem.Event) return item.sentTime.takeIf { it.isNotEmpty() }
    }
    return null
}

/**
 * Lattice: whether the timeline is far back: more than one and a half screens from its newest message, counted in
 * the items a screen shows.
 */
internal fun isFarFromPresent(firstVisibleItemIndex: Int, visibleItemCount: Int): Boolean {
    if (visibleItemCount <= 0) return false
    return firstVisibleItemIndex * 2 > visibleItemCount * 3
}

@PreviewsDayNight
@Composable
internal fun UnreadMessagesBarPreview() = ElementPreview {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        UnreadMessagesBar(count = 12, sinceTime = "14:32", onJumpToFirstUnread = {}, onMarkAsRead = {})
        UnreadMessagesBar(count = 1, sinceTime = null, onJumpToFirstUnread = {}, onMarkAsRead = {})
        UnreadMessagesBar(count = 0, sinceTime = null, onJumpToFirstUnread = {}, onMarkAsRead = {})
    }
}

@PreviewsDayNight
@Composable
internal fun JumpToPresentBarPreview() = ElementPreview {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        JumpToPresentBar(hasNewMessages = false, onJumpToPresent = {})
        JumpToPresentBar(hasNewMessages = true, onJumpToPresent = {})
    }
}
