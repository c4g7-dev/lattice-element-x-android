/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.TimelineRoomInfo
import io.element.android.features.messages.impl.timeline.calls.CallDuration
import io.element.android.features.messages.impl.timeline.calls.CallFacts
import io.element.android.features.messages.impl.timeline.calls.CallTileButton
import io.element.android.features.messages.impl.timeline.calls.CallTileOutcome
import io.element.android.features.messages.impl.timeline.calls.CallTileState
import io.element.android.features.messages.impl.timeline.calls.MAX_CALL_TILE_AVATARS
import io.element.android.features.messages.impl.timeline.calls.callDurationOf
import io.element.android.features.messages.impl.timeline.calls.callTileOutcome
import io.element.android.features.messages.impl.timeline.calls.formatCallClock
import io.element.android.features.messages.impl.timeline.components.event.rememberIsMotionReduced
import io.element.android.features.messages.impl.timeline.components.receipt.ReadReceiptViewState
import io.element.android.features.messages.impl.timeline.components.receipt.TimelineItemReadReceiptView
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.RtcNotificationState
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.features.roomcall.api.hasPermissionToJoin
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.ui.messages.rememberRoomMember
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay

/**
 * Lattice: a call in the timeline, one tile from its start to its end, as on the desktop. While the call runs it
 * shows who is in it, for how long, and a button to join (and, while it rings for the user, one to decline);
 * afterwards what became of it: ended and how long it took, missed, or declined.
 */
