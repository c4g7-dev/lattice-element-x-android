/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.painter.Painter
import io.element.android.features.intercomupdate.impl.logic.HighlightCategory
import io.element.android.features.intercomupdate.impl.logic.NotesSpan
import io.element.android.features.intercomupdate.impl.logic.ReleaseDates
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlights
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlightsParser
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import io.element.android.features.intercomupdate.impl.logic.ReleaseSelector
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.time.ZoneId
import java.util.Locale

/** The sections of "What's new": the highlights' three, or "What changed" for notes without highlights. */
enum class WhatsNewCategory { New, Improved, Fixed, Changes }

/** One item: a title in bold and a sentence under it. */
@Immutable
data class WhatsNewItem(
    /** Null for a change of older notes that has no bold lead: the sentence stands alone. */
    val title: String?,
    val text: ImmutableList<NotesSpan>,
)

/** One section, under a heading in its colour. */
@Immutable
data class WhatsNewSection(val category: WhatsNewCategory, val items: ImmutableList<WhatsNewItem>)

/** A release between the one installed before and the newest one shown, under a row that opens it. */
@Immutable
data class WhatsNewRelease(
    /** e.g. `26.11.1-intercom.19`. */
    val versionName: String,
    val sections: ImmutableList<WhatsNewSection>,
    val isExpanded: Boolean,
)

/** The picture over "What's new": the one the app was built with, never one from the network. */
@Immutable
data class WhatsNewPicture(
    /** What the picture shows, the alt text of the release's notes. */
    val alt: String,
    val painter: Painter,
)

/** What "What's new" shows. */
@Immutable
data class WhatsNewContent(
    /** The newest release shown, e.g. `26.11.1-intercom.20`. */
    val versionName: String,
    /** The day it was published, ready to show; null where that is not known. */
    val date: String?,
    /** Its picture; without one a band with Lattice's mark. */
    val picture: WhatsNewPicture?,
    /** Its sections, empty ones left out. */
    val sections: ImmutableList<WhatsNewSection>,
    /** The releases before it that the update brought too, newest first. */
    val earlier: ImmutableList<WhatsNewRelease>,
    /** "Full release notes": the newest release's page on GitHub. */
    val releaseUrl: String,
)

/**
 * The sections of a release's notes (the Markdown of its GitHub release): its highlights under New, Improved and
 * Fixed, in that order, empty ones left out; or for notes without highlights a lead and a sentence of each bullet under
 * "What changed". See [ReleaseHighlightsParser].
 */
fun whatsNewSections(markdown: String): ImmutableList<WhatsNewSection> {
    return when (val read = ReleaseHighlightsParser.parse(markdown)) {
        is ReleaseHighlights.Changes -> listOfNotNull(
            read.items
                .map { WhatsNewItem(it.title, it.text.toImmutableList()) }
                .takeIf { it.isNotEmpty() }
                ?.let { WhatsNewSection(WhatsNewCategory.Changes, it.toImmutableList()) }
        )
        is ReleaseHighlights.Highlights -> HighlightCategory.entries.mapNotNull { category ->
            read.items
                .filter { it.category == category }
                .map { WhatsNewItem(it.title, it.text.toImmutableList()) }
                .takeIf { it.isNotEmpty() }
                ?.let { WhatsNewSection(category.toWhatsNewCategory(), it.toImmutableList()) }
        }
    }.toImmutableList()
}

private fun HighlightCategory.toWhatsNewCategory() = when (this) {
    HighlightCategory.New -> WhatsNewCategory.New
    HighlightCategory.Improved -> WhatsNewCategory.Improved
    HighlightCategory.Fixed -> WhatsNewCategory.Fixed
}

/**
 * "What's new" for [notes], newest first: the newest is shown with [picture], the others are rows, open where their
 * version is among [expanded]. Null without notes.
 */
fun whatsNewContent(
    notes: List<ReleaseNote>,
    picture: WhatsNewPicture?,
    expanded: Set<String> = emptySet(),
    locale: Locale = Locale.getDefault(),
    zone: ZoneId = ZoneId.systemDefault(),
): WhatsNewContent? {
    val newest = notes.firstOrNull() ?: return null
    return WhatsNewContent(
        versionName = newest.versionName,
        date = ReleaseDates.format(newest.publishedAt, locale, zone),
        picture = picture,
        sections = whatsNewSections(newest.notes),
        earlier = notes.drop(1).map { note ->
            WhatsNewRelease(note.versionName, whatsNewSections(note.notes), isExpanded = note.versionName in expanded)
        }.toImmutableList(),
        releaseUrl = ReleaseSelector.releasePage(newest.versionName, newest.releaseUrl),
    )
}
