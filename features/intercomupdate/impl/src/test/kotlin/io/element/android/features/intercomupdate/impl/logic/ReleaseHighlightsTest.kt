/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

import com.google.common.truth.Truth.assertThat
import io.element.android.features.intercomupdate.impl.logic.HighlightCategory.Fixed
import io.element.android.features.intercomupdate.impl.logic.HighlightCategory.Improved
import io.element.android.features.intercomupdate.impl.logic.HighlightCategory.New
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlightsParser.CHANGE_MAX_LENGTH
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlightsParser.HIGHLIGHT
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlightsParser.firstSentenceLength
import io.element.android.features.intercomupdate.impl.logic.ReleaseHighlightsParser.parse
import org.junit.Test

/** The cases of the desktop's `releaseHighlights.test.ts`, so that both apps read the same notes the same way. */
class ReleaseHighlightsTest {
    private val picture = "https://raw.githubusercontent.com/c4g7-dev/InterCom/android-v26.11.1-intercom.20/docs/images/android-roles.png"

    /** A section of the changelog as the spec writes it. */
    private val section = listOf(
        "![The member list with roles]($picture)",
        "",
        "<sub>The real list with made-up people.</sub>",
        "",
        "### Highlights",
        "",
        "- New · **Roles with colours.** Names take the colour of a member's highest role.",
        "- New · **Roles in the member list.** Admins and moderators get groups of their own.",
        "- Improved · **Smoother screen share for big calls.** The server's budget is shared fairly.",
        "- Fixed · **The tray at login.** Lattice no longer opens its window after an update.",
        "",
        "### Details",
        "",
        "- **Roles.** The long bullet, as today. It says much more.",
        "- New · **Not a highlight.** It is under Details.",
    ).joinToString("\n")

    private fun text(text: String) = listOf(NotesSpan(text))

    @Test
    fun `reads the highlights of a section in the order they come, each in its category`() {
        assertThat(parse(section)).isEqualTo(
            ReleaseHighlights.Highlights(
                listOf(
                    ReleaseHighlight(New, "Roles with colours", text("Names take the colour of a member's highest role.")),
                    ReleaseHighlight(New, "Roles in the member list", text("Admins and moderators get groups of their own.")),
                    ReleaseHighlight(Improved, "Smoother screen share for big calls", text("The server's budget is shared fairly.")),
                    ReleaseHighlight(Fixed, "The tray at login", text("Lattice no longer opens its window after an update.")),
                )
            )
        )
    }

    @Test
    fun `matches the spec's line exactly - the three categories in English, a middle dot, a bold title`() {
        assertThat(HIGHLIGHT.matchEntire("- Fixed · **A.** B.")?.groupValues?.drop(1)).containsExactly("Fixed", "A.", "B.").inOrder()
        assertThat(HIGHLIGHT.matchEntire("- Improved · **Only a title.**")?.groupValues?.drop(1)).containsExactly("Improved", "Only a title.", "").inOrder()
        listOf(
            "- new · **Lower case.** No.",
            "- Added · **Another category.** No.",
            "- New - **A hyphen, not a middle dot.** No.",
            "- New · Roles with colours. No bold title.",
            "* New · **Another bullet.** No.",
            "  - New · **Indented.** No.",
            "- Neu · **Übersetzt.** Nein.",
        ).forEach { line ->
            assertThat(HIGHLIGHT.matches(line)).isFalse()
        }
    }

    @Test
    fun `leaves out the lines that do not match, and keeps marks in the sentence`() {
        val notes = listOf(
            "### Highlights",
            "",
            "- New · **Roles.** Set with `/role` or in *Settings*.",
            "- Something else entirely.",
            "- Changed · **Not a category.** Left out.",
            "Some words that are no item.",
            "- Fixed · **[Linked title](https://example.org).** See [the docs](https://example.org/docs).",
        ).joinToString("\n")
        assertThat(parse(notes)).isEqualTo(
            ReleaseHighlights.Highlights(
                listOf(
                    ReleaseHighlight(
                        category = New,
                        title = "Roles",
                        text = listOf(
                            NotesSpan("Set with "),
                            NotesSpan("/role", code = true),
                            NotesSpan(" or in "),
                            NotesSpan("Settings", emphasis = true),
                            NotesSpan("."),
                        ),
                    ),
                    // A link is its text.
                    ReleaseHighlight(Fixed, "Linked title", text("See the docs.")),
                )
            )
        )
    }

