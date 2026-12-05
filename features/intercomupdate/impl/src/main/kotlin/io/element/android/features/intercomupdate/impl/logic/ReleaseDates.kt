/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

import io.element.android.libraries.core.extensions.runCatchingExceptions
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The day a release was published, as "What's new" writes it under its title. */
object ReleaseDates {
    private val isoTime = Regex("""^\d{4}-\d{2}-\d{2}T""")
    private val english = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)

    /**
     * The day of [publishedAt] (GitHub's time, e.g. `2026-12-05T18:04:11Z`) in [zone], e.g. "5 December 2026": in
     * English as Lattice writes it, the day first, whatever the country; in another language as it writes a date.
     * Null where the time is not known or cannot be read.
     */
    fun format(publishedAt: String?, locale: Locale = Locale.getDefault(), zone: ZoneId = ZoneId.systemDefault()): String? {
        if (publishedAt == null || !isoTime.containsMatchIn(publishedAt)) return null
        val day = runCatchingExceptions { OffsetDateTime.parse(publishedAt).atZoneSameInstant(zone).toLocalDate() }.getOrNull() ?: return null
        val formatter = if (locale.language == Locale.ENGLISH.language) english else DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
        return day.format(formatter)
    }
}
