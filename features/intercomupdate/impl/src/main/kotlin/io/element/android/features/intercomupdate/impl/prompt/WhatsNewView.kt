/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.element.android.compound.annotations.CoreColorToken
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.InterComPalette
import io.element.android.compound.theme.Theme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.compound.tokens.generated.internal.DarkColorTokens
import io.element.android.compound.tokens.generated.internal.LightColorTokens
import io.element.android.features.intercomupdate.impl.R
import io.element.android.features.intercomupdate.impl.logic.NotesSpan
import io.element.android.libraries.designsystem.components.lattice.LatticeLoadingIndicator
import io.element.android.libraries.designsystem.preview.DAY_MODE_NAME
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.NIGHT_MODE_NAME
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.sqrt

/**
 * "What's new", in the manner of a changelog as on the desktop: the release's picture (or a band with Lattice's mark),
 * "What's new" with the version and the day, the highlights under New, Improved and Fixed, a row for each earlier
 * release the update brought, and at the foot a link to the full release notes and "Got it".
 *
 * A dialog in the look of the update's card, as wide as the phone allows up to 480 dp and as high as its content up to
 * the whole height of the screen: what is above the foot scrolls within it. Back, a tap beside it, Close and Got it
 * close it.
 */
@Composable
internal fun WhatsNewDialog(
    content: WhatsNewContent,
    onToggleEarlier: (String) -> Unit,
    onOpenReleaseNotes: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = @Composable {
        WhatsNewView(
            content = content,
            onToggleEarlier = onToggleEarlier,
            onOpenReleaseNotes = onOpenReleaseNotes,
            onDismiss = onDismiss,
            modifier = modifier.padding(horizontal = 16.dp, vertical = 24.dp),
        )
    }
    if (LocalInspectionMode.current) {
        // A dialog is a window of its own, which previews and screenshots do not draw.
        view()
    } else {
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) { view() }
    }
}

/** The body of [WhatsNewDialog]: whoever shows it gives it the window. */
@Composable
fun WhatsNewView(
    content: WhatsNewContent,
    onToggleEarlier: (String) -> Unit,
    onOpenReleaseNotes: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.screen_intercom_update_whats_new_title, content.versionName)
    Column(
        modifier = modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .clip(CARD_SHAPE)
            .background(ElementTheme.colors.bgCanvasDefaultLevel1)
            .border(1.dp, ElementTheme.colors.borderDisabled, CARD_SHAPE)
            .semantics { paneTitle = title },
    ) {
        // The picture, the title and the sections scroll; the foot stays.
        Box(modifier = Modifier.weight(1f, fill = false)) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val picture = content.picture
                if (picture != null) WhatsNewPictureView(picture) else WhatsNewBand()
                WhatsNewBody(content = content, onToggleEarlier = onToggleEarlier)
            }
            CloseButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = GUTTER, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FullReleaseNotesLink(onClick = onOpenReleaseNotes)
            Button(
                text = stringResource(R.string.dialog_intercom_whats_new_got_it),
                onClick = onDismiss,
                size = ButtonSize.Medium,
            )
        }
    }
}

/** The release's picture: full width, at most [PICTURE_MAX_HEIGHT] high, cut from its middle. */
@Composable
private fun WhatsNewPictureView(picture: WhatsNewPicture) {
    Column {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val size = picture.painter.intrinsicSize
            val natural = if (size.isSpecified && size.width > 0f && size.height > 0f) maxWidth * (size.height / size.width) else PICTURE_MAX_HEIGHT
            Image(
                painter = picture.painter,
                contentDescription = picture.alt.ifBlank { null },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(min(natural, PICTURE_MAX_HEIGHT)),
            )
        }
        Hairline()
    }
}

/**
 * Without a picture: Lattice's mark on the dark surface of its icon, in every theme, with the accent glowing softly
 * behind it and the lattice's dots fading out around it.
 */
@Composable
private fun WhatsNewBand() {
    Column(modifier = Modifier.clearAndSetSemantics { }) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .background(InterComPalette.darkSurface)
                // The glow is wider than the band: it stops at its edges.
                .clipToBounds()
                .drawBehind {
                    drawLatticeDots()
                    drawAccentGlow()
                },
            contentAlignment = Alignment.Center,
        ) {
            // The icon's own colours, not the theme's: the mark is the same picture in every theme.
            ElementTheme(theme = Theme.Dark, applySystemBarsUpdate = false) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(InterComPalette.darkSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    LatticeLoadingIndicator(size = 32.dp, animated = false)
                }
            }
        }
        Hairline(color = InterComPalette.darkHairline)
    }
}

