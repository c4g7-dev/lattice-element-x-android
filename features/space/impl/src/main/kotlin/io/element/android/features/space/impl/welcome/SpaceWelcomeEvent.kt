/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.welcome

import io.element.android.libraries.matrix.api.core.RoomId

sealed interface SpaceWelcomeEvent {
    /** "Welcome screen" in the space's menu: the sheet, whether it was seen or not. */
    data object Show : SpaceWelcomeEvent

    /** A tap on a row: the room is joined first if the user is not in it, then opened. */
    data class OpenChannel(val roomId: RoomId) : SpaceWelcomeEvent

    /** The channel to open was opened: the sheet closes. */
    data object ChannelOpened : SpaceWelcomeEvent

    /** Got it, Back, or a tap beside the sheet. */
    data object Dismiss : SpaceWelcomeEvent
}
