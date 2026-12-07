/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.RailColors
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.components.NavigationIcon
import io.element.android.libraries.designsystem.atomic.atoms.CounterAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.DropdownMenu
import io.element.android.libraries.designsystem.theme.components.DropdownMenuItem
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** The rail's width: a column of 48 dp icons, with room at the edge for the marker. */
internal val RailWidth = 72.dp
private val RailIconSize = 48.dp
private val RailItemHeight = 56.dp

/** Round at rest, a rounded square when selected, as on the desktop (13 px of 40, here 16 dp of 48). */
private val RestCorner = RailIconSize / 2
private val SelectedCorner = 16.dp

/**
 * Lattice: the rail of spaces, as the desktop's: the account at the top (a tap opens the settings, a swipe goes to
 * another account), Home, the top-level spaces, and "+" to create or join one. What is selected is a rounded square
 * with a long marker at the rail's edge; something new is a short marker, and a badge with the number of
 * notifications, red when someone mentioned or invited the user.
 */
@Composable
internal fun SpaceRail(
    state: SpaceRailState,
    currentUserAndNeighbors: ImmutableList<MatrixUser>,
    showAvatarIndicator: Boolean,
    onOpenSettings: () -> Unit,
    onAccountSwitch: (SessionId) -> Unit,
    onCreateSpaceClick: () -> Unit,
    onJoinWithInviteLinkClick: () -> Unit,
    modifier: Modifier = Modifier,
) = RailColors {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(RailWidth)
            .background(ElementTheme.colors.bgCanvasDefault)
            .statusBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            contentAlignment = Alignment.Center,
        ) {
            NavigationIcon(
                currentUserAndNeighbors = currentUserAndNeighbors,
                showAvatarIndicator = showAvatarIndicator,
                onAccountSwitch = onAccountSwitch,
                onClick = onOpenSettings,
            )
        }
        // A hairline between the account and the spaces
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(1.dp)
                .background(ElementTheme.colors.separatorPrimary)
        )
        LazyColumn(
            state = rememberLazyListState(),
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(top = 6.dp) + WindowInsets.navigationBars.asPaddingValues(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "lattice_rail_home") {
                val label = stringResource(R.string.lattice_rail_home)
                RailItem(
                    isSelected = state.selection == RailSelection.Home,
                    unread = state.home,
                    label = label,
                    onClick = { state.eventSink(SpaceRailEvent.Select(RailSelection.Home)) },
                ) { isSelected ->
                    RailGlyph(
                        isSelected = isSelected,
                        icon = { if (isSelected) CompoundIcons.HomeSolid() else CompoundIcons.Home() },
                    )
                }
            }
            items(state.spaces, key = { it.roomId.value }) { space ->
                RailItem(
                    isSelected = (state.selection as? RailSelection.Space)?.spaceId == space.roomId,
                    unread = space.unread,
                    label = space.name,
                    onClick = { state.eventSink(SpaceRailEvent.Select(RailSelection.Space(space.roomId))) },
                ) {
                    Avatar(
                        avatarData = space.avatarData,
                        avatarType = AvatarType.Space(),
                        forcedAvatarSize = RailIconSize,
                    )
                }
            }
            item(key = "lattice_rail_add") {
                AddSpaceItem(
                    onCreateSpaceClick = onCreateSpaceClick,
                    onJoinWithInviteLinkClick = onJoinWithInviteLinkClick,
                )
            }
        }
    }
}

@Composable
private fun RailItem(
    isSelected: Boolean,
    unread: RailUnread,
    label: String,
    onClick: () -> Unit,
    content: @Composable (isSelected: Boolean) -> Unit,
) {
    val corner by animateDpAsState(
        targetValue = if (isSelected) SelectedCorner else RestCorner,
        animationSpec = railTween(),
        label = "railCorner",
    )
    val markerHeight by animateDpAsState(
        targetValue = when {
            isSelected -> 40.dp
            unread.isUnread -> 8.dp
            else -> 0.dp
        },
        animationSpec = railTween(),
        label = "railMarker",
    )
    val description = railItemDescription(label, unread)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(RailItemHeight),
    ) {
        // The marker at the rail's edge: short for something new, long for what is selected.
        if (markerHeight > 0.dp) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(4.dp)
                    .height(markerHeight)
                    .background(ElementTheme.colors.textPrimary, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(RailIconSize),
        ) {
            Box(
                modifier = Modifier
                    .size(RailIconSize)
                    .clip(RoundedCornerShape(corner))
                    .selectable(selected = isSelected, onClick = onClick, role = Role.Tab)
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                content(isSelected)
            }
            if (unread.count > 0) {
                RailBadge(
                    count = unread.count,
                    isMention = unread.isMention,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 4.dp, y = 4.dp),
                )
            }
        }
    }
}

