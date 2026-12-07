/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import io.element.android.features.preferences.impl.R
import io.element.android.features.preferences.impl.account.PreferencesAccountState
import io.element.android.features.preferences.impl.calls.CallSettingsState
import io.element.android.features.preferences.impl.userstatus.UserStatusState
import io.element.android.libraries.designsystem.components.preferences.DropdownOption
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.components.switchaccount.OtherAccount
import kotlinx.collections.immutable.ImmutableList

data class PreferencesRootState(
    val myUser: MatrixUser,
    val theme: ThemeOption,
    /** Lattice: the greys of the dark theme, Midnight or Dark. */
    val darkStyle: DarkStyleOption,
    /** Lattice: how the timeline draws messages, Lattice's or Element's bubbles. */
    val messageLayout: MessageLayoutOption,
    /** Lattice: how the home screen is laid out, Lattice's rail of spaces or Element's list. */
    val homeLayout: HomeLayoutOption,
    val preferencesAccountState: PreferencesAccountState,
    val availableThemeOptions: ImmutableList<ThemeOption>,
    val userStatusState: UserStatusState?,
    /** Lattice: the user's own call settings: the microphone and deafen every call joins with. */
    val callSettingsState: CallSettingsState,
    val version: String,
    val isMultiAccountEnabled: Boolean,
    val isOtherAccountsSectionExpanded: Boolean,
    val otherSessions: ImmutableList<OtherAccount>,
    val showAnalyticsSettings: Boolean,
    val showDeveloperSettings: Boolean,
    val showLabsItem: Boolean,
    val showLocationSettings: Boolean,
    /** InterCom: a newer release is known, which marks the "InterCom updates" entry. */
    val isInterComUpdateAvailable: Boolean,
    /** InterCom: the version name of that release, for the "Update available" row at the top, or null. */
    val interComUpdateVersion: String?,
    val snackbarMessage: SnackbarMessage?,
    val eventSink: (PreferencesRootEvent) -> Unit,
)

enum class ThemeOption : DropdownOption {
    System {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_system)
    },

    Light {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_light)
    },

    Dark {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_dark)
    },

    Black {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_black)
    }
}

/** Lattice: the greys of the dark theme, as the desktop's two dark themes have them. */
enum class DarkStyleOption : DropdownOption {
    Midnight {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.lattice_dark_style_midnight)

        @Composable
        @ReadOnlyComposable
        override fun getDescription(): String = stringResource(R.string.lattice_dark_style_midnight_description)
    },

    Dark {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.lattice_dark_style_dark)

        @Composable
        @ReadOnlyComposable
        override fun getDescription(): String = stringResource(R.string.lattice_dark_style_dark_description)
    };

    /** What the style looks like, in a line under the setting. */
    @Composable
    @ReadOnlyComposable
    abstract fun getDescription(): String
}

/** Lattice: how the timeline draws messages, as the desktop's Appearance → Message layout. */
enum class MessageLayoutOption : DropdownOption {
    Lattice {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.lattice_message_layout_lattice)

        @Composable
        @ReadOnlyComposable
        override fun getDescription(): String = stringResource(R.string.lattice_message_layout_lattice_description)
    },

    Bubbles {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.lattice_message_layout_bubbles)

        @Composable
        @ReadOnlyComposable
        override fun getDescription(): String = stringResource(R.string.lattice_message_layout_bubbles_description)
    };

    /** What the layout looks like, in a line under the setting. */
    @Composable
    @ReadOnlyComposable
    abstract fun getDescription(): String
}

/** Lattice: how the home screen is laid out: the desktop's rail of spaces and channels, or Element's list of chats. */
enum class HomeLayoutOption : DropdownOption {
    Lattice {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.lattice_home_layout_lattice)

        @Composable
        @ReadOnlyComposable
        override fun getDescription(): String = stringResource(R.string.lattice_home_layout_lattice_description)
    },

    Classic {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.lattice_home_layout_classic)

        @Composable
        @ReadOnlyComposable
        override fun getDescription(): String = stringResource(R.string.lattice_home_layout_classic_description)
    };

    /** What the layout looks like, in a line under the setting. */
    @Composable
    @ReadOnlyComposable
    abstract fun getDescription(): String
}
