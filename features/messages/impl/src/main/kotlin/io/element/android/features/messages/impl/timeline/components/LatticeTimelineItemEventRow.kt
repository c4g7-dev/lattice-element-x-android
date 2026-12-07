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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.linkpreview.TimelineItemLinkPreviewsView
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.TimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.event.LocalMediaUpload
import io.element.android.features.messages.impl.timeline.components.event.MediaUploadOverlayState
import io.element.android.features.messages.impl.timeline.components.event.toMediaUpload
import io.element.android.features.messages.impl.timeline.components.receipt.ReadReceiptViewState
import io.element.android.features.messages.impl.timeline.components.receipt.TimelineItemReadReceiptView
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemSelectionData
import io.element.android.features.messages.impl.timeline.model.TimelineItemThreadInfo
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAudioContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLocationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemPollContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVideoContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVoiceContent
import io.element.android.features.messages.impl.timeline.model.event.isEdited
import io.element.android.features.messages.impl.timeline.model.event.isRedacted
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionState
import io.element.android.features.messages.impl.timeline.protection.mustBeProtected
import io.element.android.libraries.designsystem.colors.AvatarColorsProvider
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.swipe.rememberSwipeableActionsState
import io.element.android.libraries.designsystem.text.toPx
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.toThreadId
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.mediaSources
import io.element.android.libraries.matrix.api.timeline.item.event.toMatrixUser
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.media.contentvalidation.collectOverallState
import io.element.android.libraries.matrix.ui.media.contentvalidation.rememberEventContentValidationState
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToView
import io.element.android.libraries.matrix.ui.messages.reply.content
import io.element.android.libraries.matrix.ui.messages.reply.eventId
import io.element.android.libraries.matrix.ui.messages.sender.SenderName
import io.element.android.libraries.matrix.ui.messages.sender.SenderNameMode
import io.element.android.libraries.matrix.ui.roles.latticeRoleColorOf
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayout
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayoutData
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.libraries.ui.utils.a11y.isTalkbackActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Lattice: the Lattice layout, the desktop's (Discord's) on a phone. Everyone's messages are on the left: a group of
 * messages of one person starts with their avatar, then their name in the colour of their role and the time on one line,
 * the text under it from edge to edge, without a bubble; the following messages of the group are only their text. The
 * groups are the desktop's ([TimelineItem.Event.latticeContinuation]).
 *
 * Measures, as the desktop's room timeline (72 px gutter, 40 px avatar at 16 px) with a phone's narrower gap: a 40 dp
 * avatar 16 dp from the edge, the text 68 dp from it and 16 dp from the other edge.
 */

/** From the start edge to the avatar. */
internal val LatticeAvatarStart = 16.dp

/** From the start edge to the text: the avatar and the gap after it. */
internal val LatticeGutter = LatticeAvatarStart + AvatarSize.LatticeTimelineSender.dp + 12.dp

/** From the text to the end edge. */
internal val LatticeContentEnd = 16.dp

/** Pictures and videos, at most: about the width of a phone's text column. */
private val LatticeMediaMaxWidth = 360.dp

/** Voice messages, files and polls, on a card as the desktop's: at most. */
private val LatticeCardMaxWidth = 320.dp

/** The corners of pictures, as the desktop's. */
private val LatticeMediaShape = RoundedCornerShape(8.dp)

/** The corners of a card, as the link cards'. */
private val LatticeCardShape = RoundedCornerShape(8.dp)

/** Above a group, as the desktop's 16 px; a message of a group follows the previous one with only its own padding. */
internal val LatticeGroupSpacing = 14.dp

/** Above and under each message, as the desktop's line padding, a little more for a finger. */
private val LatticeMessagePadding = 2.dp

/**
 * A message in the Lattice layout. The parameters are [TimelineItemEventRow]'s, which calls it when the layout is chosen.
 */
