/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.calls

sealed interface CallSettingsEvent {
    data class SetMicrophoneMuted(val muted: Boolean) : CallSettingsEvent

    data class SetDeafened(val deafened: Boolean) : CallSettingsEvent
}
