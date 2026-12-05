/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

class ReleaseDatesTest {
    private val utc = ZoneOffset.UTC

    @Test
    fun `in English the day comes first, whatever the country`() {
        assertThat(ReleaseDates.format("2026-12-05T18:04:11Z", Locale.UK, utc)).isEqualTo("5 December 2026")
        assertThat(ReleaseDates.format("2026-12-05T18:04:11Z", Locale.US, utc)).isEqualTo("5 December 2026")
        assertThat(ReleaseDates.format("2026-01-21T08:00:00Z", Locale.ENGLISH, utc)).isEqualTo("21 January 2026")
    }

    @Test
    fun `in another language the day is written as that language writes it`() {
        assertThat(ReleaseDates.format("2026-12-05T18:04:11Z", Locale.GERMANY, utc)).isEqualTo("5. Dezember 2026")
        assertThat(ReleaseDates.format("2026-12-05T18:04:11Z", Locale.FRANCE, utc)).isEqualTo("5 décembre 2026")
    }

    @Test
    fun `the day is the one of the phone's time zone`() {
        val lateInTheEvening = "2026-12-05T23:30:00Z"
        assertThat(ReleaseDates.format(lateInTheEvening, Locale.UK, ZoneId.of("Europe/Berlin"))).isEqualTo("6 December 2026")
        assertThat(ReleaseDates.format(lateInTheEvening, Locale.UK, ZoneId.of("America/New_York"))).isEqualTo("5 December 2026")
        // A time with its own offset is read as the same moment.
        assertThat(ReleaseDates.format("2026-12-06T00:30:00+01:00", Locale.UK, utc)).isEqualTo("5 December 2026")
    }

    @Test
    fun `an unknown or unreadable time gives no day`() {
        assertThat(ReleaseDates.format(null, Locale.UK, utc)).isNull()
        assertThat(ReleaseDates.format("", Locale.UK, utc)).isNull()
        assertThat(ReleaseDates.format("yesterday", Locale.UK, utc)).isNull()
        assertThat(ReleaseDates.format("2026-12-05", Locale.UK, utc)).isNull()
        assertThat(ReleaseDates.format("2026-13-45T99:00:00Z", Locale.UK, utc)).isNull()
    }
}
