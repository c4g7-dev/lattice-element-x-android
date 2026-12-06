/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.intercomupdate.impl.R
import io.element.android.features.intercomupdate.impl.actionRes
import io.element.android.features.intercomupdate.impl.install.InstallHint
import io.element.android.features.intercomupdate.impl.logic.NotesBlock
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlights
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlightsParser
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import io.element.android.features.intercomupdate.impl.logic.ReleaseNotesText
import io.element.android.features.intercomupdate.impl.logic.plainText
import io.element.android.features.intercomupdate.impl.messageRes
import io.element.android.features.intercomupdate.impl.prompt.InterComUpdatePromptState.Mode
import io.element.android.features.intercomupdate.impl.prompt.InterComUpdatePromptState.Phase
import io.element.android.libraries.designsystem.components.lattice.OpenDialogs
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.OnLifecycleEvent
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList

/**
 * The update's dialog when the app is opened, as a card in Lattice's look ([UpdateCard]): the release that is
 * ready with the first lines of what is new, the update under way with its progress in the card, what went wrong
 * and what to do about it, and once after an update what is new.
 *
 * It only shows the updater's state and passes on what is tapped. Hiding it, or leaving the app, stops nothing:
 * the update is the updater's, which lives as long as the app does.
 */
@Composable
fun InterComUpdatePromptView(
    state: InterComUpdatePromptState,
    onOpenReleaseNotes: (String) -> Unit,
    onAllowInstallClick: () -> Unit,
    onOpenHintSettings: (InstallHint) -> Unit,
    modifier: Modifier = Modifier,
) {
    OnLifecycleEvent { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) state.eventSink(InterComUpdatePromptEvent.Resumed)
    }
    if (state.mode != Mode.Hidden) {
        // Lattice: a space's welcome screen does not open over the update's card or What's new.
        OpenDialogs.Track()
    }
    when (val mode = state.mode) {
        Mode.Hidden -> Unit
        is Mode.Offer -> UpdateCard(
            modifier = modifier,
            title = stringResource(R.string.dialog_intercom_update_title_ready, mode.versionName),
            onDismissRequest = { state.eventSink(InterComUpdatePromptEvent.Later) },
            primary = UpdateCardAction(
                text = stringResource(
                    if (mode.needsInstallPermission) R.string.dialog_intercom_update_action_allow else R.string.dialog_intercom_update_action_update
                ),
                onClick = { if (mode.needsInstallPermission) onAllowInstallClick() else state.eventSink(InterComUpdatePromptEvent.UpdateNow) },
            ),
            quiet = UpdateCardAction(stringResource(R.string.dialog_intercom_update_action_later)) { state.eventSink(InterComUpdatePromptEvent.Later) },
        ) {
            CardText(
                stringResource(
                    when {
                        mode.needsInstallPermission -> R.string.dialog_intercom_update_content_needs_permission
                        mode.isMetered -> R.string.dialog_intercom_update_content_metered_short
                        else -> R.string.dialog_intercom_update_content_short
                    }
                )
            )
            WhatsNewSummary(
                notes = mode.notes,
                onOpenWhatsNew = { state.eventSink(InterComUpdatePromptEvent.ShowWhatsNew) },
                onOpenReleasePage = { onOpenReleaseNotes(mode.releaseUrl) },
            )
        }
        is Mode.Progress -> UpdateCard(
            modifier = modifier,
            title = stringResource(R.string.dialog_intercom_update_title_updating, mode.versionName),
            isBusy = true,
            onDismissRequest = { state.eventSink(InterComUpdatePromptEvent.Hide) },
            quiet = UpdateCardAction(stringResource(R.string.dialog_intercom_update_action_hide)) { state.eventSink(InterComUpdatePromptEvent.Hide) },
        ) {
            val phase = mode.phase
            UpdateCardProgress(progress = (phase as? Phase.Downloading)?.progress)
            CardText(
                when (phase) {
                    Phase.Starting -> stringResource(R.string.dialog_intercom_update_progress_starting_short)
                    is Phase.Downloading -> phase.progress
                        ?.let { stringResource(R.string.dialog_intercom_update_progress_downloading_short, (it * 100).toInt()) }
                        ?: stringResource(R.string.dialog_intercom_update_progress_starting_short)
                    Phase.Installing -> stringResource(R.string.dialog_intercom_update_progress_installing_short)
                    Phase.AwaitingConfirmation -> stringResource(R.string.dialog_intercom_update_progress_confirm)
                }
            )
            if (phase != Phase.AwaitingConfirmation) CardText(stringResource(R.string.dialog_intercom_update_progress_hint), isQuiet = true)
        }
        is Mode.Failed -> {
            val hint = mode.hint
            val action = hint?.actionRes()
            val retry = UpdateCardAction(stringResource(R.string.screen_intercom_update_action_retry)) {
                state.eventSink(InterComUpdatePromptEvent.UpdateNow)
            }
            UpdateCard(
                modifier = modifier,
                title = stringResource(R.string.notification_intercom_update_failed_title),
                onDismissRequest = { state.eventSink(InterComUpdatePromptEvent.Hide) },
                // Where there is something to do first, that is the way on, and trying again comes second.
                primary = if (hint != null && action != null) UpdateCardAction(stringResource(action)) { onOpenHintSettings(hint) } else retry,
                secondary = retry.takeIf { hint != null && action != null },
                quiet = UpdateCardAction(stringResource(CommonStrings.action_close)) { state.eventSink(InterComUpdatePromptEvent.Hide) },
            ) {
                CardText(stringResource(mode.error.messageRes()))
                if (hint != null) CardText(stringResource(hint.messageRes()), isQuiet = true)
            }
        }
        is Mode.WhatsNew -> WhatsNewDialog(
            modifier = modifier,
            content = mode.content,
            onToggleEarlier = { state.eventSink(InterComUpdatePromptEvent.ToggleEarlier(it)) },
            onOpenReleaseNotes = { onOpenReleaseNotes(mode.content.releaseUrl) },
            onDismiss = { state.eventSink(InterComUpdatePromptEvent.DismissWhatsNew) },
        )
    }
}

