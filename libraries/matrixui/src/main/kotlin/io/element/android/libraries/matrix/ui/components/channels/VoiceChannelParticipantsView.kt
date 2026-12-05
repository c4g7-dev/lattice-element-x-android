/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components.channels

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Lattice: the people in a voice channel's call, under the channel, as on the desktop: an avatar and a name each, and
 * while the user is in the call a green ring for who speaks, a crossed microphone for who is muted, crossed headphones
 * for the user deafened, and LIVE for who shares their screen. The content padding lines the names up with the
 * channel's name above them.
 */
@Composable
fun VoiceChannelParticipantsView(
    participants: ImmutableList<VoiceChannelParticipant>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        participants.forEach { participant ->
            ParticipantRow(participant)
        }
    }
}

@Composable
private fun ParticipantRow(participant: VoiceChannelParticipant) {
    val description = buildList {
        add(participant.name)
        if (participant.isSpeaking) add(stringResource(R.string.lattice_voice_channel_a11y_speaking))
        if (participant.isMuted) add(stringResource(R.string.lattice_voice_channel_a11y_muted))
        if (participant.isDeafened) add(stringResource(R.string.lattice_voice_channel_a11y_deafened))
        if (participant.isSharingScreen) add(stringResource(R.string.lattice_voice_channel_a11y_sharing))
    }.joinToString(", ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The ring's room is kept while nobody speaks, so that a voice does not move the row.
        Box(
            modifier = Modifier
                .border(
                    width = 2.dp,
                    color = if (participant.isSpeaking) ElementTheme.colors.iconSuccessPrimary else Color.Transparent,
                    shape = CircleShape,
                )
                .padding(2.dp),
        ) {
            Avatar(avatarData = participant.avatarData, avatarType = AvatarType.User)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = participant.name,
            modifier = Modifier.weight(1f),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = if (participant.isSpeaking) ElementTheme.colors.textPrimary else ElementTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (participant.isSharingScreen) {
            Spacer(modifier = Modifier.width(8.dp))
            LiveBadge()
        }
        if (participant.isMuted) {
            Spacer(modifier = Modifier.width(6.dp))
            StateIcon(CompoundIcons.MicOffSolid())
        }
        if (participant.isDeafened) {
            Spacer(modifier = Modifier.width(6.dp))
            StateIcon(CompoundIcons.HeadphonesOffSolid())
        }
    }
}

@Composable
private fun StateIcon(imageVector: ImageVector) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        tint = ElementTheme.colors.iconTertiary,
        modifier = Modifier.size(16.dp),
    )
}

@Composable
private fun LiveBadge() {
    Text(
        text = stringResource(R.string.lattice_voice_channel_live),
        style = ElementTheme.typography.fontBodyXsMedium,
        color = ElementTheme.colors.textOnSolidPrimary,
        modifier = Modifier
            .background(ElementTheme.colors.bgCriticalPrimary, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@PreviewsDayNight
@Composable
internal fun VoiceChannelParticipantsViewPreview() = ElementPreview {
    VoiceChannelParticipantsView(
        participants = persistentListOf(
            aVoiceChannelParticipant("@ada:example.org", "Ada", isSpeaking = true),
            aVoiceChannelParticipant("@bob:example.org", "Bob", isMuted = true, isSharingScreen = true),
            aVoiceChannelParticipant("@me:example.org", "Charlie", isMuted = true, isDeafened = true),
            aVoiceChannelParticipant("@dana:example.org", "Dana, whose name is far too long to be written out in full here"),
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** A made-up person in a voice channel, for previews and tests. */
fun aVoiceChannelParticipant(
    userId: String,
    name: String,
    isSpeaking: Boolean = false,
    isMuted: Boolean = false,
    isDeafened: Boolean = false,
    isSharingScreen: Boolean = false,
) = VoiceChannelParticipant(
    userId = UserId(userId),
    name = name,
    avatarUrl = null,
    isSpeaking = isSpeaking,
    isMuted = isMuted,
    isDeafened = isDeafened,
    isSharingScreen = isSharingScreen,
)
