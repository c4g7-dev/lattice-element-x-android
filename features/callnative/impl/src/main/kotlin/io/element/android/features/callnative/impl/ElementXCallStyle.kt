/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.element.android.call.ui.theme.ElementCallColors
import io.element.android.call.ui.theme.ElementCallIcons
import io.element.android.call.ui.theme.ElementCallStyle
import io.element.android.call.ui.theme.ElementCallTypography
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.InterComPalette
import io.element.android.compound.theme.LatticeDarkGreys
import io.element.android.compound.theme.greys
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType

/**
 * How Element X dresses the native call.
 *
 * Deliberately little. The component's own defaults are Compound - its colours are Compound's dark
 * palette and its glyphs are Compound vectors. Lattice puts its own dark greys in place of Compound's
 * bluish ones ([latticeCallColors]), so the call matches the rest of the app and the desktop's call. The
 * call also stays dark in a light-themed app on purpose: it is a video surface, as it is in Element Call
 * on the web.
 *
 * What the component genuinely cannot do is turn an `mxc://` URL into a picture, because that needs a
 * Matrix media loader. So the avatar is overridden here too, and it is what makes faces appear on the
 * tiles rather than initials.
 */
@Composable
fun rememberElementXCallStyle(): ElementCallStyle {
    val icons = ElementCallIcons.default()
    // Lattice: the greys of the dark style chosen in the settings
    val greys = ElementTheme.darkStyle.greys
    return remember(icons, greys) {
        ElementCallStyle(
            colors = latticeCallColors(greys),
            typography = ElementCallTypography.Default,
            icons = icons,
            avatar = { data, size ->
                Avatar(
                    avatarData = AvatarData(
                        id = data.id,
                        name = data.name,
                        url = data.url,
                        // Unused: forcedAvatarSize below is what decides the size, and the component
                        // asks in dp because it lays the tiles out itself.
                        size = AvatarSize.ActiveCallItem,
                    ),
                    avatarType = AvatarType.User,
                    forcedAvatarSize = size,
                )
            },
        )
    }
}

/**
 * Lattice: the call in the greys of Lattice's dark style (Midnight or Dark, as chosen in the settings), as the desktop's
 * call has them: the call on the chat's colour, a tile raised from it, the control bar's pill the selected step. No
 * blue in the greys, so faces and shared screens keep their own colours. The accents (who speaks, hang up, sharing)
 * stay the component's.
 */
internal fun latticeCallColors(greys: LatticeDarkGreys = InterComPalette.midnight): ElementCallColors = with(InterComPalette) {
    ElementCallColors.Dark.copy(
        textPrimary = darkText,
        textSecondary = darkTextSecondary,
        iconPrimary = darkText,
        iconSecondary = darkTextSecondary,
        bgCanvas = greys.chat,
        bgSubtlePrimary = greys.raised,
        bgSubtleSecondary = greys.selected,
        borderThumbnail = darkBorder,
        borderControl = darkBorder,
        overlayScrim = greys.chat.copy(alpha = 0.8f),
        controlsScrim = greys.chat.copy(alpha = 0.7f),
        barBackground = greys.raised,
        borderInteractiveSecondary = darkBorder,
        iconOnSolidPrimary = greys.chat,
    )
}