/** Dots 16 dp apart, fading out from the middle to the edges of an ellipse that fits the band. */
private fun DrawScope.drawLatticeDots() {
    val step = 16.dp.toPx()
    val radius = 1.2.dp.toPx()
    val halfWidth = size.width / 2
    val halfHeight = size.height / 2
    // The grid's middle is the band's, as a background centred on it would be.
    val startX = center.x - (center.x / step).toInt() * step
    val startY = center.y - (center.y / step).toInt() * step
    var y = startY
    while (y <= size.height) {
        var x = startX
        while (x <= size.width) {
            val dx = (x - center.x) / halfWidth
            val dy = (y - center.y) / halfHeight
            val distance = sqrt(dx * dx + dy * dy)
            val fade = when {
                distance <= DOTS_SOLID -> 1f
                distance >= 1f -> 0f
                else -> 1f - (distance - DOTS_SOLID) / (1f - DOTS_SOLID)
            }
            if (fade > 0f) drawCircle(DOT_COLOR, radius = radius, center = Offset(x, y), alpha = fade)
            x += step
        }
        y += step
    }
}

/** The accent behind the mark: an ellipse 280 by 200 dp, strongest in its middle. */
private fun DrawScope.drawAccentGlow() {
    val radius = 100.dp.toPx()
    val accent = InterComPalette.darkAccent
    scale(scaleX = 1.4f, scaleY = 1f, pivot = center) {
        drawCircle(
            brush = Brush.radialGradient(
                0f to accent.copy(alpha = 0.34f),
                0.55f to accent.copy(alpha = 0.10f),
                1f to Color.Transparent,
                center = center,
                radius = radius,
            ),
            radius = radius,
            center = center,
        )
    }
}

@Composable
private fun WhatsNewBody(content: WhatsNewContent, onToggleEarlier: (String) -> Unit) {
    Column(modifier = Modifier.padding(start = GUTTER, end = GUTTER, top = 20.dp, bottom = 24.dp)) {
        Text(
            text = stringResource(R.string.dialog_intercom_update_whats_new),
            style = ElementTheme.typography.fontHeadingMdBold.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em),
            color = ElementTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = content.date?.let { stringResource(R.string.dialog_intercom_whats_new_version_date, content.versionName, it) } ?: content.versionName,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(modifier = Modifier.height(24.dp))
        Sections(sections = content.sections, isNested = false)
        if (content.earlier.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(top = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                content.earlier.forEach { release -> EarlierRelease(release = release, onToggle = onToggleEarlier) }
            }
        }
    }
}

@Composable
private fun Sections(sections: ImmutableList<WhatsNewSection>, isNested: Boolean) {
    if (sections.isEmpty()) {
        Text(
            text = stringResource(R.string.dialog_intercom_whats_new_nothing),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
        return
    }
    val codeBackground = if (isNested) ElementTheme.colors.bgSubtlePrimary else ElementTheme.colors.bgSubtleSecondary
    Column(verticalArrangement = Arrangement.spacedBy(if (isNested) 20.dp else 24.dp)) {
        sections.forEach { section ->
            val tone = section.category.tone()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeading(text = stringResource(section.category.labelRes()), tone = tone)
                Column(verticalArrangement = Arrangement.spacedBy(if (isNested) 12.dp else 14.dp)) {
                    section.items.forEach { item -> Item(item = item, tone = tone, codeBackground = codeBackground) }
                }
            }
        }
    }
}

/** Small capitals in the section's colour, and a thin rule after them. */
@Composable
private fun SectionHeading(text: String, tone: Color) {
    Row(
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = text
            heading()
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = text.uppercase(),
            style = ElementTheme.typography.fontBodySmMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.08.em),
            color = tone,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(tone.copy(alpha = 0.28f)),
        )
    }
}

/** An item: a dot in the section's colour on the title's line, the title in bold and the sentence under it. */
@Composable
private fun Item(item: WhatsNewItem, tone: Color, codeBackground: Color) {
    Row(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Box(
            modifier = Modifier
                .padding(start = 1.dp, top = 8.5.dp)
                .size(5.dp)
                .background(tone, CircleShape),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            if (item.title != null) {
                Text(
                    text = item.title,
                    style = ElementTheme.typography.fontBodyLgMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ElementTheme.colors.textPrimary,
                )
            }
            if (item.text.isNotEmpty()) {
                Text(
                    text = item.text.toAnnotatedString(codeBackground),
                    style = ElementTheme.typography.fontBodyMdRegular,
                    // A change of older notes without a lead: the sentence is the item.
                    color = if (item.title != null) ElementTheme.colors.textSecondary else ElementTheme.colors.textPrimary,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

/** A release before the newest: a row that opens it to its own sections. */
@Composable
private fun EarlierRelease(release: WhatsNewRelease, onToggle: (String) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val state = stringResource(if (release.isExpanded) CommonStrings.a11y_state_expanded else CommonStrings.a11y_state_collapsed)
    val turn by animateFloatAsState(targetValue = if (release.isExpanded) 90f else 0f, animationSpec = tween(160), label = "chevron")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .border(1.dp, ElementTheme.colors.borderDisabled, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onToggle(release.versionName) }
                .semantics {
                    heading()
                    stateDescription = state
                }
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = alsoIn(release.versionName),
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = CompoundIcons.ChevronRight(),
                contentDescription = null,
                tint = ElementTheme.colors.iconSecondary,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(turn),
            )
        }
        if (release.isExpanded) {
            Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp)) {
                Sections(sections = release.sections, isNested = true)
            }
        }
    }
}

