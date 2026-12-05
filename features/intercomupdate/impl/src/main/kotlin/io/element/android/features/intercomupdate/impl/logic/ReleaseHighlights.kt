/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

/** The sections of a release's highlights, in the order "What's new" shows them. */
enum class HighlightCategory { New, Improved, Fixed }

/** One item of a release's highlights. */
data class ReleaseHighlight(
    val category: HighlightCategory,
    /** As plain text, without its closing full stop. */
    val title: String,
    /** The sentence under the title; empty where there is none. */
    val text: List<NotesSpan>,
)

/** One item of the notes of a release without highlights: a bullet's lead and first sentence. */
data class ReleaseChange(
    /** The bullet's bold lead, as plain text without its closing full stop or colon; null where it has none. */
    val title: String?,
    /** The first sentence after the lead (of the whole bullet where it has none). */
    val text: List<NotesSpan>,
)

/** What "What's new" shows of a release's notes. */
sealed interface ReleaseHighlights {
    data class Highlights(val items: List<ReleaseHighlight>) : ReleaseHighlights
    data class Changes(val items: List<ReleaseChange>) : ReleaseHighlights
}

/**
 * What "What's new" shows of a release's notes: the short list under its `### Highlights`, or, for a release without
 * one, the bold lead and the first sentence of each of its bullets. The rules are those of the desktop app
 * (`releaseHighlights.ts` of the web app's components, spec "Lattice What's new, v2"), so that both show the same
 * items of the same notes:
 * - A highlight is a list item under `### Highlights`, up to the next heading, that matches [HIGHLIGHT]:
 *   `- <New|Improved|Fixed> · **<Title.>** <One sentence.>`, its lines joined with a space where it goes on over
 *   several. Items that do not match, and items under an item, are left out.
 * - `### Details` and everything after it are never shown.
 * - Without highlights (or with none that match), every bullet of the notes at the left edge before `### Details`
 *   is an item: its bold lead is the title, and the first sentence of what follows the text under it, at most
 *   [CHANGE_MAX_LENGTH] characters, cut at a word and ended with "…" where it is longer.
 * - A title is shown without its closing full stop or colon.
 *
 * As everywhere in the notes, nothing is interpreted beyond text: HTML is taken out, pictures are left out and a link
 * is its text.
 */
object ReleaseHighlightsParser {
    /** A highlight, once its lines are joined. */
    val HIGHLIGHT = Regex("""^- (New|Improved|Fixed) · \*\*(.+?)\*\*\s*(.*)$""")

    /** The most of a sentence of a release without highlights that is shown; a longer one is cut at a word. */
    const val CHANGE_MAX_LENGTH = 200

    /** The most of a release's notes that is read. */
    const val NOTES_MAX_LENGTH = 20_000

    private val categories = mapOf("New" to HighlightCategory.New, "Improved" to HighlightCategory.Improved, "Fixed" to HighlightCategory.Fixed)
    private val highlightsHeading = Regex("""^###[ \t]+Highlights[ \t]*$""")
    private val detailsHeading = Regex("""^###[ \t]+Details[ \t]*$""")
    private val anyHeading = Regex("""^\s{0,3}#{1,6}[ \t]""")
    private val fence = Regex("""^\s{0,3}(```|~~~)""")

    /** An item of a list at the left edge: the items of the changelog's own lists. */
    private val bullet = Regex("""^[-*+][ \t]+\S""")

    /** An item of a list under an item. */
    private val nestedItem = Regex("""^\s+(?:[-*+]|\d{1,9}[.)])[ \t]""")

    /** A bold lead: `**Lead.** what follows`. */
    private val lead = Regex("""^(?:\*\*(.+?)\*\*|__(.+?)__)(.*)$""")

    /** Words that end with a full stop without ending the sentence. */
    private val abbreviation = Regex("""(?:^|[\s(])(?:e\.g|i\.e|etc|vs|cf|approx|incl)\.$""", RegexOption.IGNORE_CASE)
    private val nextWord = Regex("""^\s+(\S)""")
    private const val CLOSING = "\"'”’)]"
    private const val SENTENCE_ENDS = ".!?"

    /** What [parse] shows of the notes: their highlights where they have any, else a lead and a sentence of each bullet. */
    fun parse(markdown: String): ReleaseHighlights {
        val lines = shownLines(markdown)
        val highlights = highlightsOf(lines)
        if (highlights.isNotEmpty()) return ReleaseHighlights.Highlights(highlights)
        return ReleaseHighlights.Changes(bullets(lines).mapNotNull(::changeOf))
    }

    /**
     * Where the first sentence of [text] ends: after the full stop, question or exclamation mark (and a quote or bracket
     * that closes with it) that a space and a word that is not in lower case follow. Marks inside code do not end it,
     * nor do those of "e.g." and the like. Returns the length of the first sentence; the whole text where it is one.
     */
    fun firstSentenceLength(text: String, isCode: (Int) -> Boolean = { false }): Int {
        return text.indices.firstNotNullOfOrNull { i -> sentenceEnd(text, i, isCode) } ?: text.length
    }

