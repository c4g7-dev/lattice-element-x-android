/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package ui.lattice

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.ui.ElementCallMinimizedBar
import io.element.android.call.ui.aCallSnapshot
import io.element.android.call.ui.theme.ElementCallTheme
import io.element.android.features.callnative.impl.rememberElementXCallStyle
import io.element.android.features.home.impl.HomeNavigationBarItem
import io.element.android.features.home.impl.HomeState
import io.element.android.features.home.impl.HomeStatePreviewParam
import io.element.android.features.home.impl.HomeView
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight

/**
 * Lattice: the chat list and the space list as they are during a call, under the minimized call bar, which the
 * call library's overlay draws above the app's whole navigation. Only `LatticeRenderTest` renders it: the
 * header right under the bar is what this is for.
 */
@PreviewsDayNight
@Composable
internal fun HomeViewUnderCallBarPreview(@PreviewParameter(CallBarHomeStatePreviewParam::class) state: HomeState) = ElementPreview {
    Column {
        ElementCallTheme(style = rememberElementXCallStyle()) {
            ElementCallMinimizedBar(
                call = aCallSnapshot(connection = ElementCallConnection.Connected, connectedAtElapsedMs = 0L, roomName = "Lounge"),
                onToggleMicrophone = {},
                onHangUp = {},
                onClick = {},
                onToggleDeafen = {},
            )
        }
        HomeView(
            homeState = state,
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
}

/** The chat list with its rooms, and the space list. */
internal class CallBarHomeStatePreviewParam : PreviewParameterProvider<HomeState> {
    override val values: Sequence<HomeState>
        get() = HomeStatePreviewParam().values.let { all ->
            sequenceOf(
                all.first { it.currentHomeNavigationBarItem == HomeNavigationBarItem.Chats },
                all.first { it.currentHomeNavigationBarItem == HomeNavigationBarItem.Spaces },
            )
        }
}
