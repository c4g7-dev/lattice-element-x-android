/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.chat

sealed interface ChatSettingsEvent {
    data class SetShowLinkPreviews(val enabled: Boolean) : ChatSettingsEvent
    data class SetOnlySenderLinkPreviewsInEncryptedRooms(val enabled: Boolean) : ChatSettingsEvent
    data class SetSendLinkPreviews(val enabled: Boolean) : ChatSettingsEvent
    data class SetPopOutPlayingVideoOnLeave(val enabled: Boolean) : ChatSettingsEvent
}