/** "Also in <version>", the version as the text around it is not. */
@Composable
private fun alsoIn(versionName: String): AnnotatedString {
    val text = stringResource(R.string.dialog_intercom_whats_new_also_in, versionName)
    val start = text.indexOf(versionName)
    val version = SpanStyle(color = ElementTheme.colors.textPrimary, fontWeight = FontWeight.Medium)
    return buildAnnotatedString {
        append(text)
        if (start >= 0) addStyle(version, start, start + versionName.length)
    }
}

@Composable
private fun FullReleaseNotesLink(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = stringResource(R.string.dialog_intercom_whats_new_full_notes),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textActionAccent,
        )
        Icon(
            imageVector = CompoundIcons.ChevronRight(),
            contentDescription = null,
            tint = ElementTheme.colors.textActionAccent,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Close, over the picture or the band: a dark disc that reads on either. */
@Composable
private fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(CommonStrings.action_close)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(CLOSE_BACKGROUND, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = CompoundIcons.Close(), contentDescription = null, tint = InterComPalette.darkText, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun Hairline(color: Color = ElementTheme.colors.borderDisabled) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color),
    )
}

private fun WhatsNewCategory.labelRes() = when (this) {
    WhatsNewCategory.New -> R.string.dialog_intercom_whats_new_new
    WhatsNewCategory.Improved -> R.string.dialog_intercom_whats_new_improved
    WhatsNewCategory.Fixed -> R.string.dialog_intercom_whats_new_fixed
    WhatsNewCategory.Changes -> R.string.dialog_intercom_whats_new_changes
}

/**
 * Each section in its colour, as on the desktop: New the accent, Improved Compound's green 900, Fixed its yellow 900,
 * each the one of the theme it is drawn in, so that it reads at more than 4.5:1 on the dialog in both.
 */
@OptIn(CoreColorToken::class)
@Composable
private fun WhatsNewCategory.tone(): Color {
    val isLight = ElementTheme.colors.isLight
    return when (this) {
        WhatsNewCategory.New -> ElementTheme.colors.textActionAccent
        WhatsNewCategory.Improved -> if (isLight) LightColorTokens.colorGreen900 else DarkColorTokens.colorGreen900
        WhatsNewCategory.Fixed -> if (isLight) LightColorTokens.colorYellow900 else DarkColorTokens.colorYellow900
        WhatsNewCategory.Changes -> ElementTheme.colors.textSecondary
    }
}

/** The notes' text with its marks: bold, emphasis, and code on a quiet background. */
private fun List<NotesSpan>.toAnnotatedString(codeBackground: Color): AnnotatedString = buildAnnotatedString {
    this@toAnnotatedString.forEach { span ->
        val style = SpanStyle(
            fontWeight = if (span.bold) FontWeight.SemiBold else null,
            fontStyle = if (span.emphasis) FontStyle.Italic else null,
            fontFamily = if (span.code) FontFamily.Monospace else null,
            fontSize = if (span.code) 13.sp else TextUnit.Unspecified,
            background = if (span.code) codeBackground else Color.Unspecified,
        )
        withStyle(style) { append(span.text) }
    }
}

private val CARD_SHAPE = RoundedCornerShape(20.dp)
private val GUTTER = 20.dp
private val PICTURE_MAX_HEIGHT = 240.dp
private val CLOSE_BACKGROUND = Color(0x8F0A0A0C)
private val DOT_COLOR = Color(0x24EEF0FF)
private const val DOTS_SOLID = 0.15f

@Preview(name = DAY_MODE_NAME, widthDp = 412, heightDp = 1180, fontScale = 1f)
@Preview(name = NIGHT_MODE_NAME, uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 412, heightDp = 1180, fontScale = 1f)
@Composable
internal fun WhatsNewViewPreview(@PreviewParameter(WhatsNewContentPreviewParam::class) content: WhatsNewContent) = ElementPreview {
    // The dialog's window over a dimmed screen.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = 16.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        WhatsNewView(content = content, onToggleEarlier = {}, onOpenReleaseNotes = {}, onDismiss = {})
    }
}
