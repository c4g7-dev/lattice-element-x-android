/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package ui.lattice

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import io.element.android.compound.theme.DarkStyle
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.Theme
import io.element.android.features.home.impl.HomeNavigationBarItem
import io.element.android.features.home.impl.HomeState
import io.element.android.features.home.impl.HomeStatePreviewParam
import io.element.android.features.home.impl.HomeView
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.roomlist.RoomListContentState
import io.element.android.features.preferences.impl.root.DarkStyleOption
import io.element.android.features.preferences.impl.root.PreferencesRootView
import io.element.android.features.preferences.impl.root.aPreferencesRootState
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.emoji.api.picker.NoOpEmojiPickerRenderer
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: the chat list in the dark theme, for `LatticeDarkStylesRenderTest`, which draws it in each dark style: in the
 * stepped one the list is a step brighter than the chat.
 */
@Preview(widthDp = 412, heightDp = 860, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun HomeViewInDarkStylePreview() = ElementPreview(theme = Theme.Dark) {
    HomeView(
        homeState = HomeStatePreviewParam().values.first { it.currentHomeNavigationBarItem == HomeNavigationBarItem.Chats }.withMadeUpPeople(),
        onRoomClick = { _, _ -> },
        onSettingsClick = {},
        onAddAccountClick = {},
        onSwitchToAccount = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
        onStartChatClick = {},
        onCreateSpaceClick = {},
        onRoomSettingsClick = {},
        onReportRoomClick = {},
        onMenuActionClick = {},
        onDeclineInviteAndBlockUser = {},
        acceptDeclineInviteView = {},
        leaveRoomView = {},
    )
}

/** Lattice: the settings with the dark style that is drawn chosen in them, for `LatticeDarkStylesRenderTest`. */
@Preview(widthDp = 412, heightDp = 900, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun PreferencesRootInDarkStylePreview() = ElementPreview(theme = Theme.Dark) {
    val darkStyle = when (ElementTheme.darkStyle) {
        DarkStyle.Midnight -> DarkStyleOption.Midnight
        DarkStyle.Dark -> DarkStyleOption.Dark
    }
    PreferencesRootView(
        state = aPreferencesRootState(myUser = ada, darkStyle = darkStyle),
        emojiPickerRenderer = NoOpEmojiPickerRenderer,
        onBackClick = {},
        onAddAccountClick = {},
        onSwitchToSession = {},
        onOpenAnalytics = {},
        onOpenLockScreenSettings = {},
        onOpenAbout = {},
        onOpenInterComUpdate = {},
        onOpenDeveloperSettings = {},
        onOpenMediaSettings = {},
        onOpenChatSettings = {},
        onOpenLocationSettings = {},
        onOpenLabs = {},
        onOpenCallVoiceSettings = {},
        onEditProfileClick = {},
        onSecureBackupClick = {},
        onManageAccountClick = {},
        onLinkNewDeviceClick = {},
        onOpenRageShake = {},
        onModerationAndSafetyClick = {},
        onOpenNotificationSettings = {},
        onSignOutClick = {},
        onDeactivateClick = {},
    )
}

private val ada = MatrixUser(userId = UserId("@ada:example.org"), displayName = "Ada")

/** The preview's state with made-up people and rooms (Ada, Ben, example.org) in place of the upstream ones. */
private fun HomeState.withMadeUpPeople(): HomeState {
    val rooms = roomListState.contentState as? RoomListContentState.Rooms ?: return copy(currentUserAndNeighbors = persistentListOf(ada))
    val names = ArrayDeque(
        listOf(
            "Harbour Fair helpers" to null,
            "Ben" to "Is the map on the fair's page yet? The one with the stalls on it",
            "Book club" to "Ben: Next Thursday then",
        )
    )
    val summaries = rooms.summaries.map { summary ->
        if (summary.displayType == RoomSummaryDisplayType.PLACEHOLDER || names.isEmpty()) return@map summary
        val (name, message) = names.removeFirst()
        summary.renamed(name, message)
    }
    return copy(
        currentUserAndNeighbors = persistentListOf(ada),
        roomListState = roomListState.copy(contentState = rooms.copy(summaries = summaries.toImmutableList())),
    )
}

private fun RoomListRoomSummary.renamed(name: String, message: String?) = copy(
    name = name,
    avatarData = avatarData.copy(name = name),
    latestEvent = message?.let { LatestEvent.Synced(it) } ?: latestEvent,
    inviteSender = inviteSender?.let { sender ->
        sender.copy(
            userId = UserId("@ben:example.org"),
            displayName = "Ben",
            avatarData = sender.avatarData.copy(id = "@ben:example.org", name = "Ben"),
        )
    },
)
