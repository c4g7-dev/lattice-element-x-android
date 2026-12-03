/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.components.lattice.LatticeLoadingIndicator
import io.element.android.libraries.designsystem.theme.components.Text

/**
 * The card the updater speaks through, in Lattice's look as on the desktop: a raised surface with a hairline and
 * corners of 20 dp, the app's mark beside the title, and at its foot one filled button in the accent, with what
 * else there is to choose kept quiet. While [isBusy] the mark's bars move.
 */
@Composable
internal fun UpdateCard(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    isBusy: Boolean = false,
    primary: UpdateCardAction? = null,
    secondary: UpdateCardAction? = null,
    quiet: UpdateCardAction? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val card = @Composable {
        Column(
            modifier = modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(CARD_SHAPE)
                .background(ElementTheme.colors.bgCanvasDefaultLevel1)
                .border(1.dp, ElementTheme.colors.borderDisabled, CARD_SHAPE)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MARK_SHAPE)
                        .background(ElementTheme.colors.bgSubtleSecondary)
                        .border(1.dp, ElementTheme.colors.borderDisabled, MARK_SHAPE),
                    contentAlignment = Alignment.Center,
                ) {
                    LatticeLoadingIndicator(size = 22.dp, showDots = false, animated = isBusy)
                }
                Text(
                    text = title,
                    // The version is long: at this size the title is two lines on a phone, not three.
                    style = ElementTheme.typography.fontBodyLgMedium,
                    color = ElementTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
            }
            content()
            // Three do not fit a phone side by side: the way on then has a row of its own.
            if (primary != null && secondary != null) CardButton(primary, CardButtonKind.Filled, Modifier.fillMaxWidth().padding(top = 4.dp))
            if (primary != null || secondary != null || quiet != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = if (secondary == null) 4.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    quiet?.let { CardButton(it, CardButtonKind.Quiet) }
                    secondary?.let { CardButton(it, CardButtonKind.Outlined) }
                    if (secondary == null) primary?.let { CardButton(it, CardButtonKind.Filled) }
                }
            }
        }
    }
    if (LocalInspectionMode.current) {
        // A dialog is a window of its own, which previews and screenshots do not draw.
        Box(modifier = Modifier.padding(16.dp)) { card() }
    } else {
        Dialog(onDismissRequest = onDismissRequest) { card() }
    }
}

private enum class CardButtonKind { Filled, Outlined, Quiet }

@Composable
private fun CardButton(action: UpdateCardAction, kind: CardButtonKind, modifier: Modifier = Modifier) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .then(
                when (kind) {
                    CardButtonKind.Filled -> Modifier.background(ElementTheme.colors.bgAccentRest)
                    CardButtonKind.Outlined -> Modifier.border(1.dp, ElementTheme.colors.borderInteractiveSecondary, shape)
                    CardButtonKind.Quiet -> Modifier
                }
            )
            .clickable(role = Role.Button, onClick = action.onClick)
            .padding(horizontal = if (kind == CardButtonKind.Quiet) 12.dp else 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = action.text,
            style = ElementTheme.typography.fontBodyLgMedium,
            color = when (kind) {
                CardButtonKind.Filled -> ElementTheme.colors.textOnSolidPrimary
                CardButtonKind.Outlined -> ElementTheme.colors.textPrimary
                CardButtonKind.Quiet -> ElementTheme.colors.textSecondary
            },
        )
    }
}

/** A quiet way on inside the card's text: "More", the release's page. */
@Composable
internal fun UpdateCardLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodyMdMedium,
        color = ElementTheme.colors.textActionAccent,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
    )
}

/** The download in the card: a thin bar in the accent, [progress] in 0..1, or moving to and fro without one. */
@Composable
internal fun UpdateCardProgress(progress: Float?, modifier: Modifier = Modifier) {
    val bar = modifier
        .fillMaxWidth()
        .padding(vertical = 4.dp)
        .clip(CircleShape)
    val color = ElementTheme.colors.bgAccentRest
    val track = ElementTheme.colors.bgSubtleSecondary
    if (progress != null) {
        androidx.compose.material3.LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = bar, color = color, trackColor = track)
    } else if (LocalInspectionMode.current) {
        androidx.compose.material3.LinearProgressIndicator(progress = { 0f }, modifier = bar, color = color, trackColor = track)
    } else {
        androidx.compose.material3.LinearProgressIndicator(modifier = bar, color = color, trackColor = track)
    }
}

private val CARD_SHAPE = RoundedCornerShape(20.dp)
private val MARK_SHAPE = RoundedCornerShape(12.dp)
