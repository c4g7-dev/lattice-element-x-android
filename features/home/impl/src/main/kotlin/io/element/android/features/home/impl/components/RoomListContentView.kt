/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.contentType
import io.element.android.features.home.impl.filters.RoomListFilter
import io.element.android.features.home.impl.filters.RoomListFiltersEmptyStateResources
import io.element.android.features.home.impl.filters.RoomListFiltersState
import io.element.android.features.home.impl.filters.aRoomListFiltersState
import io.element.android.features.home.impl.filters.selection.FilterSelectionState
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.rail.ChannelCategory
import io.element.android.features.home.impl.rail.ChannelCategoryHeader
import io.element.android.features.home.impl.rail.ChannelListEntry
import io.element.android.features.home.impl.rail.ChannelRow
import io.element.android.features.home.impl.rail.VoiceChannelListRow
import io.element.android.features.home.impl.rail.visibleChannelRoomsRange
import io.element.android.features.home.impl.roomlist.LatticeChannelList
import io.element.android.features.home.impl.roomlist.RoomListBanner
import io.element.android.features.home.impl.roomlist.RoomListContentState
import io.element.android.features.home.impl.roomlist.RoomListContentStatePreviewParam
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.features.home.impl.roomlist.toRoomListBanner
import io.element.android.features.home.impl.spacefilters.SpaceFiltersState
import io.element.android.features.home.impl.spacefilters.anUnselectedSpaceFiltersState
import io.element.android.features.home.impl.voicechannels.RoomListContentStateVoiceChannelsPreviewParam
import io.element.android.features.home.impl.voicechannels.RoomListEntry
import io.element.android.features.home.impl.voicechannels.roomListEntries
import io.element.android.features.home.impl.voicechannels.visibleRoomsRange
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.OnVisibleRangeChangeEffect
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsEvent
import io.element.android.libraries.matrix.ui.components.channels.ChannelSectionHeader
import io.element.android.libraries.push.api.battery.BatteryOptimizationEvent
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList

@Composable
fun RoomListContentView(
    contentState: RoomListContentState,
    filtersState: RoomListFiltersState,
    spaceFiltersState: SpaceFiltersState,
    lazyListState: LazyListState,
    hideInvitesAvatars: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    onCreateRoomClick: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onToggleCategory: (ChannelCategory) -> Unit = {},
) {
    when (contentState) {
        is RoomListContentState.Skeleton -> {
            SkeletonView(
                modifier = modifier,
                count = contentState.count,
                contentPadding = contentPadding,
            )
        }
        is RoomListContentState.Empty -> {
            EmptyView(
                modifier = modifier.padding(contentPadding),
                state = contentState,
                eventSink = eventSink,
                onSetUpRecoveryClick = onSetUpRecoveryClick,
                onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                onCreateRoomClick = onCreateRoomClick,
            )
        }
        is RoomListContentState.Rooms -> {
            RoomsView(
                modifier = modifier,
                state = contentState,
                hideInvitesAvatars = hideInvitesAvatars,
                filtersState = filtersState,
                spaceFiltersState = spaceFiltersState,
                eventSink = eventSink,
                onSetUpRecoveryClick = onSetUpRecoveryClick,
                onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                onRoomClick = onRoomClick,
                onToggleCategory = onToggleCategory,
                lazyListState = lazyListState,
                contentPadding = contentPadding,
            )
        }
    }
}

@Composable
private fun SkeletonView(
    count: Int,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        repeat(count) { index ->
            item {
                RoomSummaryPlaceholderRow()
                if (index != count - 1) {
                    HorizontalDivider()
                }
            }
        }
    }
}

/**
 * Ref: https://www.figma.com/design/pDlJZGBsri47FNTXMnEdXB/Compound-Android-Templates?node-id=8-4656
 */
@Composable
private fun EmptyView(
    state: RoomListContentState.Empty,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onCreateRoomClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        val text = buildString {
            append(stringResource(R.string.screen_roomlist_empty_title))
            append("\n")
            append(stringResource(R.string.screen_roomlist_empty_message))
        }
        EmptyScaffold(
            title = null,
            subtitle = text,
            bottomPart = {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    text = stringResource(CommonStrings.action_start_chat),
                    leadingIcon = IconSource.Vector(CompoundIcons.Chat()),
                    onClick = onCreateRoomClick,
                )
            },
            modifier = Modifier.align(Alignment.Center),
        )
        RoomListBannerContainer(
            banner = state.securityBannerState.toRoomListBanner(),
        ) { banner ->
            RoomListBannerView(
                banner = banner,
                onActionClick = {
                    when (banner) {
                        RoomListBanner.SetUpRecovery -> onSetUpRecoveryClick()
                        RoomListBanner.RecoveryKeyConfirmation -> onConfirmRecoveryKeyClick()
                        else -> Unit
                    }
                },
                onDismissClick = { eventSink(RoomListEvent.DismissBanner) },
            )
        }
    }
}