@Composable
private fun CardText(text: String, isQuiet: Boolean = false) {
    Text(
        text = text,
        style = if (isQuiet) ElementTheme.typography.fontBodySmRegular else ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

/**
 * What is new, short: the first [SUMMARY_LINES] highlights of the newest release, or of notes without highlights their
 * first points, a line or two each; and "What's new ›" for "What's new" of every release the update brings.
 */
@Composable
private fun WhatsNewSummary(notes: ImmutableList<ReleaseNote>, onOpenWhatsNew: () -> Unit, onOpenReleasePage: () -> Unit) {
    if (notes.isEmpty()) {
        UpdateCardLink(text = stringResource(R.string.screen_intercom_update_action_open_release), onClick = onOpenReleasePage)
        return
    }
    val summary = remember(notes) { whatsNewSummary(notes) }
    // Spaced as the card spaces what it holds.
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            summary.forEach { line ->
                Text(
                    text = "•  $line",
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        UpdateCardLink(text = stringResource(R.string.dialog_intercom_update_action_whats_new), onClick = onOpenWhatsNew)
    }
}

/**
 * The first points of the newest release's notes as plain lines: its highlights, each its title and sentence; without
 * highlights the items of its list; without a list, its first paragraphs.
 */
internal fun whatsNewSummary(notes: List<ReleaseNote>, lines: Int = SUMMARY_LINES): List<String> {
    val newest = notes.firstOrNull()?.notes.orEmpty()
    val highlights = ReleaseHighlightsParser.parse(newest) as? ReleaseHighlights.Highlights
    if (highlights != null) {
        return highlights.items.take(lines).map { item ->
            val sentence = item.text.plainText().trim()
            if (sentence.isEmpty()) item.title else "${item.title}${if (item.title.last() in ".!?…") "" else "."} $sentence"
        }
    }
    val blocks = ReleaseNotesText.parse(newest)
    val points = blocks.filterIsInstance<NotesBlock.Bullet>().filter { it.level == 0 }
    return points.ifEmpty { blocks.filterIsInstance<NotesBlock.Paragraph>() }
        .map { block -> block.spans.joinToString("") { it.text }.trim() }
        .filter { it.isNotEmpty() }
        .take(lines)
}

private const val SUMMARY_LINES = 3

@PreviewsDayNight
@Composable
internal fun InterComUpdatePromptViewPreview(
    @PreviewParameter(InterComUpdatePromptStatePreviewParam::class) state: InterComUpdatePromptState,
) = ElementPreview {
    InterComUpdatePromptView(
        state = state,
        onOpenReleaseNotes = {},
        onAllowInstallClick = {},
        onOpenHintSettings = {},
    )
}