@Composable
internal fun CallTimelineItemView(
    timelineRoomInfo: TimelineRoomInfo,
    event: TimelineItem.Event,
    content: TimelineItemRtcNotificationContent,
    isLastOutgoingMessage: Boolean,
    onLongClick: (TimelineItem.Event) -> Unit,
    onReadReceiptsClick: (TimelineItem.Event) -> Unit,
    onJoinCallClick: (isAudioCall: Boolean) -> Unit,
    onDeclineCallClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = content.state as? RtcNotificationState.Active
    val ringUntil = content.info?.ringUntilMillis
    // The clock of a running call counts every second; a ringing call stops ringing on its own.
    val needsTicking = active != null
    val isStillRinging = ringUntil != null && ringUntil > System.currentTimeMillis()
    val now = rememberNow(needsTicking || isStillRinging)
    val startTs = active?.callStartTsMillis ?: content.history?.startTs ?: event.sentTimeMillis
    val outcome = callTileOutcome(
        CallFacts(
            ongoing = active != null,
            outgoing = event.isMine,
            startedBy = event.senderId,
            ring = content.info?.isRing ?: timelineRoomInfo.isDm,
            ringUntil = ringUntil,
            now = now,
            inCall = active?.joinedMemberIds.orEmpty(),
            joined = active?.isJoined == true,
            canJoin = timelineRoomInfo.roomCallState.hasPermissionToJoin(),
            // In a room, one person declining does not decline the call for everybody; it only stops it ringing for them.
            declined = timelineRoomInfo.isDm && content.state is RtcNotificationState.Declined || active?.isDeclinedByMe == true,
            startTs = startTs,
            history = content.history,
        )
    )
    val participants = active?.joinedMemberIds.orEmpty().map { userId ->
        key(userId) {
            val member = rememberRoomMember(userId)
            AvatarData(id = userId.value, name = member?.displayName, url = member?.avatarUrl, size = AvatarSize.ActiveCallItem)
        }
    }.toImmutableList()
    val isAudioCall = content.callIntent == CallIntent.AUDIO
    Column(modifier = modifier) {
        CallTile(
            outcome = outcome,
            isVideo = !isAudioCall,
            title = callTileTitle(
                outcome = outcome,
                outgoing = event.isMine,
                startedByName = event.safeSenderName,
                declinedByMe = (content.state as? RtcNotificationState.Declined)?.byMe == true,
            ),
            participants = participants,
            clock = if (outcome.state == CallTileState.Ongoing) formatCallClock(now - startTs) else null,
            isInCall = active?.isJoined == true,
            time = event.sentTime,
            onButtonClick = { onJoinCallClick(isAudioCall) },
            onDeclineClick = onDeclineCallClick,
            onLongClick = { onLongClick(event) },
        )
        TimelineItemReadReceiptView(
            state = ReadReceiptViewState(
                sendState = event.localSendState,
                isLastOutgoingMessage = isLastOutgoingMessage,
                renderReadReceipts = timelineRoomInfo.renderReadReceipts,
                knownReceipts = event.readReceiptState.receipts,
            ),
            onReadReceiptsClick = { onReadReceiptsClick(event) },
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** The time now, counted anew every second while [ticking]. */
@Composable
private fun rememberNow(ticking: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ticking) {
        now = System.currentTimeMillis()
        while (ticking) {
            delay(1000 - now % 1000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@Composable
private fun callTileTitle(outcome: CallTileOutcome, outgoing: Boolean, startedByName: String, declinedByMe: Boolean): String {
    return when (outcome.state) {
        CallTileState.Ongoing -> if (outgoing) {
            stringResource(R.string.screen_room_call_tile_you_started)
        } else {
            stringResource(R.string.screen_room_call_tile_started_by, startedByName)
        }
        CallTileState.Ringing -> if (outgoing) {
            stringResource(R.string.screen_room_call_tile_calling_out)
        } else {
            stringResource(R.string.screen_room_call_tile_calling_in, startedByName)
        }
        CallTileState.Ended -> outcome.durationMillis?.let { duration ->
            stringResource(R.string.screen_room_call_tile_ended_duration, callDurationText(duration))
        } ?: stringResource(R.string.screen_room_call_tile_ended)
        CallTileState.Missed -> if (outgoing) {
            stringResource(R.string.screen_room_call_tile_no_answer)
        } else {
            stringResource(R.string.screen_room_call_tile_missed)
        }
        CallTileState.Declined -> if (declinedByMe) {
            stringResource(CommonStrings.common_call_you_declined)
        } else {
            stringResource(R.string.screen_room_call_tile_declined)
        }
    }
}

@Composable
private fun callDurationText(durationMillis: Long): String = when (val duration = callDurationOf(durationMillis)) {
    is CallDuration.Seconds -> stringResource(R.string.screen_room_call_tile_duration_s, duration.seconds)
    is CallDuration.Minutes -> stringResource(R.string.screen_room_call_tile_duration_min, duration.minutes)
    is CallDuration.Hours -> if (duration.minutes == 0L) {
        stringResource(R.string.screen_room_call_tile_duration_h, duration.hours)
    } else {
        stringResource(R.string.screen_room_call_tile_duration_h_min, duration.hours, duration.minutes)
    }
}

/**
 * The tile itself, from what it shows: a filled card with the call's state as an icon in its colour, the text, the
 * people in a running call and its clock, Decline while it rings for the user, a button, and the time.
 */
@Composable
internal fun CallTile(
    outcome: CallTileOutcome,
    isVideo: Boolean,
    title: String,
    participants: ImmutableList<AvatarData>,
    clock: String?,
    isInCall: Boolean,
    time: String,
    onButtonClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDeclineClick: () -> Unit = {},
) {
    val shape = RoundedCornerShape(12.dp)
    val tileColor = ElementTheme.colors.bgCanvasDefaultLevel1
    Row(
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, top = 10.dp)
            .widthIn(max = 640.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(tileColor)
            .border(1.dp, ElementTheme.colors.separatorSecondary, shape)
            .combinedClickable(
                onClick = {},
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
            )
            .onKeyboardContextMenuAction(onLongClick)
            .heightIn(min = 56.dp)
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CallStateIcon(state = outcome.state, isVideo = isVideo)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = ElementTheme.typography.fontBodyMdMedium,
                color = if (outcome.state == CallTileState.Ended) ElementTheme.colors.textSecondary else ElementTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (outcome.state == CallTileState.Ongoing && (participants.isNotEmpty() || clock != null)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (participants.isNotEmpty()) {
                        CallParticipants(participants = participants, tileColor = tileColor)
                    }
                    if (clock != null) {
                        Text(
                            text = clock,
                            style = ElementTheme.typography.fontBodySmRegular.copy(fontFeatureSettings = "tnum"),
                            color = ElementTheme.colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        val isLive = outcome.state == CallTileState.Ongoing || outcome.state == CallTileState.Ringing
        if (isLive && isInCall) {
            Text(
                text = stringResource(R.string.screen_room_call_tile_in_call),
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textSuccessPrimary,
                maxLines = 1,
            )
        }
        if (outcome.canDecline) {
            CallTileDeclineButton(onClick = onDeclineClick)
        }
        outcome.button?.let { button ->
            CallTileButtonView(
                button = button,
                enabled = outcome.isButtonEnabled,
                onClick = onButtonClick,
            )
        }
        Text(
            text = time,
            style = ElementTheme.typography.fontBodyXsRegular.copy(fontFeatureSettings = "tnum"),
            color = ElementTheme.colors.textSecondary,
            maxLines = 1,
        )
    }
}

/** The state of the call as a tile of its colour: green while it runs, red when missed or declined, grey when over. */
@Composable
private fun CallStateIcon(state: CallTileState, isVideo: Boolean) {
    val tone = when (state) {
        CallTileState.Ongoing, CallTileState.Ringing -> ElementTheme.colors.iconSuccessPrimary
        CallTileState.Missed, CallTileState.Declined -> ElementTheme.colors.iconCriticalPrimary
        CallTileState.Ended -> ElementTheme.colors.iconTertiary
    }
    val background = if (state == CallTileState.Ended) ElementTheme.colors.bgSubtlePrimary else tone.copy(alpha = 0.14f)
    val shape = RoundedCornerShape(10.dp)
    val isStill = rememberIsMotionReduced()
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(background, shape)
            .then(if (state == CallTileState.Ongoing) Modifier.pulsingRing(tone, shape, isStill) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = callStateIcon(state, isVideo),
            contentDescription = null,
            tint = tone,
            modifier = Modifier
                .size(20.dp)
                .then(if (state == CallTileState.Ringing && !isStill) Modifier.ringing() else Modifier),
        )
    }
}

@Composable
private fun callStateIcon(state: CallTileState, isVideo: Boolean): ImageVector = when (state) {
    CallTileState.Missed -> if (isVideo) CompoundIcons.VideoCallMissedSolid() else CompoundIcons.VoiceCallMissedSolid()
    CallTileState.Declined -> if (isVideo) CompoundIcons.VideoCallDeclinedSolid() else CompoundIcons.VoiceCallDeclinedSolid()
    else -> if (isVideo) CompoundIcons.VideoCallSolid() else CompoundIcons.VoiceCallSolid()
}

/** CSS's ease-in-out, as the desktop's tiles move. */
private val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** A running call: a ring around the icon, breathing slowly; still with reduced motion. */
@Composable
private fun Modifier.pulsingRing(tone: Color, shape: RoundedCornerShape, isStill: Boolean): Modifier {
    val alpha = if (isStill) {
        1f
    } else {
        val transition = rememberInfiniteTransition(label = "call tile ring")
        val value by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1200, easing = EaseInOut), RepeatMode.Reverse),
            label = "call tile ring alpha",
        )
        value
    }
    return border(2.dp, tone.copy(alpha = 0.6f * alpha), shape)
}

/** A call that rings: the phone shakes for a moment, then rests. */
@Composable
private fun Modifier.ringing(): Modifier {
    val transition = rememberInfiniteTransition(label = "call tile ringing")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 1800
                0f at 0 using EaseInOut
                -11f at 108 using EaseInOut
                11f at 216 using EaseInOut
                -11f at 324 using EaseInOut
                11f at 432 using EaseInOut
                -11f at 540 using EaseInOut
                0f at 648 using EaseInOut
                0f at 1800
            }
        ),
        label = "call tile ringing angle",
    )
    return graphicsLayer {
        transformOrigin = TransformOrigin(0.5f, 0.55f)
        rotationZ = angle
    }
}

/** The people in a running call, as small avatars lying on one another, and "+N" for those beyond the fourth. */
@Composable
private fun CallParticipants(participants: ImmutableList<AvatarData>, tileColor: Color) {
    val description = pluralStringResource(R.plurals.screen_room_call_tile_people, participants.size, participants.size)
    val shown = participants.take(MAX_CALL_TILE_AVATARS)
    val more = participants.size - shown.size
    // Each avatar has a ring of the tile's colour that parts it from the one it lies on: 20 dp avatars overlapping
    // by 5 dp, as on the desktop.
    Row(
        modifier = Modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy((-9).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shown.forEach { avatar ->
            Box(
                modifier = Modifier
                    .border(2.dp, tileColor, CircleShape)
                    .padding(2.dp)
            ) {
                Avatar(avatarData = avatar, avatarType = AvatarType.User)
            }
        }
        if (more > 0) {
            Box(
                modifier = Modifier
                    .border(2.dp, tileColor, CircleShape)
                    .padding(2.dp)
                    .heightIn(min = 20.dp)
                    .widthIn(min = 20.dp)
                    .background(ElementTheme.colors.bgSubtlePrimary, CircleShape)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$more",
                    style = ElementTheme.typography.fontBodyXsMedium.copy(fontSize = 11.sp),
                    color = ElementTheme.colors.textPrimary,
                )
            }
        }
    }
}

@Composable
private fun CallTileButtonView(
    button: CallTileButton,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val label = when (button) {
        CallTileButton.Join -> stringResource(CommonStrings.action_join)
        CallTileButton.CallBack -> stringResource(R.string.screen_room_call_tile_call_back)
    }
    CallTileTextButton(
        label = label,
        kind = if (button == CallTileButton.Join) CallTileButtonKind.Primary else CallTileButtonKind.Secondary,
        enabled = enabled,
        onClick = onClick,
    )
}

/** How a button of the tile looks: Join filled with the accent, the others plain. */
private enum class CallTileButtonKind {
    Primary,
    Secondary,
}

/**
 * Lattice: Decline as a round red hang-up on the subtle fill, as tall as Join: a word beside Join left the caller's name
 * only a few letters on a phone. Screen readers read it as Decline.
 */
@Composable
private fun CallTileDeclineButton(onClick: () -> Unit) {
    val label = stringResource(CommonStrings.action_decline)
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(ElementTheme.colors.bgSubtlePrimary, CircleShape)
            .clickable(onClick = onClick, onClickLabel = label, role = Role.Button),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CompoundIcons.EndCall(),
            contentDescription = label,
            tint = ElementTheme.colors.iconCriticalPrimary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun CallTileTextButton(
    label: String,
    kind: CallTileButtonKind,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val background = when {
        !enabled -> ElementTheme.colors.bgSubtlePrimary
        kind == CallTileButtonKind.Primary -> ElementTheme.colors.bgAccentRest
        else -> ElementTheme.colors.bgSubtlePrimary
    }
    val textColor = when {
        !enabled -> ElementTheme.colors.textDisabled
        kind == CallTileButtonKind.Primary -> ElementTheme.colors.textOnSolidPrimary
        else -> ElementTheme.colors.textPrimary
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(shape)
            .background(background, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ElementTheme.typography.fontBodySmMedium,
            color = textColor,
            maxLines = 1,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun CallTilePreview() = ElementPreview {
    val people = persistentListOf(
        AvatarData(id = "@ada:example.org", name = "Ada", url = null, size = AvatarSize.ActiveCallItem),
        AvatarData(id = "@ben:example.org", name = "Ben", url = null, size = AvatarSize.ActiveCallItem),
    )
    val many = persistentListOf(
        AvatarData(id = "@ada:example.org", name = "Ada", url = null, size = AvatarSize.ActiveCallItem),
        AvatarData(id = "@ben:example.org", name = "Ben", url = null, size = AvatarSize.ActiveCallItem),
        AvatarData(id = "@cleo:example.org", name = "Cleo", url = null, size = AvatarSize.ActiveCallItem),
        AvatarData(id = "@dev:example.org", name = "Dev", url = null, size = AvatarSize.ActiveCallItem),
        AvatarData(id = "@emi:example.org", name = "Emi", url = null, size = AvatarSize.ActiveCallItem),
        AvatarData(id = "@finn:example.org", name = "Finn", url = null, size = AvatarSize.ActiveCallItem),
    )
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        CallTile(
            outcome = CallTileOutcome(CallTileState.Ongoing, button = CallTileButton.Join),
            isVideo = false,
            title = stringResource(R.string.screen_room_call_tile_started_by, "Ada"),
            participants = people,
            clock = "0:07",
            isInCall = false,
            time = "21:21",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Ongoing),
            isVideo = true,
            title = stringResource(R.string.screen_room_call_tile_you_started),
            participants = many,
            clock = "1:02:03",
            isInCall = true,
            time = "20:14",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Ringing, button = CallTileButton.Join, canDecline = true),
            isVideo = false,
            title = stringResource(R.string.screen_room_call_tile_calling_in, "Ben"),
            participants = persistentListOf(),
            clock = null,
            isInCall = false,
            time = "21:21",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Ended, durationMillis = 6_000),
            isVideo = false,
            title = stringResource(R.string.screen_room_call_tile_ended_duration, callDurationText(6_000)),
            participants = persistentListOf(),
            clock = null,
            isInCall = false,
            time = "21:21",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Ended, durationMillis = 72 * 60_000L),
            isVideo = true,
            title = stringResource(R.string.screen_room_call_tile_ended_duration, callDurationText(72 * 60_000L)),
            participants = persistentListOf(),
            clock = null,
            isInCall = false,
            time = "19:02",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Missed, button = CallTileButton.CallBack),
            isVideo = false,
            title = stringResource(R.string.screen_room_call_tile_missed),
            participants = persistentListOf(),
            clock = null,
            isInCall = false,
            time = "21:21",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Declined),
            isVideo = true,
            title = stringResource(R.string.screen_room_call_tile_declined),
            participants = persistentListOf(),
            clock = null,
            isInCall = false,
            time = "18:40",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Ongoing, button = CallTileButton.Join, isButtonEnabled = false),
            isVideo = false,
            title = stringResource(R.string.screen_room_call_tile_started_by, "Maximilian Alexander von Example"),
            participants = people,
            clock = "12:40",
            isInCall = false,
            time = "09:05",
            onButtonClick = {},
            onLongClick = {},
        )
        CallTile(
            outcome = CallTileOutcome(CallTileState.Ringing),
            isVideo = true,
            title = stringResource(R.string.screen_room_call_tile_calling_out),
            participants = persistentListOf(),
            clock = null,
            isInCall = true,
            time = "22:30",
            onButtonClick = {},
            onLongClick = {},
        )
    }
}
