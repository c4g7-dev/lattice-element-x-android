/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components.channels

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon

/**
 * Lattice: the icon of a channel, where other rooms show their avatar, as on the desktop: a `#` for a text channel, a
 * speaker for a voice channel, green while the user is connected to it.
 */
@Composable
fun ChannelIcon(
    kind: ChannelKind,
    modifier: Modifier = Modifier,
    isConnected: Boolean = false,
    size: Dp = AvatarSize.RoomListItem.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (isConnected) ElementTheme.colors.bgSuccessSubtle else ElementTheme.colors.bgSubtleSecondary),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = kind.imageVector(),
            // The channel's name, next to it, says what it is.
            contentDescription = null,
            tint = if (isConnected) ElementTheme.colors.iconSuccessPrimary else ElementTheme.colors.iconSecondary,
            modifier = Modifier.size(size / 2),
        )
    }
}

/** Lattice: the glyph of a channel of this kind, as on the desktop: a `#` for a text channel, a speaker for a voice channel. */
@Composable
fun ChannelKind.imageVector(): ImageVector = when (this) {
    ChannelKind.Text -> HashIcon
    ChannelKind.Voice -> CompoundIcons.VolumeOnSolid()
}

/** The `#` of a text channel, drawn as the desktop draws it. */
private val HashIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "LatticeHash",
        defaultWidth = 20.dp,
        defaultHeight = 20.dp,
        viewportWidth = 20f,
        viewportHeight = 20f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
        ) {
            moveTo(7.9f, 3.5f)
            lineTo(6.4f, 16.5f)
            moveTo(13.6f, 3.5f)
            lineTo(12.1f, 16.5f)
            moveTo(3.6f, 7.4f)
            lineTo(16.9f, 7.4f)
            moveTo(3.1f, 12.6f)
            lineTo(16.4f, 12.6f)
        }
    }.build()
}

@PreviewsDayNight
@Composable
internal fun ChannelIconPreview() = ElementPreview {
    Row {
        ChannelIcon(kind = ChannelKind.Text)
        ChannelIcon(kind = ChannelKind.Voice)
        ChannelIcon(kind = ChannelKind.Voice, isConnected = true)
    }
}
