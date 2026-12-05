/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import com.google.common.truth.Truth.assertThat
import io.element.android.features.intercomupdate.impl.logic.NotesSpan
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import java.time.ZoneOffset
import java.util.Locale

class WhatsNewContentTest {
    private fun item(title: String?, text: String) = WhatsNewItem(title, persistentListOf(NotesSpan(text)))

    @Test
    fun `the highlights are shown under New, Improved and Fixed in that order, and empty sections are left out`() {
        val sections = whatsNewSections(
            """
            ### Highlights
            - Fixed · **The tray.** Quiet at login.
            - New · **Roles.** In colour.
            - Fixed · **A gap.** Gone.
            """.trimIndent()
        )
        assertThat(sections).containsExactly(
            WhatsNewSection(WhatsNewCategory.New, persistentListOf(item("Roles", "In colour."))),
            WhatsNewSection(WhatsNewCategory.Fixed, persistentListOf(item("The tray", "Quiet at login."), item("A gap", "Gone."))),
        ).inOrder()
    }

    @Test
    fun `notes without highlights are one section, What changed, and notes without bullets none`() {
        assertThat(whatsNewSections("- **Deafen** in calls.\n- The app updates itself. It asks first.")).containsExactly(
            WhatsNewSection(WhatsNewCategory.Changes, persistentListOf(item("Deafen", "In calls."), item(null, "The app updates itself."))),
        )
        assertThat(whatsNewSections("Only a paragraph.")).isEmpty()
    }

    @Test
    fun `the newest release is shown, those it skipped are rows, open where asked`() {
        val notes = listOf(
            ReleaseNote("26.11.1-intercom.20", 2_026_110_140, "- twenty", publishedAt = "2026-12-05T18:04:11Z"),
            ReleaseNote("26.11.1-intercom.19", 2_026_110_139, "- nineteen", publishedAt = "2026-11-28T10:00:00Z"),
            ReleaseNote("26.11.1-intercom.18", 2_026_110_138, "### Highlights\n- Improved · **Calls.** Faster."),
        )
        val content = whatsNewContent(notes, picture = null, expanded = setOf("26.11.1-intercom.18"), locale = Locale.UK, zone = ZoneOffset.UTC)
        assertThat(content?.versionName).isEqualTo("26.11.1-intercom.20")
        assertThat(content?.date).isEqualTo("5 December 2026")
        assertThat(content?.sections?.single()?.items).containsExactly(item(null, "twenty"))
        assertThat(content?.earlier?.map { it.versionName to it.isExpanded }).containsExactly(
            "26.11.1-intercom.19" to false,
            "26.11.1-intercom.18" to true,
        ).inOrder()
        assertThat(content?.earlier?.last()?.sections?.single()?.category).isEqualTo(WhatsNewCategory.Improved)
        assertThat(content?.releaseUrl).isEqualTo("https://github.com/c4g7-dev/InterCom/releases/tag/android-v26.11.1-intercom.20")
        assertThat(whatsNewContent(emptyList(), picture = null)).isNull()
    }
}
