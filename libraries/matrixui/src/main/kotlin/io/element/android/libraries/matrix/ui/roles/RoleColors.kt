/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.roles

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Lattice: a role's colour made readable on the theme's background, as on the desktop. A colour whose contrast with the
 * background is below 3:1 (WCAG 2's ratio, the least for large text and for graphics) is lightened in the dark theme, or
 * darkened in the light theme, in steps of 2 % of HSL lightness, its hue and saturation kept, until it reaches 3:1. The
 * colour in the event is never changed. Colours are `0xRRGGBB`; an alpha byte is ignored and the result is opaque.
 */
object RoleColors {
    /** The least contrast a role's colour has with the background once it is made readable. */
    const val MIN_CONTRAST = 3.0

    /** One step of HSL lightness. */
    const val LIGHTNESS_STEP = 0.02

    private const val OPAQUE = 0xff000000.toInt()
    private const val CHANNEL = 0xff

    /** [color] as it is shown on [background]: unchanged where it is readable, otherwise lightened or darkened until it is. */
    fun readable(color: Int, background: Int, isLightTheme: Boolean): Int {
        val rgb = color or OPAQUE
        if (contrast(rgb, background) >= MIN_CONTRAST) return rgb
        val (hue, saturation, lightness) = rgbToHsl(rgb)
        var step = 1
        while (true) {
            val newLightness = (if (isLightTheme) lightness - step * LIGHTNESS_STEP else lightness + step * LIGHTNESS_STEP).coerceIn(0.0, 1.0)
            val candidate = hslToRgb(hue, saturation, newLightness)
            if (contrast(candidate, background) >= MIN_CONTRAST || newLightness <= 0.0 || newLightness >= 1.0) return candidate
            step++
        }
    }

    /** WCAG 2's contrast ratio of two colours, from 1 to 21. */
    fun contrast(first: Int, second: Int): Double {
        val a = relativeLuminance(first)
        val b = relativeLuminance(second)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    /** WCAG 2's relative luminance of an sRGB colour, from 0 (black) to 1 (white). */
    fun relativeLuminance(color: Int): Double {
        fun channel(shift: Int): Double {
            val value = (color shr shift and CHANNEL) / 255.0
            return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    /** Hue in degrees [0, 360), saturation and lightness in [0, 1]. */
    fun rgbToHsl(color: Int): Triple<Double, Double, Double> {
        val r = (color shr 16 and CHANNEL) / 255.0
        val g = (color shr 8 and CHANNEL) / 255.0
        val b = (color and CHANNEL) / 255.0
        val max = max(r, max(g, b))
        val min = min(r, min(g, b))
        val lightness = (max + min) / 2
        val delta = max - min
        if (delta == 0.0) return Triple(0.0, 0.0, lightness)
        val saturation = delta / (1 - abs(2 * lightness - 1))
        val hue = when (max) {
            r -> 60 * ((g - b) / delta).mod(6.0)
            g -> 60 * ((b - r) / delta + 2)
            else -> 60 * ((r - g) / delta + 4)
        }
        return Triple(hue, saturation, lightness)
    }

    /** The opaque colour of [hue] in degrees, [saturation] and [lightness] in [0, 1]. */
    fun hslToRgb(hue: Double, saturation: Double, lightness: Double): Int {
        val chroma = (1 - abs(2 * lightness - 1)) * saturation
        val x = chroma * (1 - abs((hue / 60).mod(2.0) - 1))
        val m = lightness - chroma / 2
        val (r, g, b) = when ((hue / 60).toInt().mod(6)) {
            0 -> Triple(chroma, x, 0.0)
            1 -> Triple(x, chroma, 0.0)
            2 -> Triple(0.0, chroma, x)
            3 -> Triple(0.0, x, chroma)
            4 -> Triple(x, 0.0, chroma)
            else -> Triple(chroma, 0.0, x)
        }
        fun byte(value: Double) = ((value + m) * 255).roundToInt().coerceIn(0, CHANNEL)
        return OPAQUE or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }
}