    /** Where the first sentence of [text] ends if the mark at [i] ends it; null if it goes on. */
    private fun sentenceEnd(text: String, i: Int, isCode: (Int) -> Boolean): Int? {
        if (text[i] !in SENTENCE_ENDS || isCode(i)) return null
        var end = i + 1
        while (end < text.length && text[end] in CLOSING) end++
        if (end >= text.length) return text.length
        // "0.29.0", "e.g. a" and "etc. Then" go on.
        val next = nextWord.find(text.substring(end))?.groupValues?.get(1)?.first()
        val goesOn = next == null ||
            Character.getType(next) == Character.LOWERCASE_LETTER.toInt() ||
            abbreviation.containsMatchIn(text.substring(0, i + 1))
        return if (goesOn) null else end
    }

    /** The notes as lines, without those of code blocks, up to `### Details`. */
    private fun shownLines(markdown: String): List<String> {
        val out = mutableListOf<String>()
        var open: String? = null
        for (line in markdown.take(NOTES_MAX_LENGTH).replace(Regex("\r\n?"), "\n").split('\n')) {
            val mark = fence.find(line)?.groupValues?.get(1)
            when {
                // In a code block, up to the fence that closes it.
                open != null -> if (mark == open) open = null
                mark != null -> open = mark
                detailsHeading.matches(line) -> break
                else -> out += line
            }
        }
        return out
    }

    /**
     * The items of the lists among [lines] that start at the left edge, each as one line: the lines that carry it on
     * (indented, up to an empty line or an item under it) are joined to it with a space.
     */
    private fun bullets(lines: List<String>): List<String> {
        val items = mutableListOf<String>()
        var current: MutableList<String>? = null
        fun end() {
            current?.let { items += it.joinToString(" ") }
            current = null
        }
        for (line in lines) {
            val item = current
            when {
                bullet.containsMatchIn(line) -> {
                    end()
                    current = mutableListOf(line.trimEnd())
                }
                item != null && line.isNotBlank() && line.first().isWhitespace() && !nestedItem.containsMatchIn(line) -> item += line.trim()
                // An empty line, an item under this one, a heading or a paragraph: the item's first paragraph is over.
                else -> end()
            }
        }
        end()
        return items
    }

    /** The highlights among the lines under `### Highlights`, up to the next heading. */
    private fun highlightsOf(lines: List<String>): List<ReleaseHighlight> {
        val start = lines.indexOfFirst { highlightsHeading.matches(it) }
        if (start < 0) return emptyList()
        val after = lines.drop(start + 1)
        val next = after.indexOfFirst { anyHeading.containsMatchIn(it) }
        return bullets(if (next < 0) after else after.take(next)).mapNotNull { item ->
            val match = HIGHLIGHT.matchEntire(item) ?: return@mapNotNull null
            val (category, title, text) = match.destructured
            titleOf(title).takeIf { it.isNotEmpty() }?.let { ReleaseHighlight(categories.getValue(category), it, NotesInline.parse(text)) }
        }
    }

    /** A bullet of a release without highlights as an item: its lead and first sentence. */
    private fun changeOf(item: String): ReleaseChange? {
        val body = item.replaceFirst(Regex("""^[-*+][ \t]+"""), "")
        val leadMatch = lead.matchEntire(body)
        if (leadMatch != null) {
            val title = titleOf(leadMatch.groups[1]?.value ?: leadMatch.groups[2]?.value.orEmpty())
            // What follows a lead that runs on ("**Toasts go under a dialog**, as under …"), without its comma.
            val rest = leadMatch.groupValues[3].replaceFirst(Regex("""^[\s,;:–—-]+"""), "")
            val text = capitalised(firstSentence(NotesInline.parse(rest)))
            return when {
                title.isNotEmpty() -> ReleaseChange(title, text)
                text.isNotEmpty() -> ReleaseChange(null, text)
                else -> null
            }
        }
        val text = firstSentence(NotesInline.parse(body))
        return if (text.isNotEmpty()) ReleaseChange(null, text) else null
    }

    /** A title as plain text, without its closing full stop or colon. */
    private fun titleOf(markdown: String): String {
        return NotesInline.parse(markdown).plainText().trim().replace(Regex("""\s*[.:]$"""), "")
    }

    /** The first sentence of [spans], at most [CHANGE_MAX_LENGTH] characters, cut at a word where it is longer. */
    private fun firstSentence(spans: List<NotesSpan>): List<NotesSpan> {
        val text = spans.plainText()
        val code = spans.flatMap { span -> List(span.text.length) { span.code } }
        val length = firstSentenceLength(text) { code[it] }
        if (length <= CHANGE_MAX_LENGTH) return cut(spans, length, ellipsis = false)
        val space = text.lastIndexOf(' ', CHANGE_MAX_LENGTH)
        return cut(spans, if (space > CHANGE_MAX_LENGTH / 2) space else CHANGE_MAX_LENGTH, ellipsis = true)
    }