@Suppress("LongMethod")
@Composable
internal fun LatticeTimelineItemEventRow(
    event: TimelineItem.Event,
    timelineMode: Timeline.Mode,
    timelineRoomInfo: TimelineRoomInfo,
    timelineProtectionState: TimelineProtectionState,
    isLastOutgoingMessage: Boolean,
    displayThreadSummaries: Boolean,
    onEventClick: () -> Unit,
    onLongClick: () -> Unit,
    onUserDataClick: (MatrixUser) -> Unit,
    inReplyToClick: (EventId) -> Unit,
    onReactionClick: (emoji: String, eventId: TimelineItem.Event) -> Unit,
    onReactionLongClick: (emoji: String, eventId: TimelineItem.Event) -> Unit,
    onMoreReactionsClick: (eventId: TimelineItem.Event) -> Unit,
    onReadReceiptClick: (event: TimelineItem.Event) -> Unit,
    onSwipeToReply: () -> Unit,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
    selectionData: TimelineItemSelectionData,
    eventContentView: @Composable (Modifier, (ContentAvoidingLayoutData) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }

    // While selecting, the row acts as a selection toggle rather than opening the context menu.
    val isSelectionToggle = selectionData.isSelectionModeActive && selectionData.canBeSelected
    // Everyone's messages are on the start side, where the tick goes: in selection mode they all make room for it. The room is
    // read in the layout phase, so that a frame of the animation lays the row out again without composing it.
    val selectionProgress = selectionData.progress
    val selectionInset: Density.() -> Int = { (SELECTION_COLUMN_WIDTH * selectionProgress()).roundToPx() }
    // The tick waits a column's width before its place, and comes in with the room made for it.
    val selectionIndicatorOffset: Density.() -> IntOffset = { IntOffset(x = selectionInset() - SELECTION_COLUMN_WIDTH.roundToPx(), y = 0) }

    val onContentClick = if (event.mustBeProtected()) {
        // In this case, let the content handle the click
        {}
    } else {
        onEventClick
    }
    val showsThreadSummaries = displayThreadSummaries && timelineMode !is Timeline.Mode.Thread
    val startsGroup = event.latticeStartsGroup(timelineMode, displayThreadSummaries)

    fun onUserDataClick() = onUserDataClick(event.senderProfile.toMatrixUser(event.senderId))

    fun inReplyToClick() {
        val inReplyToEventId = event.inReplyTo?.eventId() ?: return
        inReplyToClick(inReplyToEventId)
    }

    val canReply = timelineRoomInfo.userHasPermissionToSendMessage && event.canBeRepliedTo
    val accessibilityActions = rememberTimelineItemAccessibilityActions(
        isEnabled = !isSelectionToggle,
        canReply = canReply,
        onLongClick = onLongClick,
        onSwipeToReply = onSwipeToReply,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { customActions = accessibilityActions }
    ) {
        if (startsGroup) {
            Spacer(modifier = Modifier.height(LatticeGroupSpacing))
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            if (selectionData.canBeSelected) {
                SelectionIndicator(
                    selected = selectionData.isSelected,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(selectionIndicatorOffset)
                        .padding(start = 16.dp)
                        .size(24.dp),
                )
            }
            val rowContent = @Composable { contentModifier: Modifier ->
                LatticeMessageRowContent(
                    event = event,
                    startsGroup = startsGroup,
                    timelineMode = timelineMode,
                    timelineRoomInfo = timelineRoomInfo,
                    timelineProtectionState = timelineProtectionState,
                    interactionSource = interactionSource,
                    onContentClick = onContentClick,
                    onLongClick = onLongClick,
                    inReplyToClick = ::inReplyToClick,
                    onUserDataClick = ::onUserDataClick,
                    onReactionClick = { emoji -> onReactionClick(emoji, event) },
                    onReactionLongClick = { emoji -> onReactionLongClick(emoji, event) },
                    onMoreReactionsClick = { onMoreReactionsClick(event) },
                    eventSink = eventSink,
                    eventContentView = eventContentView,
                    modifier = contentModifier,
                )
            }
            if (canReply) {
                val state = rememberSwipeableActionsState()
                val swipeThresholdPx = 40.dp.toPx()
                SwipeSensitivity(3f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .latticeStartInset(selectionInset)
                    ) {
                        Row(modifier = Modifier.matchParentSize()) {
                            ReplySwipeIndicator({ state.offset.floatValue / 120 })
                        }
                        rowContent(
                            Modifier
                                .absoluteOffset { IntOffset(x = state.offset.floatValue.roundToInt(), y = 0) }
                                .draggable(
                                    orientation = Orientation.Horizontal,
                                    enabled = !state.isResettingOnRelease && !isSelectionToggle,
                                    onDragStopped = {
                                        coroutineScope.launch {
                                            if (abs(state.offset.floatValue) > swipeThresholdPx) {
                                                onSwipeToReply()
                                            }
                                            state.resetOffset()
                                        }
                                    },
                                    state = state.draggableState,
                                )
                        )
                    }
                }
            } else {
                rowContent(Modifier.latticeStartInset(selectionInset))
            }
        }

        if (showsThreadSummaries && event.threadInfo is TimelineItemThreadInfo.ThreadRoot) {
            ThreadSummaryView(
                // The summary pads itself by 16 dp on the start side
                modifier = Modifier
                    .padding(start = LatticeGutter - 16.dp, end = LatticeContentEnd, top = 2.dp)
                    .latticeStartInset(selectionInset)
                    .hiddenFromAccessibilityWhile(isSelectionToggle),
                threadSummary = event.threadInfo.summary,
                latestEventText = event.threadInfo.latestEventText,
                isOutgoing = false,
                onClick = {
                    event.eventId?.let {
                        eventSink(TimelineEvent.OpenThread(it.toThreadId(), null))
                    }
                }
            )
        }

        // Read receipts / Send state, at the end edge as in Element's layout: a column for them, as the desktop's, would
        // take a quarter of a phone's width from every message.
        TimelineItemReadReceiptView(
            state = ReadReceiptViewState(
                sendState = event.pendingSend()?.second,
                isLastOutgoingMessage = isLastOutgoingMessage,
                renderReadReceipts = timelineRoomInfo.renderReadReceipts,
                knownReceipts = event.readReceiptState.receipts,
            ),
            onReadReceiptsClick = { onReadReceiptClick(event) },
            modifier = Modifier.hiddenFromAccessibilityWhile(isSelectionToggle),
        )
    }
}

