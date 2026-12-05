/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RoleColorsTest {
    /** Lattice's dark theme's canvas, and the light one's. */
    private val darkBackground = 0xff101013.toInt()
    private val lightBackground = 0xffffffff.toInt()

    private fun rgb(color: Int) = color and 0xffffff

    @Test
    fun `the contrast of black and white is 21 and of a colour with itself 1`() {
        assertThat(RoleColors.contrast(0xff000000.toInt(), 0xffffffff.toInt())).isWithin(0.001).of(21.0)
        assertThat(RoleColors.contrast(0xff6875f5.toInt(), 0xff6875f5.toInt())).isWithin(0.001).of(1.0)
        // Symmetric.
        val symmetric = RoleColors.contrast(0xffe5484d.toInt(), 0xff101013.toInt())
        assertThat(RoleColors.contrast(0xff101013.toInt(), 0xffe5484d.toInt())).isWithin(0.0001).of(symmetric)
    }

    @Test
    fun `a readable colour is kept as it is, on both themes`() {
        // The colours of the spec's example and the desktop's palette read on both backgrounds.
        listOf(0xe5484d, 0x30a46c, 0x6875f5, 0x2d9d66, 0x3b8af5, 0x8e4ec6, 0xe93d82, 0x868e96).forEach { color ->
            assertThat(rgb(RoleColors.readable(color, darkBackground, isLightTheme = false))).isEqualTo(color)
            assertThat(rgb(RoleColors.readable(color, lightBackground, isLightTheme = true))).isEqualTo(color)
        }
    }

    @Test
    fun `a colour too light for the light theme is darkened until it reaches 3 to 1`() {
        val yellow = 0xffee00
        assertThat(RoleColors.contrast(yellow or OPAQUE, lightBackground)).isLessThan(RoleColors.MIN_CONTRAST)
        val shown = RoleColors.readable(yellow, lightBackground, isLightTheme = true)
        assertThat(RoleColors.contrast(shown, lightBackground)).isAtLeast(RoleColors.MIN_CONTRAST)
        // Its hue and saturation are kept, and it is the first step of lightness down from the colour that reaches 3:1.
        val (hue, saturation, lightness) = RoleColors.rgbToHsl(yellow)
        fun darkened(steps: Int) = RoleColors.hslToRgb(hue, saturation, lightness - steps * RoleColors.LIGHTNESS_STEP)
        val steps = generateSequence(1) { it + 1 }.first { RoleColors.contrast(darkened(it), lightBackground) >= RoleColors.MIN_CONTRAST }
        assertThat(shown).isEqualTo(darkened(steps))
        assertThat(steps).isGreaterThan(1)
    }

    @Test
    fun `a colour too dark for the dark theme is lightened until it reaches 3 to 1`() {
        val navy = 0x1a1a40
        assertThat(RoleColors.contrast(navy or OPAQUE, darkBackground)).isLessThan(RoleColors.MIN_CONTRAST)
        val shown = RoleColors.readable(navy, darkBackground, isLightTheme = false)
        assertThat(RoleColors.contrast(shown, darkBackground)).isAtLeast(RoleColors.MIN_CONTRAST)
        val (_, _, lightness) = RoleColors.rgbToHsl(shown)
        assertThat(lightness).isGreaterThan(RoleColors.rgbToHsl(navy).third)
    }

    @Test
    fun `black on the dark theme becomes a grey that reads, white on the light theme too`() {
        val onDark = RoleColors.readable(0x000000, darkBackground, isLightTheme = false)
        assertThat(RoleColors.contrast(onDark, darkBackground)).isAtLeast(RoleColors.MIN_CONTRAST)
        val onLight = RoleColors.readable(0xffffff, lightBackground, isLightTheme = true)
        assertThat(RoleColors.contrast(onLight, lightBackground)).isAtLeast(RoleColors.MIN_CONTRAST)
    }

    @Test
    fun `every colour reads on both themes once made readable`() {
        for (r in 0..255 step 51) {
            for (g in 0..255 step 51) {
                for (b in 0..255 step 51) {
                    val color = (r shl 16) + (g shl 8) + b
                    assertThat(RoleColors.contrast(RoleColors.readable(color, darkBackground, false), darkBackground)).isAtLeast(RoleColors.MIN_CONTRAST)
                    assertThat(RoleColors.contrast(RoleColors.readable(color, lightBackground, true), lightBackground)).isAtLeast(RoleColors.MIN_CONTRAST)
                }
            }
        }
    }

    @Test
    fun `hsl and back gives the same colour`() {
        listOf(0xe5484d, 0x30a46c, 0x6875f5, 0x000000, 0xffffff, 0x808080, 0xffee00, 0x1a1a40).forEach { color ->
            val (h, s, l) = RoleColors.rgbToHsl(color)
            assertThat(rgb(RoleColors.hslToRgb(h, s, l))).isEqualTo(color)
        }
    }

    @Test
    fun `the result is opaque, whatever the alpha byte given`() {
        assertThat(RoleColors.readable(0x00e5484d, darkBackground, false) ushr 24).isEqualTo(0xff)
        assertThat(RoleColors.readable(0x10ffee00, lightBackground, true) ushr 24).isEqualTo(0xff)
    }

    private companion object {
        const val OPAQUE = 0xff000000.toInt()
    }
}