/** Home's and "+"'s disc: quiet at rest, the accent when selected, as on the desktop. */
@Composable
private fun RailGlyph(
    isSelected: Boolean,
    icon: @Composable () -> ImageVector,
) {
    Box(
        modifier = Modifier
            .size(RailIconSize)
            .background(if (isSelected) ElementTheme.colors.bgAccentRest else ElementTheme.colors.bgSubtleSecondary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon(),
            contentDescription = null,
            tint = if (isSelected) ElementTheme.colors.iconOnSolidPrimary else ElementTheme.colors.iconPrimary,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** The number at an icon's corner, ringed in the rail's colour so that it stands off the icon. */
@Composable
private fun RailBadge(
    count: Long,
    isMention: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(ElementTheme.colors.bgCanvasDefault, RoundedCornerShape(percent = 50))
            .padding(3.dp),
    ) {
        CounterAtom(
            count = count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            containerColor = if (isMention) ElementTheme.colors.bgCriticalPrimary else ElementTheme.colors.iconSecondary,
            contentColor = ElementTheme.colors.bgCanvasDefault,
            textStyle = ElementTheme.typography.fontBodyXsMedium,
        )
    }
}

@Composable
private fun AddSpaceItem(
    onCreateSpaceClick: () -> Unit,
    onJoinWithInviteLinkClick: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    Box {
        RailItem(
            isSelected = false,
            unread = RailUnread.None,
            label = stringResource(R.string.lattice_rail_add),
            onClick = { showMenu = true },
        ) {
            Box(
                modifier = Modifier
                    .size(RailIconSize)
                    .background(ElementTheme.colors.bgSubtleSecondary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = CompoundIcons.Plus(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconPrimary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            DropdownMenuItem(
                onClick = {
                    showMenu = false
                    onCreateSpaceClick()
                },
                text = { Text(stringResource(R.string.lattice_rail_create_space)) },
                leadingIcon = {
                    Icon(
                        imageVector = CompoundIcons.Plus(),
                        tint = ElementTheme.colors.iconSecondary,
                        contentDescription = null,
                    )
                },
            )
            DropdownMenuItem(
                onClick = {
                    showMenu = false
                    onJoinWithInviteLinkClick()
                },
                text = { Text(stringResource(R.string.lattice_home_join_invite_link)) },
                leadingIcon = {
                    Icon(
                        imageVector = CompoundIcons.Link(),
                        tint = ElementTheme.colors.iconSecondary,
                        contentDescription = null,
                    )
                },
            )
        }
    }
}

@Composable
private fun railItemDescription(label: String, unread: RailUnread): String {
    val news = when {
        unread.count > 0 -> pluralStringResource(R.plurals.lattice_rail_a11y_new_messages, unread.count.toInt(), unread.count.toInt())
        unread.isUnread -> stringResource(R.string.lattice_rail_a11y_unread)
        else -> null
    }
    val mentioned = if (unread.isMention) stringResource(R.string.lattice_rail_a11y_mentioned) else null
    return listOfNotNull(label, news, mentioned).joinToString(", ")
}

private fun <T> railTween() = tween<T>(durationMillis = 180, easing = FastOutSlowInEasing)

@PreviewsDayNight
@Composable
internal fun SpaceRailPreview() = ElementPreview {
    SpaceRail(
        state = aSpaceRailState(selection = RailSelection.Space(aRailSpaceList().first().roomId)),
        currentUserAndNeighbors = persistentListOf(MatrixUser(UserId("@ada:example.org"), displayName = "Ada")),
        showAvatarIndicator = false,
        onOpenSettings = {},
        onAccountSwitch = {},
        onCreateSpaceClick = {},
        onJoinWithInviteLinkClick = {},
    )
}
