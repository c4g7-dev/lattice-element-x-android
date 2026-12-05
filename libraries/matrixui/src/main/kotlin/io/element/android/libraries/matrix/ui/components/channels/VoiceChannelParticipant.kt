/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components.channels

import androidx.compose.runtime.Immutable
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.UserId

/**
 * Lattice: someone in the call of a voice channel, as the room list shows them under it. Who speaks, who is muted and
 * who shares their screen is only known while the user is in the call too; otherwise all three are false.
 */
@Immutable
data class VoiceChannelParticipant(
    val userId: UserId,
    val name: String,
    val avatarUrl: String?,
    val isSpeaking: Boolean,
    val isMuted: Boolean,
    val isDeafened: Boolean,
    val isSharingScreen: Boolean,
) {
    val avatarData = AvatarData(id = userId.value, name = name, url = avatarUrl, size = AvatarSize.VoiceChannelParticipant)
}
