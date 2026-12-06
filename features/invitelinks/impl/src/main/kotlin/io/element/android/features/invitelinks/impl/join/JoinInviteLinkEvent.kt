/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

sealed interface JoinInviteLinkEvent {
    data class UpdateText(val text: String) : JoinInviteLinkEvent

    data object Join : JoinInviteLinkEvent
}
