/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.components.channels

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.ui.R

/** Lattice: the title over a space's text channels or voice channels, as on the desktop. */
@Composable
fun ChannelSectionHeader(
    kind: ChannelKind,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(
            when (kind) {
                ChannelKind.Text -> R.string.lattice_channels_section_text
                ChannelKind.Voice -> R.string.lattice_channels_section_voice
            }
        ),
        style = ElementTheme.typography.fontBodySmMedium,
        color = ElementTheme.colors.textSecondary,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
            .semantics { heading() },
    )
}

@PreviewsDayNight
@Composable
internal fun ChannelSectionHeaderPreview() = ElementPreview {
    Column {
        ChannelSectionHeader(ChannelKind.Text)
        ChannelSectionHeader(ChannelKind.Voice)
    }
}
