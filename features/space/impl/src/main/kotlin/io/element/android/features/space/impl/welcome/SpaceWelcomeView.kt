/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.welcome

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.space.impl.R
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.lattice.OpenDialogs
import io.element.android.libraries.designsystem.preview.DAY_MODE_NAME
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.NIGHT_MODE_NAME
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.room.join.JoinRoom
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import io.element.android.libraries.matrix.ui.components.channels.imageVector
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.launch

/**
 * Lattice: a space's welcome screen, as a sheet from the bottom in the look of What's new: the space's avatar, "Welcome
 * to <space>!", its description, and under "Get started" a row for each channel, which opens it. Got it, Back, a tap
 * beside it and a swipe down close it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpaceWelcomeSheet(
    welcome: SpaceWelcome,
    spaceName: String?,
    avatarData: AvatarData,
    onChannelClick: (SpaceWelcomeChannel) -> Unit,
    onDismiss: () -> Unit,
) {
    OpenDialogs.Track()
    val view: @Composable (onGotItClick: () -> Unit) -> Unit = { onGotItClick ->
        SpaceWelcomeView(
            welcome = welcome,
            spaceName = spaceName,
            avatarData = avatarData,
            onChannelClick = onChannelClick,
            onGotItClick = onGotItClick,
        )
    }
    if (LocalInspectionMode.current) {
        // A sheet is a window of its own, which previews and screenshots do not draw.
        view(onDismiss)
        return
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = false,
        sheetState = sheetState,
        shape = SHEET_SHAPE,
        containerColor = ElementTheme.colors.bgCanvasDefaultLevel1,
        dragHandle = { SheetHandle() },
    ) {
        view {
            coroutineScope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
        }
    }
}

/** The body of [SpaceWelcomeSheet]: whoever shows it gives it the window. What is above Got it scrolls. */
@Composable
internal fun SpaceWelcomeView(
    welcome: SpaceWelcome,
    spaceName: String?,
    avatarData: AvatarData,
    onChannelClick: (SpaceWelcomeChannel) -> Unit,
    onGotItClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = stringResource(R.string.lattice_space_welcome_title, spaceName ?: stringResource(CommonStrings.common_no_space_name))
    // Focus starts on the first row, or on Got it without one: a keyboard user can go on at once. In touch mode
    // nothing takes it.
    val firstFocus = remember { FocusRequester() }
    if (!LocalInspectionMode.current) {
        LaunchedEffect(Unit) { firstFocus.requestFocus() }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { paneTitle = title },
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(start = GUTTER, end = GUTTER, top = 8.dp, bottom = 24.dp),
        ) {
            Header(title = title, isNamed = spaceName != null, description = welcome.description, avatarData = avatarData)
            if (welcome.channels.isNotEmpty()) {
                Spacer(modifier = Modifier.height(28.dp))
                SectionHeading(text = stringResource(R.string.lattice_space_welcome_get_started))
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    welcome.channels.forEachIndexed { index, channel ->
                        ChannelRow(
                            channel = channel,
                            onClick = { onChannelClick(channel) },
                            modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        )
                    }
                }
            }
        }
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = GUTTER, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Button(
                text = stringResource(R.string.lattice_space_welcome_got_it),
                onClick = onGotItClick,
                size = ButtonSize.Medium,
                modifier = if (welcome.channels.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
    }
}