/**
 * Whether the message starts a group in the Lattice layout, its sender's avatar, name and time above it.
 *
 * Thread summaries are shown under their roots in a room's timeline when threads are on: there they part the groups. The
 * pinned messages are each on their own, so each one shows who sent it.
 */
internal fun TimelineItem.Event.latticeStartsGroup(timelineMode: Timeline.Mode, displayThreadSummaries: Boolean): Boolean {
    val showsThreadSummaries = displayThreadSummaries && timelineMode !is Timeline.Mode.Thread
    return timelineMode is Timeline.Mode.PinnedEvents || latticeContinuation.startsGroup(showsThreadSummaries)
}

/**
 * Lays the content out [inset] from the start edge, the width it has made that much narrower: unlike an offset, the text
 * is not pushed out at the end edge. [inset] is read when laying out.
 */
private fun Modifier.latticeStartInset(inset: Density.() -> Int): Modifier = layout { measurable, constraints ->
    val x = inset().coerceIn(0, constraints.maxWidth)
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = (constraints.minWidth - x).coerceAtLeast(0),
            maxWidth = constraints.maxWidth - x,
        )
    )
    layout(placeable.width + x, placeable.height) {
        placeable.placeRelative(x, 0)
    }
}

@Composable
private fun LatticeMessageRowContent(
    event: TimelineItem.Event,
    startsGroup: Boolean,
    timelineMode: Timeline.Mode,
    timelineRoomInfo: TimelineRoomInfo,
    timelineProtectionState: TimelineProtectionState,
    interactionSource: MutableInteractionSource,
    onContentClick: () -> Unit,
    onLongClick: () -> Unit,
    inReplyToClick: () -> Unit,
    onUserDataClick: () -> Unit,
    onReactionClick: (emoji: String) -> Unit,
    onReactionLongClick: (emoji: String) -> Unit,
    onMoreReactionsClick: () -> Unit,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
    eventContentView: @Composable (Modifier, (ContentAvoidingLayoutData) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The whole row is the message, as Discord's: a press anywhere on it shows, a long one opens its actions. With TalkBack
    // the row of the timeline is the one clickable, as for the bubbles.
    val clickableModifier = if (isTalkbackActive()) {
        Modifier
    } else {
        Modifier
            .combinedClickable(
                onClick = onContentClick,
                onLongClick = onLongClick,
                indication = ripple(),
                interactionSource = interactionSource,
            )
            .onKeyboardContextMenuAction(onLongClick)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TestTags.messageBubble)
            .then(clickableModifier)
            .padding(vertical = LatticeMessagePadding)
    ) {
        LatticeAvatarColumn(
            event = event,
            startsGroup = startsGroup,
            interactionSource = interactionSource,
            onUserDataClick = onUserDataClick,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = LatticeContentEnd),
        ) {
            if (startsGroup) {
                LatticeSenderLine(event = event, onUserDataClick = onUserDataClick)
            }
            if (timelineMode !is Timeline.Mode.Thread && event.threadInfo is TimelineItemThreadInfo.ThreadResponse) {
                LatticeThreadDecoration(modifier = Modifier.padding(bottom = 2.dp))
            }
            event.inReplyTo?.let { inReplyTo ->
                LatticeReplyQuote(
                    inReplyTo = inReplyTo,
                    hideImage = timelineProtectionState.hideMediaContent(inReplyTo.eventId()),
                    onClick = inReplyToClick,
                    eventSink = eventSink,
                    modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                )
            }
            LatticeMessageBody(
                event = event,
                isPinned = timelineRoomInfo.pinnedEventIds.contains(event.eventId),
                eventSink = eventSink,
                eventContentView = eventContentView,
            )
            if (event.linkPreviews.isNotEmpty()) {
                TimelineItemLinkPreviewsView(event = event, horizontalAlignment = Alignment.Start)
            }
            if (event.reactionsState.reactions.isNotEmpty()) {
                TimelineItemReactionsView(
                    reactionsState = event.reactionsState,
                    userCanSendReaction = timelineRoomInfo.userHasPermissionToSendReaction,
                    isOutgoing = false,
                    onReactionClick = onReactionClick,
                    onReactionLongClick = onReactionLongClick,
                    onMoreReactionsClick = onMoreReactionsClick,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * The avatar column: the sender's avatar on a group's first message; on the others their time, shown while the message is
 * pressed, as the desktop shows it when the message is pointed at. It is there for TalkBack in any case.
 */
@Composable
private fun LatticeAvatarColumn(
    event: TimelineItem.Event,
    startsGroup: Boolean,
    interactionSource: MutableInteractionSource,
    onUserDataClick: () -> Unit,
) {
    Box(modifier = Modifier.width(LatticeGutter)) {
        if (startsGroup) {
            val avatarData = remember(event.senderAvatar) { event.senderAvatar.copy(size = AvatarSize.LatticeTimelineSender) }
            Avatar(
                avatarData = avatarData,
                avatarType = AvatarType.User,
                modifier = Modifier
                    .padding(start = LatticeAvatarStart, top = 2.dp)
                    .testTag(TestTags.timelineItemSenderAvatar)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = null,
                        indication = ripple(focusRingShape = CircleShape),
                        onClick = onUserDataClick,
                    )
                    .clearAndSetSemantics { hideFromAccessibility() },
            )
        } else {
            val isPressed by interactionSource.collectIsPressedAsState()
            Text(
                text = event.sentTime,
                style = ElementTheme.typography.fontBodyXsRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    // Under the avatars, on the line of the text
                    .padding(start = 8.dp, top = 3.dp)
                    .width(56.dp)
                    // Read when drawing: a press does not compose the row again
                    .graphicsLayer { alpha = if (isPressed) 1f else 0f },
            )
        }
    }
}

/** The name, in the colour of the sender's role, and the time, on one line. */
@Composable
private fun LatticeSenderLine(
    event: TimelineItem.Event,
    onUserDataClick: () -> Unit,
) {
    // The colour of the sender's highest coloured role, where roles apply; otherwise Element's, from the user id.
    val nameColor = latticeRoleColorOf(event.senderId) ?: AvatarColorsProvider.provide(event.senderAvatar.id).foreground
    val senderNameShape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier.padding(bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SenderName(
            modifier = Modifier
                .weight(1f, fill = false)
                .alignByBaseline()
                .testTag(TestTags.timelineItemSenderName)
                .focusProperties { canFocus = true }
                .clip(senderNameShape)
                .clickable(
                    interactionSource = null,
                    indication = ripple(focusRingShape = senderNameShape),
                    onClick = onUserDataClick,
                ),
            senderId = event.senderId,
            senderProfile = event.senderProfile,
            senderNameMode = SenderNameMode.Timeline(nameColor),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = event.sentTime,
            style = ElementTheme.typography.fontBodyXsRegular,
            color = ElementTheme.colors.textSecondary,
            maxLines = 1,
            modifier = Modifier.alignByBaseline(),
        )
    }
}

/** A reply in a thread, shown in the room's timeline: the thread's mark above it. */
@Composable
private fun LatticeThreadDecoration(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.height(14.dp),
            imageVector = CompoundIcons.Threads(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
        )
        Text(
            text = stringResource(CommonStrings.common_thread),
            style = ElementTheme.typography.fontBodyXsRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

/**
 * What the message replies to, as the desktop's quote: a line in the colour of whoever wrote it, then their name and the
 * start of their message. A tap goes to it.
 */
@Composable
private fun LatticeReplyQuote(
    inReplyTo: InReplyToDetails,
    hideImage: Boolean,
    onClick: () -> Unit,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentValidationState = rememberEventContentValidationState(eventId = inReplyTo.eventId(), eventContent = inReplyTo.content())
    val currentContentValidationState by contentValidationState.collectOverallState()
    val updatedEventSink by rememberUpdatedState(eventSink)
    LaunchedEffect(inReplyTo) {
        val mediaSources = inReplyTo.content()?.mediaSources() ?: return@LaunchedEffect
        updatedEventSink(TimelineEvent.ValidateMedia(inReplyTo.eventId(), mediaSources, contentValidationState))
    }
    val contentHasError = currentContentValidationState.hasError() || inReplyTo is InReplyToDetails.Error
    val repliedSenderId = (inReplyTo as? InReplyToDetails.Ready)?.senderId
    val barColor = when {
        contentHasError -> ElementTheme.colors.borderCriticalPrimary
        repliedSenderId != null -> latticeRoleColorOf(repliedSenderId) ?: AvatarColorsProvider.provide(repliedSenderId.value).foreground
        else -> ElementTheme.colors.borderInteractiveSecondary
    }
    val shape = RoundedCornerShape(topEnd = 6.dp, bottomEnd = 6.dp)
    val clickModifier = when {
        // With TalkBack, the quote is read after the message, as in Element's layout
        isTalkbackActive() || inReplyTo is InReplyToDetails.Error -> Modifier
        else -> Modifier.clickable(
            interactionSource = null,
            indication = ripple(focusRingShape = shape),
            onClick = onClick,
        )
    }
    Box(
        modifier = modifier
            .clip(shape)
            .then(clickModifier)
            .drawBehind { drawRect(barColor, size = Size(2.dp.toPx(), size.height)) }
            .padding(start = 2.dp, top = 2.dp, bottom = 2.dp)
    ) {
        InReplyToView(
            inReplyTo = inReplyTo,
            contentValidationValue = currentContentValidationState,
            hideImage = hideImage,
        )
    }
}

/** How a message's content sits in the Lattice layout. */
private enum class LatticeBodyKind {
    /** Text, from edge to edge, with what is said about it ("edited", a shield) after its last line. */
    Text,

    /** A picture or a video: rounded, at most [LatticeMediaMaxWidth] wide, nothing drawn over it. */
    Media,

    /** A voice message, a file, a poll: on a card, as the desktop's. */
    Card,
}

private fun TimelineItemEventContent.latticeBodyKind(): LatticeBodyKind = when (this) {
    is TimelineItemImageContent,
    is TimelineItemVideoContent,
    is TimelineItemStickerContent,
    is TimelineItemGalleryContent,
    is TimelineItemLocationContent -> LatticeBodyKind.Media
    is TimelineItemVoiceContent,
    is TimelineItemAudioContent,
    is TimelineItemFileContent,
    is TimelineItemAttachmentsContent,
    is TimelineItemPollContent -> LatticeBodyKind.Card
    else -> LatticeBodyKind.Text
}

/** Whether the content draws its own rounded corners: a picture or a video with a caption under it does. */
private fun TimelineItemEventContent.roundsItself(): Boolean = when (this) {
    is TimelineItemImageContent -> showCaption
    is TimelineItemVideoContent -> showCaption
    // Transparent, and a gallery's pictures and a map are drawn in their own frames
    is TimelineItemStickerContent,
    is TimelineItemGalleryContent -> true
    else -> false
}

@Composable
private fun LatticeMessageBody(
    event: TimelineItem.Event,
    isPinned: Boolean,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
    eventContentView: @Composable (Modifier, (ContentAvoidingLayoutData) -> Unit) -> Unit,
) {
    val contentValidationState by rememberEventContentValidationState(eventId = event.eventId, needsValidation = event.content.isMedia)
        .collectOverallState()
    // Content that cannot be shown is a line of text with its reason, whatever it was
    val isInvalid = event.content !is TimelineItemGalleryContent &&
        event.content !is TimelineItemAttachmentsContent &&
        contentValidationState.hasError()
    val kind = if (isInvalid) LatticeBodyKind.Text else event.content.latticeBodyKind()
    val hasShield = event.messageShield != null && !event.content.isRedacted()
    val hasMeta = event.content.isEdited() || event.failedToSend || hasShield || isPinned

    // Lattice: a media message of one's own that is not sent yet shows how far it is, or a retry button.
    val upload = remember(event.localSendState, event.content) {
        event.localSendState.toMediaUpload()?.takeIf { event.content.isMedia }
    }
    // Always provided, null once it is sent: the content is not composed anew when the upload ends.
    val overlay = upload?.let { MediaUploadOverlayState(upload = it, onRetry = { eventSink(TimelineEvent.RetryMediaUpload(event)) }) }
    val meta = @Composable { metaModifier: Modifier ->
        LatticeMessageMeta(event = event, isPinned = isPinned, eventSink = eventSink, modifier = metaModifier)
    }
    val contentModifier = when (kind) {
        LatticeBodyKind.Text -> Modifier
        LatticeBodyKind.Media -> Modifier
            .padding(top = 2.dp)
            .widthIn(max = LatticeMediaMaxWidth)
            .then(if (event.content.roundsItself()) Modifier else Modifier.clip(LatticeMediaShape))
        LatticeBodyKind.Card -> Modifier
            .padding(top = 2.dp)
            .widthIn(max = LatticeCardMaxWidth)
            .clip(LatticeCardShape)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .border(1.dp, ElementTheme.colors.separatorPrimary, LatticeCardShape)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    }
    // After the last line of a text, under anything else
    val metaAfterText = hasMeta && kind == LatticeBodyKind.Text
    CompositionLocalProvider(LocalMediaUpload provides overlay) {
        Column {
            // One place for the content, whatever is said about it: it is not composed anew when that changes
            ContentAvoidingLayout(
                overlay = {
                    if (metaAfterText) {
                        meta(Modifier.padding(start = 8.dp, bottom = 3.dp))
                    } else {
                        // The layout's last child is its overlay: one there is, of no size
                        Spacer(Modifier)
                    }
                },
                content = { eventContentView(contentModifier, this::onContentLayoutChange) },
            )
            if (hasMeta && !metaAfterText) {
                meta(Modifier.padding(top = 2.dp))
            }
        }
    }
}

/**
 * What is said about a message besides its time, which is in the sender's line or shown on a press: that it was edited,
 * that it could not be sent, its shield, that it is pinned. The first two and the shield open their details, as in
 * Element's layout.
 */
@Composable
private fun LatticeMessageMeta(
    event: TimelineItem.Event,
    isPinned: Boolean,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasError = event.failedToSend
    val isRedacted = event.content.isRedacted()
    val shield = event.messageShield?.takeIf { !isRedacted }
    val tint = if (hasError || shield?.isCritical == true) ElementTheme.colors.textCriticalPrimary else ElementTheme.colors.textSecondary
    val shape = RoundedCornerShape(8.dp)
    val onClick: (() -> Unit)? = when {
        hasError -> {
            { eventSink(TimelineEvent.ShowSendFailureDialog(event)) }
        }
        shield != null -> {
            { eventSink(TimelineEvent.ShowShieldDialog(shield)) }
        }
        else -> null
    }
    Row(
        modifier = modifier
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = ripple(focusRingShape = shape),
                        onClickLabel = stringResource(CommonStrings.a11y_view_details),
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            ),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (event.content.isEdited()) {
            Text(
                text = stringResource(CommonStrings.common_edited_suffix),
                style = ElementTheme.typography.fontBodyXsRegular,
                color = tint,
            )
        }
        if (hasError) {
            Icon(
                imageVector = CompoundIcons.ErrorSolid(),
                contentDescription = stringResource(id = CommonStrings.common_sending_failed),
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
        }
        if (shield != null) {
            Icon(
                imageVector = shield.toIcon(),
                contentDescription = stringResource(id = CommonStrings.a11y_encryption_details),
                tint = shield.toIconColor(),
                modifier = Modifier.size(15.dp),
            )
        }
        if (isPinned) {
            Icon(
                imageVector = CompoundIcons.PinSolid(),
                contentDescription = stringResource(CommonStrings.common_pinned),
                tint = ElementTheme.colors.iconTertiary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
