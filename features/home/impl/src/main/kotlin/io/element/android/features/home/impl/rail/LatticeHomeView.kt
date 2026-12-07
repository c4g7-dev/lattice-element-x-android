/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FabPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.HomeEvent
import io.element.android.features.home.impl.HomeState
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.components.LatticeMenu
import io.element.android.features.home.impl.components.RoomListContentView
import io.element.android.features.home.impl.components.RoomListMenuAction
import io.element.android.features.home.impl.filters.RoomListFiltersView
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.features.home.impl.roomlist.RoomListState
import io.element.android.features.home.impl.search.GlobalSearchEvent
import io.element.android.libraries.designsystem.theme.components.FloatingActionButton
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * Lattice: the home screen in the Lattice layout, as the desktop's window fitted to a phone, the way Discord's app does
 * it: the rail of spaces down the left, and beside it the channels of what is selected, under its name, Element X's
 * search and filters. A tap on a channel opens its chat, and Back from the chat comes back here, to the same place.
 * Back here goes from a space to Home. The space's name opens its own screen, with its settings, its invite link and its
 * channels to join.
 */
@Composable
internal fun LatticeHomeScaffold(
    state: HomeState,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    onRoomClick: (RoomId) -> Unit,
    onOpenSettings: () -> Unit,
    onStartChatClick: () -> Unit,
    onCreateSpaceClick: () -> Unit,
    onMenuActionClick: (RoomListMenuAction) -> Unit,
    onSwitchToAccount: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val roomListState = state.roomListState
    val railState = roomListState.railState
    val selectedSpace = railState.selectedSpace
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)

    BackHandler(enabled = railState.selection != RailSelection.Home) {
        railState.eventSink(SpaceRailEvent.Select(RailSelection.Home))
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0.dp),
        floatingActionButton = {
            // Start a chat from Home; a space's channels are made from its own screen.
            if (railState.selection == RailSelection.Home) {
                FloatingActionButton(
                    onClick = onStartChatClick,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                ) {
                    Icon(
                        imageVector = CompoundIcons.Plus(),
                        contentDescription = stringResource(id = CommonStrings.action_create_room),
                    )
                }
            }
        },
        floatingActionButtonPosition = FabPosition.End,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            SpaceRail(
                state = railState,
                currentUserAndNeighbors = state.currentUserAndNeighbors,
                showAvatarIndicator = state.showAvatarIndicator,
                onOpenSettings = onOpenSettings,
                onAccountSwitch = { sessionId ->
                    // The user has switched account by swiping their avatar, so they know the gesture.
                    state.eventSink(HomeEvent.DismissSwipeAvatarAnnouncement)
                    onSwitchToAccount(sessionId)
                },
                onCreateSpaceClick = onCreateSpaceClick,
                onJoinWithInviteLinkClick = { onMenuActionClick(RoomListMenuAction.JoinWithInviteLink) },
            )
            // In the dark styles a hairline parts the rail from the list, as on the desktop; the light rail is grey enough.
            if (!ElementTheme.isLightTheme) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(ElementTheme.colors.separatorPrimary)
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(ElementTheme.colors.bgCanvasDefault),
            ) {
                ChannelListTopBar(
                    title = selectedSpace?.name ?: stringResource(R.string.lattice_rail_home),
                    onTitleClick = selectedSpace?.let { space -> { onRoomClick(space.roomId) } },
                    onToggleSearch = { roomListState.toggleSearch() },
                    onMenuActionClick = onMenuActionClick,
                )
                // The filters are shown over a list of rooms, as in Element X's layout.
                if (roomListState.displayFilters) {
                    RoomListFiltersView(
                        state = roomListState.filtersState,
                        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                    )
                }
                // Each selection has its own place in the list: another space starts at its top.
                key(railState.selection) {
                    val lazyListState: LazyListState = rememberLazyListState()
                    RoomListContentView(
                        contentState = roomListState.contentState,
                        filtersState = roomListState.filtersState,
                        spaceFiltersState = roomListState.spaceFiltersState,
                        lazyListState = lazyListState,
                        hideInvitesAvatars = roomListState.hideInvitesAvatars,
                        eventSink = roomListState.eventSink,
                        onSetUpRecoveryClick = onSetUpRecoveryClick,
                        onConfirmRecoveryKeyClick = onConfirmRecoveryKeyClick,
                        onRoomClick = { room -> onRoomClick(room.roomId) },
                        onCreateRoomClick = onStartChatClick,
                        onToggleCategory = { category -> railState.eventSink(SpaceRailEvent.ToggleCategory(category)) },
                        contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp) + WindowInsets.navigationBars.asPaddingValues(),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

private fun RoomListState.toggleSearch() {
    if (globalSearchState.isEnabled) {
        globalSearchState.eventSink(GlobalSearchEvent.ToggleSearchVisibility)
    } else {
        eventSink(RoomListEvent.ToggleSearchResults)
    }
}

/**
 * The bar over the channel list, as the desktop's: the space's name, which opens the space's screen, or Home; then
 * search and the menu with "Join with an invite link".
 */
@Composable
private fun ChannelListTopBar(
    title: String,
    onTitleClick: (() -> Unit)?,
    onToggleSearch: () -> Unit,
    onMenuActionClick: (RoomListMenuAction) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val openSpaceLabel = onTitleClick?.let { stringResource(R.string.lattice_rail_open_space, title) }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(
                        if (onTitleClick != null) {
                            Modifier.clickable(role = Role.Button, onClickLabel = openSpaceLabel, onClick = onTitleClick)
                        } else {
                            Modifier
                        }
                    )
                    .padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = ElementTheme.typography.fontHeadingSmMedium,
                    color = ElementTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .semantics { heading() },
                )
                if (onTitleClick != null) {
                    Icon(
                        imageVector = CompoundIcons.ChevronRight(),
                        contentDescription = null,
                        tint = ElementTheme.colors.iconSecondary,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(20.dp),
                    )
                }
            }
            IconButton(onClick = onToggleSearch) {
                Icon(
                    imageVector = CompoundIcons.Search(),
                    contentDescription = stringResource(CommonStrings.action_search),
                )
            }
            LatticeMenu(onMenuActionClick = onMenuActionClick)
        }
        // The desktop's hairline under its bars
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ElementTheme.colors.separatorPrimary)
        )
    }
}