@Composable
private fun Header(title: String, isNamed: Boolean, description: String?, avatarData: AvatarData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(
            avatarData = avatarData,
            avatarType = AvatarType.Space(),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = ElementTheme.typography.fontHeadingMdBold.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em),
            color = ElementTheme.colors.textPrimary,
            fontStyle = FontStyle.Italic.takeIf { !isNamed },
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        if (description != null) {
            Text(
                text = description,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Small capitals in the secondary colour, and a thin rule after them, as What's new has its sections. */
@Composable
private fun SectionHeading(text: String) {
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
            color = ElementTheme.colors.textSecondary,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(ElementTheme.colors.borderDisabled),
        )
    }
}

/**
 * A channel: its emoji, or its `#` or speaker, in a rounded square, its title in bold and its name under it, and a
 * chevron, or a spinner while it is being joined. A failed join is said under the row.
 */
@Composable
private fun ChannelRow(channel: SpaceWelcomeChannel, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val isJoining = channel.joinAction == AsyncAction.Loading
    val joining = stringResource(R.string.lattice_space_welcome_joining)
    val secondary = channel.secondaryText()
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ROW_SHAPE)
                .background(ElementTheme.colors.bgSubtleSecondary)
                .border(1.dp, ElementTheme.colors.borderDisabled, ROW_SHAPE)
                .clickable(enabled = !isJoining, role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) {
                    if (isJoining) stateDescription = joining
                }
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ChannelSquare(emoji = channel.emoji, kind = channel.kind)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.title,
                    style = ElementTheme.typography.fontBodyLgMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ElementTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (secondary != null) {
                    Text(
                        text = secondary,
                        style = ElementTheme.typography.fontBodySmRegular,
                        color = ElementTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                if (isJoining) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = CompoundIcons.ChevronRight(),
                        contentDescription = null,
                        tint = ElementTheme.colors.iconSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        val failure = channel.joinAction as? AsyncAction.Failure
        if (failure != null) {
            Text(
                text = stringResource(
                    if (failure.error is JoinRoom.Failures.UnauthorizedJoin) {
                        R.string.lattice_space_welcome_join_failed_forbidden
                    } else {
                        R.string.lattice_space_welcome_join_failed
                    }
                ),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textCriticalPrimary,
                modifier = Modifier
                    .padding(start = 4.dp, end = 4.dp, top = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** The emoji as text, or the channel's `#` or speaker, in a 40 dp rounded square on a subtle surface. */
@Composable
private fun ChannelSquare(emoji: String?, kind: ChannelKind) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(SQUARE_SHAPE)
            .background(ElementTheme.colors.bgSubtlePrimary),
        contentAlignment = Alignment.Center,
    ) {
        if (emoji != null) {
            // Drawn as text; the title says what the row is.
            Text(
                text = emoji,
                style = TextStyle(fontSize = 20.sp, lineHeight = 24.sp),
                maxLines = 1,
                modifier = Modifier.clearAndSetSemantics { },
            )
        } else {
            Icon(
                imageVector = kind.imageVector(),
                contentDescription = null,
                tint = ElementTheme.colors.iconSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** `#hello` for a text channel, `Lounge · Voice channel` for a voice channel; null where the name is not known. */
@Composable
private fun SpaceWelcomeChannel.secondaryText(): String? = when (kind) {
    ChannelKind.Text -> name?.let { stringResource(R.string.lattice_space_welcome_text_channel, it) }
    ChannelKind.Voice -> if (name != null) {
        stringResource(R.string.lattice_space_welcome_voice_channel, name)
    } else {
        stringResource(R.string.lattice_space_welcome_voice_channel_unnamed)
    }
}

/** The handle of the sheet, on the sheet's own surface. */
@Composable
private fun SheetHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 32.dp, height = 4.dp)
                .background(ElementTheme.colors.iconQuaternary, RoundedCornerShape(2.dp)),
        )
    }
}

@Composable
private fun Hairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(ElementTheme.colors.borderDisabled),
    )
}

private val SHEET_SHAPE = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
private val ROW_SHAPE = RoundedCornerShape(12.dp)
private val SQUARE_SHAPE = RoundedCornerShape(10.dp)
private val GUTTER = 20.dp

@Preview(name = DAY_MODE_NAME, widthDp = 412, heightDp = 915, fontScale = 1f)
@Preview(name = NIGHT_MODE_NAME, uiMode = Configuration.UI_MODE_NIGHT_YES, widthDp = 412, heightDp = 915, fontScale = 1f)
@Composable
internal fun SpaceWelcomeViewPreview(@PreviewParameter(SpaceWelcomeStatePreviewParam::class) state: SpaceWelcomeState) = ElementPreview {
    // The sheet's window over a dimmed space.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .clip(SHEET_SHAPE)
                .background(ElementTheme.colors.bgCanvasDefaultLevel1),
        ) {
            SheetHandle()
            SpaceWelcomeView(
                welcome = state.welcome!!,
                spaceName = "Weather Station Builders",
                avatarData = AvatarData(id = "!harbour:example.org", name = "Weather Station Builders", size = AvatarSize.SpaceWelcome),
                onChannelClick = {},
                onGotItClick = {},
            )
        }
    }
}