@Composable
private fun RoomsView(
    state: RoomListContentState.Rooms,
    hideInvitesAvatars: Boolean,
    filtersState: RoomListFiltersState,
    spaceFiltersState: SpaceFiltersState,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    onToggleCategory: (ChannelCategory) -> Unit,
    contentPadding: PaddingValues,
    lazyListState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val isSpaceFilterSelected = spaceFiltersState is SpaceFiltersState.Selected
    val hasAnyFilterSelected = filtersState.hasAnyFilterSelected || isSpaceFilterSelected
    val channelList = state.channelList
    // Lattice: a space with none of its rooms joined yet.
    val isEmptySpace = channelList?.isSpace == true && state.summaries.isEmpty()
    if (isEmptySpace && !filtersState.hasAnyFilterSelected) {
        EmptyScaffold(
            title = stringResource(R.string.lattice_rail_empty_space_title),
            subtitle = stringResource(R.string.lattice_rail_empty_space_subtitle),
            modifier = modifier.fillMaxSize(),
            bottomPart = { Spacer(modifier = Modifier.height(32.dp)) },
        )
    } else if (state.summaries.isEmpty() && hasAnyFilterSelected) {
        EmptyViewForFilterStates(
            selectedFilters = filtersState.selectedFilters(),
            isSpaceFilterSelected = isSpaceFilterSelected,
            modifier = modifier.fillMaxSize()
        )
    } else if (channelList != null) {
        LatticeChannelsList(
            state = state,
            channelList = channelList,
            hideInvitesAvatars = hideInvitesAvatars,
            eventSink = eventSink,
            onSetUpRecoveryClick = onSetUpRecoveryClick,
            onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
            onRoomClick = onRoomClick,
            onToggleCategory = onToggleCategory,
            contentPadding = contentPadding,
            lazyListState = lazyListState,
            modifier = modifier.fillMaxSize(),
        )
    } else {
        RoomsViewList(
            state = state,
            hideInvitesAvatars = hideInvitesAvatars,
            eventSink = eventSink,
            onSetUpRecoveryClick = onSetUpRecoveryClick,
            onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
            onRoomClick = onRoomClick,
            contentPadding = contentPadding,
            lazyListState = lazyListState,
            modifier = modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun RoomsViewList(
    state: RoomListContentState.Rooms,
    hideInvitesAvatars: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    contentPadding: PaddingValues,
    lazyListState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val banner = state.toRoomListBanner()
    // The banner slot must never be 0px high, else the LazyColumn considers that it is not visible and it is
    // removed from the composition. A new banner would then be added above the visible area of the list.
    val bannerSlotMinHeight = with(LocalDensity.current) { 1.toDp() }
    val voiceChannels = state.voiceChannels
    // Lattice: inside a space, its text channels and its voice channels apart, under their titles, as on the desktop.
    val entries = remember(state.summaries, voiceChannels.showSections) {
        roomListEntries(state.summaries, voiceChannels.showSections)
    }
    val currentEntries by rememberUpdatedState(entries)
    OnVisibleRangeChangeEffect(lazyListState) { visibleRange ->
        // The first item of the list is the banner slot, remove it to get the range of the rooms
        val entriesRange = (visibleRange.first - 1).coerceAtLeast(0)..<visibleRange.last
        val roomsRange = if (voiceChannels.showSections) visibleRoomsRange(currentEntries, entriesRange) else entriesRange
        if (roomsRange != null) {
            eventSink(RoomListEvent.UpdateVisibleRange(roomsRange))
        }
    }
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        // The banner slot is always the first item of the list, even when there is no banner to display,
        // so that the rooms keep the same index when a banner is added or removed. Since the rooms do not
        // have a key, this is required to keep the scroll position.
        item {
            RoomListBannerContainer(
                banner = banner,
                modifier = Modifier.heightIn(min = bannerSlotMinHeight),
            ) { displayedBanner ->
                RoomListBannerView(
                    banner = displayedBanner,
                    onActionClick = {
                        when (displayedBanner) {
                            RoomListBanner.SetUpRecovery -> onSetUpRecoveryClick()
                            RoomListBanner.RecoveryKeyConfirmation -> onConfirmRecoveryKeyClick()
                            RoomListBanner.FullScreenIntentPermission ->
                                state.fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.OpenSettings)
                            RoomListBanner.BatteryOptimization ->
                                state.batteryOptimizationState.eventSink(BatteryOptimizationEvent.RequestDisableOptimizations)
                            RoomListBanner.NewNotificationSound,
                            RoomListBanner.SwipeAvatar -> Unit
                        }
                    },
                    onDismissClick = {
                        when (displayedBanner) {
                            RoomListBanner.SetUpRecovery,
                            RoomListBanner.RecoveryKeyConfirmation -> eventSink(RoomListEvent.DismissBanner)
                            RoomListBanner.FullScreenIntentPermission ->
                                state.fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.Dismiss)
                            RoomListBanner.BatteryOptimization -> state.batteryOptimizationState.eventSink(BatteryOptimizationEvent.Dismiss)
                            RoomListBanner.NewNotificationSound -> eventSink(RoomListEvent.DismissNewNotificationSoundBanner)
                            RoomListBanner.SwipeAvatar -> eventSink(RoomListEvent.DismissSwipeAvatarBanner)
                        }
                    },
                )
            }
        }
        // Note: do not use a key for the LazyColumn, or the scroll will not behave as expected if a room
        // is moved to the top of the list.
        itemsIndexed(
            items = entries,
            contentType = { _, entry -> entry.contentType(voiceChannels.isEnabled) },
        ) { index, entry ->
            when (entry) {
                is RoomListEntry.Header -> ChannelSectionHeader(kind = entry.kind)
                is RoomListEntry.Room -> {
                    val room = entry.summary
                    if (voiceChannels.isEnabled && room.isVoiceChannel && room.displayType == RoomSummaryDisplayType.ROOM) {
                        VoiceChannelRow(
                            room = room,
                            participants = voiceChannels.participantsOf(room.roomId),
                            isConnected = voiceChannels.connectedRoomId == room.roomId,
                            showUnreadCount = state.showUnreadCount,
                            showAllActivity = state.showAllActivity,
                            eventSink = eventSink,
                        )
                    } else {
                        RoomSummaryRow(
                            room = room,
                            hideInviteAvatars = hideInvitesAvatars,
                            isInviteSeen = room.displayType == RoomSummaryDisplayType.INVITE &&
                                state.seenRoomInvites.contains(room.roomId),
                            showUnreadCount = state.showUnreadCount,
                            showAllActivity = state.showAllActivity,
                            showChannelIcon = voiceChannels.showSections,
                            onClick = onRoomClick,
                            eventSink = eventSink,
                        )
                    }
                    if (index != entries.lastIndex && entries[index + 1] is RoomListEntry.Room) {
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

/**
 * Lattice: the channel list beside the rail of spaces: the banners first, as above, then each category's title and its
 * rooms. Every item has a key, so that the list keeps its place when rooms move; the banner slot stays first, so a
 * room that moves to the top shows when the list is at its top.
 */
@Composable
private fun LatticeChannelsList(
    state: RoomListContentState.Rooms,
    channelList: LatticeChannelList,
    hideInvitesAvatars: Boolean,
    eventSink: (RoomListEvent) -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomListRoomSummary) -> Unit,
    onToggleCategory: (ChannelCategory) -> Unit,
    contentPadding: PaddingValues,
    lazyListState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val banner = state.toRoomListBanner()
    val bannerSlotMinHeight = with(LocalDensity.current) { 1.toDp() }
    val voiceChannels = state.voiceChannels
    val entries = channelList.entries
    val currentEntries by rememberUpdatedState(entries)
    val currentRoomCount by rememberUpdatedState(state.summaries.size)
    OnVisibleRangeChangeEffect(lazyListState) { visibleRange ->
        // The first item of the list is the banner slot
        val entriesRange = (visibleRange.first - 1).coerceAtLeast(0)..<visibleRange.last
        visibleChannelRoomsRange(currentEntries, entriesRange, currentRoomCount)?.let { roomsRange ->
            eventSink(RoomListEvent.UpdateVisibleRange(roomsRange))
        }
    }
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        item(key = "lattice_banner", contentType = CONTENT_TYPE_BANNER) {
            RoomListBannerContainer(
                banner = banner,
                modifier = Modifier.heightIn(min = bannerSlotMinHeight),
            ) { displayedBanner ->
                RoomListBannerView(
                    banner = displayedBanner,
                    onActionClick = {
                        when (displayedBanner) {
                            RoomListBanner.SetUpRecovery -> onSetUpRecoveryClick()
                            RoomListBanner.RecoveryKeyConfirmation -> onConfirmRecoveryKeyClick()
                            RoomListBanner.FullScreenIntentPermission ->
                                state.fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.OpenSettings)
                            RoomListBanner.BatteryOptimization ->
                                state.batteryOptimizationState.eventSink(BatteryOptimizationEvent.RequestDisableOptimizations)
                            RoomListBanner.NewNotificationSound,
                            RoomListBanner.SwipeAvatar -> Unit
                        }
                    },
                    onDismissClick = {
                        when (displayedBanner) {
                            RoomListBanner.SetUpRecovery,
                            RoomListBanner.RecoveryKeyConfirmation -> eventSink(RoomListEvent.DismissBanner)
                            RoomListBanner.FullScreenIntentPermission ->
                                state.fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.Dismiss)
                            RoomListBanner.BatteryOptimization -> state.batteryOptimizationState.eventSink(BatteryOptimizationEvent.Dismiss)
                            RoomListBanner.NewNotificationSound -> eventSink(RoomListEvent.DismissNewNotificationSoundBanner)
                            RoomListBanner.SwipeAvatar -> eventSink(RoomListEvent.DismissSwipeAvatarBanner)
                        }
                    },
                )
            }
        }
        items(
            items = entries,
            key = { it.key },
            contentType = { entry -> entry.latticeContentType(voiceChannels.isEnabled) },
        ) { entry ->
            when (entry) {
                is ChannelListEntry.Category -> ChannelCategoryHeader(
                    entry = entry,
                    onClick = { onToggleCategory(entry.category) },
                )
                is ChannelListEntry.Room -> {
                    val room = entry.summary
                    when {
                        room.displayType != RoomSummaryDisplayType.ROOM -> RoomSummaryRow(
                            room = room,
                            hideInviteAvatars = hideInvitesAvatars,
                            isInviteSeen = room.displayType == RoomSummaryDisplayType.INVITE &&
                                state.seenRoomInvites.contains(room.roomId),
                            showUnreadCount = state.showUnreadCount,
                            showAllActivity = state.showAllActivity,
                            onClick = onRoomClick,
                            eventSink = eventSink,
                        )
                        voiceChannels.isEnabled && room.isVoiceChannel -> VoiceChannelListRow(
                            room = room,
                            participants = voiceChannels.participantsOf(room.roomId),
                            isConnected = voiceChannels.connectedRoomId == room.roomId,
                            showAllActivity = state.showAllActivity,
                            eventSink = eventSink,
                        )
                        else -> ChannelRow(
                            room = room,
                            showAllActivity = state.showAllActivity,
                            onClick = onRoomClick,
                            eventSink = eventSink,
                        )
                    }
                }
            }
        }
    }
}

/** Each kind of row is reused for its own kind. */
private fun ChannelListEntry.latticeContentType(showVoiceChannels: Boolean): Int = when (this) {
    is ChannelListEntry.Category -> CONTENT_TYPE_SECTION_HEADER
    is ChannelListEntry.Room -> when {
        summary.displayType != RoomSummaryDisplayType.ROOM -> summary.contentType()
        showVoiceChannels && summary.isVoiceChannel -> CONTENT_TYPE_VOICE_CHANNEL
        summary.isDm -> CONTENT_TYPE_PERSON
        else -> CONTENT_TYPE_CHANNEL
    }
}

/**
 * Displays the [banner] at the top of the room list, and animates every change: when the banner is
 * dismissed, when it is replaced by another banner, and when a banner appears.
 * The size of the slot is animated, so that the items below it are not moved abruptly.
 *
 * @param banner the banner to display, or null if there is no banner to display.
 * @param modifier the modifier to apply to the slot.
 * @param content renders the given banner.
 */
@Composable
private fun RoomListBannerContainer(
    banner: RoomListBanner?,
    modifier: Modifier = Modifier,
    content: @Composable (RoomListBanner) -> Unit,
) {
    AnimatedContent(
        targetState = banner,
        // Fill the width so that only the height is animated
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            fadeIn(tween(durationMillis = HALF_DURATION_MILLIS, delayMillis = HALF_DURATION_MILLIS)) togetherWith
                fadeOut(tween(durationMillis = HALF_DURATION_MILLIS)) using
                SizeTransform { _, _ -> tween(durationMillis = 2 * HALF_DURATION_MILLIS) }
        },
        contentAlignment = Alignment.Center,
        label = "RoomListBannerContainer",
    ) { targetBanner ->
        if (targetBanner != null) {
            content(targetBanner)
        }
    }
}

private const val HALF_DURATION_MILLIS = 150

@Composable
private fun RoomListBannerView(
    banner: RoomListBanner,
    onActionClick: () -> Unit,
    onDismissClick: () -> Unit,
) {
    when (banner) {
        RoomListBanner.SetUpRecovery -> SetUpRecoveryKeyBanner(
            onContinueClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.RecoveryKeyConfirmation -> ConfirmRecoveryKeyBanner(
            onContinueClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.FullScreenIntentPermission -> FullScreenIntentPermissionBanner(
            onActionClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.BatteryOptimization -> BatteryOptimizationBanner(
            onActionClick = onActionClick,
            onDismissClick = onDismissClick,
        )
        RoomListBanner.NewNotificationSound -> NewNotificationSoundBanner(
            onDismissClick = onDismissClick,
        )
        RoomListBanner.SwipeAvatar -> SwipeAvatarBanner(
            onDismissClick = onDismissClick,
        )
    }
}

@Composable
private fun EmptyViewForFilterStates(
    selectedFilters: ImmutableList<RoomListFilter>,
    isSpaceFilterSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val emptyStateResources = RoomListFiltersEmptyStateResources.fromSelectedFilters(selectedFilters, isSpaceFilterSelected) ?: return
    EmptyScaffold(
        title = stringResource(emptyStateResources.title),
        subtitle = stringResource(emptyStateResources.subtitle),
        modifier = modifier,
        bottomPart = {
            // Keep a spacer so that the content is not too low on the screen
            Spacer(modifier = Modifier.height(32.dp))
        }
    )
}

@Composable
private fun EmptyScaffold(
    title: String?,
    subtitle: String,
    modifier: Modifier = Modifier,
    bottomPart: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.padding(horizontal = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        title?.let {
            Text(
                text = title,
                style = ElementTheme.typography.fontHeadingMdBold,
                color = ElementTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
        Text(
            text = subtitle,
            style = ElementTheme.typography.fontBodyLgRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        bottomPart()
    }
}

@PreviewsDayNight
@Composable
internal fun RoomListContentViewPreview(@PreviewParameter(RoomListContentStatePreviewParam::class) state: RoomListContentState) = ElementPreview {
    RoomListContentView(
        contentState = state,
        filtersState = aRoomListFiltersState(
            filterSelectionStates = RoomListFilter.entries.map {
                FilterSelectionState(
                    filter = it,
                    isSelected = true
                )
            }
        ),
        spaceFiltersState = anUnselectedSpaceFiltersState(),
        hideInvitesAvatars = false,
        eventSink = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onRoomClick = {},
        onCreateRoomClick = {},
        lazyListState = rememberLazyListState(),
        contentPadding = PaddingValues(0.dp),
    )
}

@PreviewsDayNight
@Composable
internal fun RoomListContentViewVoiceChannelsPreview(
    @PreviewParameter(RoomListContentStateVoiceChannelsPreviewParam::class) state: RoomListContentState,
) = ElementPreview {
    RoomListContentView(
        contentState = state,
        filtersState = aRoomListFiltersState(),
        spaceFiltersState = anUnselectedSpaceFiltersState(),
        hideInvitesAvatars = false,
        eventSink = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onRoomClick = {},
        onCreateRoomClick = {},
        lazyListState = rememberLazyListState(),
        contentPadding = PaddingValues(0.dp),
    )
}

/** Lattice: titles and voice channels are laid out apart from the rooms, so that a row is reused for its own kind. */
private fun RoomListEntry.contentType(isVoiceChannelsEnabled: Boolean): Int = when (this) {
    is RoomListEntry.Header -> CONTENT_TYPE_SECTION_HEADER
    is RoomListEntry.Room -> if (isVoiceChannelsEnabled && summary.isVoiceChannel && summary.displayType == RoomSummaryDisplayType.ROOM) {
        CONTENT_TYPE_VOICE_CHANNEL
    } else {
        summary.contentType()
    }
}

// Beyond the ordinals of RoomSummaryDisplayType.
private const val CONTENT_TYPE_SECTION_HEADER = 100
private const val CONTENT_TYPE_VOICE_CHANNEL = 101
private const val CONTENT_TYPE_PERSON = 102
private const val CONTENT_TYPE_CHANNEL = 103
private const val CONTENT_TYPE_BANNER = 104
