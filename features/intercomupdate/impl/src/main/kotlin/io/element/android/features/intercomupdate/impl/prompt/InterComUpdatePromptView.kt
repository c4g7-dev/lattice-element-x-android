/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import io.element.android.features.intercomupdate.impl.logic.ReleaseNotesText
import io.element.android.features.intercomupdate.impl.messageRes
import io.element.android.features.intercomupdate.impl.prompt.InterComUpdatePromptState.Mode
import io.element.android.features.intercomupdate.impl.prompt.InterComUpdatePromptState.Phase
import io.element.android.features.intercomupdate.impl.ui.ReleaseNoteView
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
            WhatsNew(notes = mode.notes, onOpenReleasePage = { onOpenReleaseNotes(mode.releaseUrl) })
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
        is Mode.WhatsNew -> UpdateCard(
            modifier = modifier,
            title = stringResource(R.string.screen_intercom_update_whats_new_title, mode.versionName),
            onDismissRequest = { state.eventSink(InterComUpdatePromptEvent.DismissWhatsNew) },
            primary = UpdateCardAction(stringResource(CommonStrings.action_ok)) { state.eventSink(InterComUpdatePromptEvent.DismissWhatsNew) },
        ) {
            AllNotes(mode.notes)
        }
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
 * What is new, short: the first [SUMMARY_LINES] points of the newest release, a line or two each, and "More" for
 * the notes of every release the update brings, with the way to the release's page.
 */
@Composable
private fun WhatsNew(notes: ImmutableList<ReleaseNote>, onOpenReleasePage: () -> Unit) {
    if (notes.isEmpty()) {
        UpdateCardLink(text = stringResource(R.string.screen_intercom_update_action_open_release), onClick = onOpenReleasePage)
        return
    }
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    // Spaced as the card spaces what it holds.
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.dialog_intercom_update_whats_new),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
        )
        if (isExpanded) {
            AllNotes(notes)
            UpdateCardLink(text = stringResource(R.string.screen_intercom_update_action_open_release), onClick = onOpenReleasePage)
        } else {
            val summary = remember(notes) { whatsNewSummary(notes) }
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
        }
        UpdateCardLink(
            text = stringResource(if (isExpanded) R.string.dialog_intercom_update_action_less else R.string.dialog_intercom_update_action_more),
            onClick = { isExpanded = !isExpanded },
        )
    }
}

@Composable
private fun AllNotes(notes: ImmutableList<ReleaseNote>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 320.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        notes.forEach { note -> ReleaseNoteView(note = note, showVersion = notes.size > 1) }
    }
}

/** The first points of the newest release's notes as plain lines; without any point, its first paragraphs. */
internal fun whatsNewSummary(notes: List<ReleaseNote>, lines: Int = SUMMARY_LINES): List<String> {
    val blocks = ReleaseNotesText.parse(notes.firstOrNull()?.notes.orEmpty())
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
