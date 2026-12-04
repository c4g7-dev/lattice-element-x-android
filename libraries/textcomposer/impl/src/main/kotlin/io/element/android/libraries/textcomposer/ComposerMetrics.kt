/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.textcomposer

import android.widget.TextView
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Measured
import androidx.compose.ui.unit.dp
import kotlin.math.max

/**
 * Lattice: where the composer's buttons stand next to its text.
 *
 * The buttons ("+", the emoji, the microphone or send button) are centred on the line of text they belong to: on
 * the field when it holds one line, on its last line when it holds more. The text input says where that line is,
 * as the alignment line [LastLineCentre], read from the text view as it was just measured; the field places the
 * emoji button on it and gives it on, and the row of the composer aligns the other buttons' centres to it, in the
 * same layout pass: nothing is estimated from the font size or remembered from an earlier frame, so a phone's own
 * font, a larger font, a field that the system makes taller than its text, or a draft of several lines opened in a
 * room all come out the same.
 *
 * Up to 26.11.1-intercom.16 the buttons were lifted by a padding worked out from the field's height with one line,
 * estimated from the font size or measured on an earlier frame. On a phone whose text field was taller than the
 * font suggests, 26.11.1-intercom.15 kept the estimate and the buttons stood below the middle of the field; and a
 * draft of several lines put them between its lines.
 */
internal object ComposerMetrics {
    /** A button beside the field, and its touch target. */
    val sideButtonSize = 48.dp

    /**
     * The centre of the last line of the composer's text, from the top of the layout that provides it. With one
     * line, the middle of the text input: the field is as far from it above as below, so a button centred on it is
     * centred on the field.
     */
    val LastLineCentre = HorizontalAlignmentLine(::max)

    /** Where a child of a row is aligned: on the line of its text if it has one, in its middle otherwise. */
    fun lastLineCentreOrMiddle(measured: Measured): Int {
        val line = measured[LastLineCentre]
        return if (line == AlignmentLine.Unspecified) measured.measuredHeight / 2 else line
    }

    /** Where a button is aligned: on its middle. */
    fun middle(measured: Measured): Int = measured.measuredHeight / 2
}

/**
 * Lattice: the centre of this text view's last line, in its own coordinates as it was last measured, or null before
 * it was. With one line, the middle of the view: a view taller than its text centres the line in it. With more, the
 * last line, and the bottom line of the view when the text is taller than the view: the buttons stay at the bottom
 * while a long text is scrolled. The view's scroll is not read: it lags behind the measure (a view measured smaller
 * for a moment keeps the scroll it took then). The centre of a line is taken from its baseline and the font, as for
 * a text of one line: the last of several lines has no room for the font above it, so the middle of its bounds
 * would be lower than where one line has its middle.
 */
internal fun TextView.lastLineCentre(): Int? {
    if (layout == null || measuredHeight <= 0) return null
    val lines = lineCount
    if (lines <= 1) return measuredHeight / 2
    val baseline = getLineBounds(lines - 1, null)
    val font = paint.fontMetricsInt
    val fromBaseline = if (includeFontPadding) (font.top + font.bottom) / 2 else (font.ascent + font.descent) / 2
    val half = minOf((font.bottom - font.top) / 2, measuredHeight / 2)
    return (baseline + fromBaseline).coerceIn(half, measuredHeight - half)
}