    @Test
    fun `joins a highlight that goes on over several lines, as the changelog wraps them`() {
        val notes = listOf(
            "### Highlights",
            "",
            "- Improved · **Smoother screen share for big calls.** The server's budget is shared",
            "  fairly between the people who watch.",
            "- Fixed · **Only a title.**",
        ).joinToString("\n")
        assertThat(parse(notes)).isEqualTo(
            ReleaseHighlights.Highlights(
                listOf(
                    ReleaseHighlight(
                        Improved,
                        "Smoother screen share for big calls",
                        text("The server's budget is shared fairly between the people who watch."),
                    ),
                    ReleaseHighlight(Fixed, "Only a title", emptyList()),
                )
            )
        )
    }

    @Test
    fun `leaves out the items under a highlight, and a title closed by a colon is shown without it`() {
        val notes = listOf(
            "### Highlights",
            "- New · **Roles:** Names in colour.",
            "  - Under the highlight, not one.",
            "  and not carried on either.",
            "- Fixed · **The tray.** Quiet at login.",
        ).joinToString("\n")
        val shown = parse(notes) as ReleaseHighlights.Highlights
        assertThat(shown.items.map { it.title }).containsExactly("Roles", "The tray").inOrder()
        assertThat(shown.items.first().text).isEqualTo(text("Names in colour."))
    }

    @Test
    fun `reads the highlights only up to the next heading, and never what is under Details`() {
        val notes = listOf(
            "### Highlights",
            "- New · **Shown.** Yes.",
            "### Details",
            "- New · **Under Details.** No.",
            "### Highlights",
            "- New · **A second list, after Details.** No.",
        ).joinToString("\n")
        val shown = parse(notes)
        assertThat(shown).isInstanceOf(ReleaseHighlights.Highlights::class.java)
        assertThat((shown as ReleaseHighlights.Highlights).items.map { it.title }).containsExactly("Shown")

        val another = listOf("### Highlights", "- New · **Shown.** Yes.", "### More", "- New · **Not shown.** No.").joinToString("\n")
        assertThat((parse(another) as ReleaseHighlights.Highlights).items.map { it.title }).containsExactly("Shown")
    }

    @Test
    fun `needs the heading as the spec writes it`() {
        listOf("## Highlights", "#### Highlights", "### Highlights of the release", "### highlights").forEach { heading ->
            assertThat(parse("$heading\n\n- New · **Roles.** Colours.")).isInstanceOf(ReleaseHighlights.Changes::class.java)
        }
        assertThat(parse("### Highlights  \n\n- New · **Roles.** Colours.")).isInstanceOf(ReleaseHighlights.Highlights::class.java)
    }

    @Test
    fun `does not read lists in code blocks`() {
        val notes = listOf("```md", "### Highlights", "- New · **In code.** No.", "```", "- **A change.**").joinToString("\n")
        assertThat(parse(notes)).isEqualTo(ReleaseHighlights.Changes(listOf(ReleaseChange("A change", emptyList()))))
    }

    @Test
    fun `a section without highlights gives the bold lead and the first sentence of each bullet`() {
        val notes = listOf(
            "![A picture](https://example.org/a.png)",
            "",
            "<sub>Its caption.</sub>",
            "",
            "- **Voice activity or push to talk.** Settings → Voice & Video and the call's audio settings",
            "  have the same voice settings. A change in one shows in the other.",
            "  - **Voice activity** (the default) sends the microphone only while you speak.",
            "- **Noise suppression Off, Standard or Strong.** *Strong* is RNNoise 0.2, which takes out",
            "  keyboards, fans and voices in the background. It runs in a worker of its own.",
            "- **Toasts go under a dialog or menu of the call**, as under the app's own dialogs.",
            "- **A tidier update card:** a title that is never cut off, e.g. on a small screen. And more.",
            "- Started in the tray at login, Lattice stays there. It installs an update on launch.",
            "",
            "Checked: the unit tests. Not checked: the app was not started.",
        ).joinToString("\n")
        assertThat(parse(notes)).isEqualTo(
            ReleaseHighlights.Changes(
                listOf(
                    ReleaseChange(
                        "Voice activity or push to talk",
                        text("Settings → Voice & Video and the call's audio settings have the same voice settings."),
                    ),
                    ReleaseChange(
                        "Noise suppression Off, Standard or Strong",
                        listOf(
                            NotesSpan("Strong", emphasis = true),
                            NotesSpan(" is RNNoise 0.2, which takes out keyboards, fans and voices in the background."),
                        ),
                    ),
                    ReleaseChange("Toasts go under a dialog or menu of the call", text("As under the app's own dialogs.")),
                    ReleaseChange("A tidier update card", text("A title that is never cut off, e.g. on a small screen.")),
                    ReleaseChange(null, text("Started in the tray at login, Lattice stays there.")),
                )
            )
        )
    }