    /** The first [length] characters of [spans]; with "…" after them where [ellipsis]. */
    private fun cut(spans: List<NotesSpan>, length: Int, ellipsis: Boolean): List<NotesSpan> {
        val out = mutableListOf<NotesSpan>()
        var left = length
        for (span in spans) {
            if (left <= 0) break
            out += if (span.text.length <= left) span else span.copy(text = span.text.take(left))
            left -= span.text.length
        }
        out.lastOrNull()?.let { last ->
            out[out.lastIndex] = last.copy(text = last.text.trimEnd())
            if (out.last().text.isEmpty()) out.removeAt(out.lastIndex)
        }
        if (ellipsis) {
            val tail = out.lastOrNull()
            if (tail != null && !tail.code) out[out.lastIndex] = tail.copy(text = "${tail.text}…") else out += NotesSpan("…")
        }
        return out
    }

    /** [spans] with their first letter in upper case, unless it is code: the sentence after a lead that ran on. */
    private fun capitalised(spans: List<NotesSpan>): List<NotesSpan> {
        val first = spans.firstOrNull() ?: return spans
        val letter = first.text.firstOrNull()
        if (first.code || letter == null || Character.getType(letter) != Character.LOWERCASE_LETTER.toInt()) return spans
        return listOf(first.copy(text = letter.uppercase() + first.text.drop(1))) + spans.drop(1)
    }
}

/** The text of [NotesSpan]s, as it reads. */
fun List<NotesSpan>.plainText(): String = joinToString("") { it.text }

/**
 * The text of a line of the notes as [NotesSpan]s, read as the desktop reads it: pictures and HTML's elements taken
 * out, entities read, `code`, **bold** and *emphasis* (with `__` and `_` too) kept, a link and a bare address as their
 * text. Neighbouring spans with the same marks are one.
 */
internal object NotesInline {
    private val image = Regex("""!\[[^\]]*]\([^)]*\)""")

    /** HTML's elements, as they may stand in Markdown. Other words in angle brackets ("Lattice <version>") stay. */
    private val tag = Regex(
        """</?(?:a|abbr|audio|b|blockquote|body|br|button|center|code|dd|del|details|div|dl|dt|em|embed|font|form|h[1-6]|head|hr|html|i|""" +
            """iframe|img|input|ins|kbd|li|link|mark|meta|object|ol|p|picture|pre|q|s|script|small|source|span|strike|strong|style|sub|summary|""" +
            """sup|svg|table|tbody|td|textarea|th|thead|title|tr|u|ul|video)(?:[\s/][^>]*)?>|<!--[\s\S]*?-->""",
        RegexOption.IGNORE_CASE,
    )
    private val entities = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&nbsp;" to " ")
    private val entity = Regex("""&(?:amp|lt|gt|quot|#39|nbsp);""")

    // In the order of the groups: `code`, [text](address), **bold**, __bold__, *emphasis*, _emphasis_, a bare address.
    private val inline = Regex(
        """`([^`]+)`|\[([^\]]+)]\(\s*([^)\s]+)(?:\s+"[^"]*")?\s*\)|\*\*(.+?)\*\*|__(.+?)__|""" +
            """(?<![\w*])\*(?!\s)([^*]+?)(?<!\s)\*(?![\w*])|(?<![\w_])_(?!\s)([^_]+?)(?<!\s)_(?![\w_])|""" +
            """(https?://[^\s<>()\[\]]*[^\s<>()\[\].,;:!?'"])"""
    )

    /** Marks within marks are read this many levels deep; beyond that the text is taken as it is. */
    private const val MAX_DEPTH = 4

    fun parse(text: String): List<NotesSpan> {
        val plain = text.replace(image, "").replace(tag, "").replace(entity) { entities.getValue(it.value) }
        return merge(spans(plain.trim().replace(Regex("""\s+"""), " "), NotesSpan(""), 0))
    }

    private fun spans(text: String, marks: NotesSpan, depth: Int): List<NotesSpan> {
        val out = mutableListOf<NotesSpan>()
        fun push(part: String) {
            if (part.isNotEmpty()) out += marks.copy(text = part)
        }
        var last = 0
        if (depth < MAX_DEPTH) {
            for (match in inline.findAll(text)) {
                push(text.substring(last, match.range.first))
                last = match.range.last + 1
                val groups = match.groups
                val code = groups[1]?.value
                val linkText = groups[2]?.value
                val bold = groups[4]?.value ?: groups[5]?.value
                val emphasis = groups[6]?.value ?: groups[7]?.value
                when {
                    code != null -> out += marks.copy(text = code, code = true)
                    linkText != null -> out += spans(linkText, marks, depth + 1)
                    bold != null -> out += spans(bold, marks.copy(bold = true), depth + 1)
                    emphasis != null -> out += spans(emphasis, marks.copy(emphasis = true), depth + 1)
                    // A bare address is its text.
                    else -> push(match.value)
                }
            }
        }
        push(text.substring(last))
        return out
    }

    private fun merge(spans: List<NotesSpan>): List<NotesSpan> {
        val out = mutableListOf<NotesSpan>()
        for (span in spans) {
            val previous = out.lastOrNull()
            if (previous != null && previous.copy(text = "") == span.copy(text = "")) {
                out[out.lastIndex] = previous.copy(text = previous.text + span.text)
            } else {
                out += span
            }
        }
        return out
    }
}
