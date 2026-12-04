/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.textcomposer

import android.graphics.Rect
import android.view.View.MeasureSpec
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import kotlin.math.abs

class ComposerMetricsTest : RobolectricTest() {
    private fun aTextView(text: String, minHeight: Int = 0, maxHeight: Int? = null) = TextView(ApplicationProvider.getApplicationContext()).apply {
        setPadding(0, 0, 0, 0)
        this.text = text
        this.minHeight = minHeight
        val heightSpec = if (maxHeight == null) {
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        } else {
            MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST)
        }
        measure(MeasureSpec.makeMeasureSpec(600, MeasureSpec.EXACTLY), heightSpec)
        layout(0, 0, measuredWidth, measuredHeight)
    }

    @Test
    fun `before the view was measured there is no line`() {
        assertThat(TextView(ApplicationProvider.getApplicationContext()).lastLineCentre()).isNull()
    }

    @Test
    fun `one line is the middle of the view, however tall the view is`() {
        listOf(0, 120, 300).forEach { minHeight ->
            val view = aTextView("Hello there", minHeight = minHeight)
            assertThat(view.lastLineCentre()).isEqualTo(view.measuredHeight / 2)
        }
        // An empty field shows its hint on one line.
        val hintOnly = aTextView("")
        assertThat(hintOnly.lastLineCentre()).isEqualTo(hintOnly.measuredHeight / 2)
    }

    @Test
    fun `with several lines it is the centre of the last one, as far from its baseline as one line's centre`() {
        val oneLine = aTextView("Three")
        val oneLineFromBaseline = oneLine.lastLineCentre()!! - oneLine.getLineBounds(0, null)
        val view = aTextView("One\nTwo\nThree")
        val bounds = Rect()
        val baseline = view.getLineBounds(2, bounds)
        assertThat(view.lineCount).isEqualTo(3)
        assertThat(abs(view.lastLineCentre()!! - baseline - oneLineFromBaseline)).isAtMost(1)
        assertThat(view.lastLineCentre()!!).isAtLeast(bounds.top)
        assertThat(view.lastLineCentre()!!).isAtMost(bounds.bottom)
        assertThat(view.lastLineCentre()!!).isGreaterThan(view.measuredHeight * 2 / 3)
    }

    @Test
    fun `a text taller than the view keeps its last line inside the view`() {
        val view = aTextView((1..20).joinToString("\n") { "Line $it" }, maxHeight = 200)
        val line = view.lastLineCentre()!!
        assertThat(line).isAtMost(view.measuredHeight)
        assertThat(line).isAtLeast(view.measuredHeight / 2)
    }
}
