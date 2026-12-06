/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BundledPictureTest {
    @Test
    fun `the note says which release's picture the app was built with, as the build writes it`() {
        val note = """{"version":"26.11.1-intercom.20","file":"android-roles-timeline.png","alt":"A conversation under Today: Ada's name in red"}"""
        val picture = BundledPicture.read(note)
        assertThat(picture).isEqualTo(BundledPicture("26.11.1-intercom.20", "android-roles-timeline.png", "A conversation under Today: Ada's name in red"))
        assertThat(picture?.path).isEqualTo("whats-new/android-roles-timeline.png")
        // Quotes and other marks in the alt text, as the build escapes them; without one the alt text is empty.
        assertThat(BundledPicture.read("""{"version":"26.11.1-intercom.20","file":"a.PNG","alt":"\"Got it\" \\ done\n"}""")?.alt)
            .isEqualTo("\"Got it\" \\ done")
        assertThat(BundledPicture.read("""{"version":"26.11.1-intercom.20","file":"a.webp"}""")?.alt).isEmpty()
        // The label of the versions from 26.11.1-lattice.21 on.
        assertThat(BundledPicture.read("""{"version":"26.11.1-lattice.21","file":"a.png","alt":"A"}"""))
            .isEqualTo(BundledPicture("26.11.1-lattice.21", "a.png", "A"))
        assertThat(BundledPicture("26.11.1-lattice.21", "a.png", "A").forRelease("26.11.1-intercom.21")).isNull()
    }

    @Test
    fun `a note that is not as the build writes it gives no picture`() {
        listOf(
            "",
            "not json",
            "{}",
            """{"version":"26.11.1-intercom.20"}""",
            """{"version":"26.11.1","file":"a.png","alt":""}""",
            """{"version":"latest","file":"a.png","alt":""}""",
            """{"version":"26.11.1-element.21","file":"a.png","alt":""}""",
            """{"version":"26.11.1-intercom.20","file":"../secrets.png","alt":""}""",
            """{"version":"26.11.1-intercom.20","file":"brand/lattice.png","alt":""}""",
            """{"version":"26.11.1-intercom.20","file":"logo.svg","alt":""}""",
            """{"version":"26.11.1-intercom.20","file":".hidden.png","alt":""}""",
        ).forEach { note ->
            assertThat(BundledPicture.read(note)).isNull()
        }
    }

    @Test
    fun `the picture is shown only over the notes of the release the app was built as`() {
        val picture = BundledPicture("26.11.1-intercom.20", "android-roles-timeline.png", "Roles")
        assertThat(picture.forRelease("26.11.1-intercom.20")).isEqualTo(picture)
        // A release that was skipped, or an update that is offered and not installed yet: the band instead.
        assertThat(picture.forRelease("26.11.1-intercom.19")).isNull()
        assertThat(picture.forRelease("26.11.1-intercom.21")).isNull()
    }
}