    @Test
    fun `a section without highlights stops at Details too, and notes without bullets give nothing`() {
        assertThat(parse("- **Before.** Yes.\n\n### Details\n\n- **After.** No.")).isEqualTo(
            ReleaseHighlights.Changes(listOf(ReleaseChange("Before", text("Yes."))))
        )
        assertThat(parse("Just a paragraph.\n\n| a | b |\n| --- | --- |")).isEqualTo(ReleaseHighlights.Changes(emptyList()))
        assertThat(parse("")).isEqualTo(ReleaseHighlights.Changes(emptyList()))
    }

    @Test
    fun `falls back to the bullets when the Highlights list has none that match`() {
        val notes = listOf("### Highlights", "", "- **Roles with colours.** A line without its category.").joinToString("\n")
        assertThat(parse(notes)).isEqualTo(
            ReleaseHighlights.Changes(listOf(ReleaseChange("Roles with colours", text("A line without its category."))))
        )
    }

    @Test
    fun `cuts a long first sentence at a word`() {
        val long = "- **Lattice Server**, your own server ${"with many parts ".repeat(20)}and an end. Then more."
        val item = (parse(long) as ReleaseHighlights.Changes).items.single()
        assertThat(item.title).isEqualTo("Lattice Server")
        val text = item.text.plainText()
        // At the last space before the limit.
        assertThat(text).isEqualTo("Your own server ${"with many parts ".repeat(11)}with…")
        assertThat(text.length).isAtMost(CHANGE_MAX_LENGTH + 1)
    }

    @Test
    fun `a long sentence without a space to cut at is cut at the limit`() {
        val item = (parse("- ${"x".repeat(300)}") as ReleaseHighlights.Changes).items.single()
        assertThat(item.title).isNull()
        assertThat(item.text.plainText()).isEqualTo("x".repeat(CHANGE_MAX_LENGTH) + "…")
    }

    @Test
    fun `HTML is taken out and its entities read, but words in angle brackets stay`() {
        val notes = "### Highlights\n- New · **Tom &amp; Jerry<br>.** Shown in <b>Lattice</b> <version> &lt;3."
        val item = (parse(notes) as ReleaseHighlights.Highlights).items.single()
        assertThat(item.title).isEqualTo("Tom & Jerry")
        assertThat(item.text.plainText()).isEqualTo("Shown in Lattice <version> <3.")
    }

    @Test
    fun `a sentence ends at a full stop, question or exclamation mark that a new sentence follows`() {
        assertThat(firstSentenceLength("One. Two.")).isEqualTo(4)
        assertThat(firstSentenceLength("Is it? Yes.")).isEqualTo(6)
        assertThat(firstSentenceLength("He said \"go.\" Then left.")).isEqualTo(13)
        assertThat(firstSentenceLength("Only one sentence.")).isEqualTo(18)
        assertThat(firstSentenceLength("No mark at all")).isEqualTo(14)
    }

    @Test
    fun `a sentence goes on over versions, abbreviations, lower case and code`() {
        assertThat(firstSentenceLength("Based on 1.12.36 and 0.29.0. Next.")).isEqualTo(28)
        assertThat(firstSentenceLength("Keys, e.g. F13, work. Next.")).isEqualTo(21)
        assertThat(firstSentenceLength("Ends with etc. and then. Next.")).isEqualTo(24)
        assertThat(firstSentenceLength("Run it. Not code.") { it == 6 }).isEqualTo(17)
    }
}
