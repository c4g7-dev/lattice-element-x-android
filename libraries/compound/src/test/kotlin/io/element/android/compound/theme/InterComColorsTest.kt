/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.compound.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import io.element.android.compound.colors.SemanticColorsLightDark
import io.element.android.compound.tokens.generated.SemanticColors
import io.element.android.compound.tokens.generated.compoundColorsDark
import io.element.android.compound.tokens.generated.compoundColorsLight
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class InterComColorsTest {
    /** The WCAG contrast ratio of [foreground] on [background]. */
    private fun contrast(foreground: Color, background: Color): Float {
        val a = foreground.compositeOver(background).luminance()
        val b = background.luminance()
        return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }

    private fun SemanticColors.surfaces() = listOf(bgCanvasDefault, bgCanvasDefaultLevel1, bgSubtleSecondary, bgSubtlePrimary, bgSubtleTertiary)

    /** Every palette text is written on: light, and each dark style as a whole and on the room list and the timeline. */
    private val palettes: List<SemanticColors> = listOf(interComColorsLight) + DarkStyle.entries.flatMap { style ->
        listOf(style.colors, style.colors.forList(style.greys), style.colors.forTimeline(style.greys))
    }

    @Test
    fun `InterCom's palette is what the app is drawn with`() {
        assertThat(SemanticColorsLightDark.default.dark).isEqualTo(interComColorsDark)
        assertThat(SemanticColorsLightDark.default.light).isEqualTo(interComColorsLight)
        assertThat(interComColorsDark.isLight).isFalse()
        assertThat(interComColorsLight.isLight).isTrue()
    }

    @Test
    fun `a link card in the timeline is the style's card, with its hairline`() {
        // LinkPreviewCard is drawn with bgSubtleSecondary and separatorPrimary, in the timeline's colours
        with(interComColorsDark.forTimeline(InterComPalette.midnight)) {
            assertThat(bgCanvasDefault).isEqualTo(Color(0xff070708))
            assertThat(bgSubtleSecondary).isEqualTo(Color(0xff0d0d10))
            assertThat(separatorPrimary).isEqualTo(Color(0xff1d1d21))
        }
        with(interComColorsDarkStepped.forTimeline(InterComPalette.stepped)) {
            assertThat(bgCanvasDefault).isEqualTo(Color(0xff0a0a0c))
            assertThat(bgSubtleSecondary).isEqualTo(Color(0xff121215))
            assertThat(separatorPrimary).isEqualTo(Color(0xff202025))
        }
    }

    @Test
    fun `the dark styles have the desktop's surfaces, hairline and accent`() {
        // Lattice Midnight, the default: the screen, what is raised from it, what is selected, the hairline.
        with(interComColorsDark) {
            assertThat(bgCanvasDefault).isEqualTo(Color(0xff070708))
            assertThat(bgCanvasDefaultLevel1).isEqualTo(Color(0xff131316))
            assertThat(bgSubtleSecondary).isEqualTo(Color(0xff131316))
            assertThat(bgSubtleTertiary).isEqualTo(Color(0xff131316))
            assertThat(bgSubtlePrimary).isEqualTo(Color(0xff222227))
            assertThat(separatorSecondary).isEqualTo(Color(0xff1d1d21))
            assertThat(bgAccentRest).isEqualTo(Color(0xff6875f5))
            assertThat(textPrimary).isEqualTo(Color(0xfff0f0f3))
            assertThat(textSecondary).isEqualTo(Color(0xff8d8d97))
        }
        // The room list is the chat's colour in Midnight; on the timeline, other people's messages and cards are the card step.
        assertThat(interComColorsDark.forList(InterComPalette.midnight).bgCanvasDefault).isEqualTo(Color(0xff070708))
        assertThat(interComColorsDark.forTimeline(InterComPalette.midnight).bgSubtleSecondary).isEqualTo(Color(0xff0d0d10))
        // Lattice Dark: the chat, the room list a step brighter, the composer and cards raised, the hairline.
        with(interComColorsDarkStepped) {
            assertThat(bgCanvasDefault).isEqualTo(Color(0xff0a0a0c))
            assertThat(bgSubtleSecondary).isEqualTo(Color(0xff121215))
            assertThat(bgSubtlePrimary).isEqualTo(Color(0xff232328))
            assertThat(separatorSecondary).isEqualTo(Color(0xff202025))
            assertThat(bgAccentRest).isEqualTo(Color(0xff6875f5))
        }
        with(interComColorsDarkStepped.forList(InterComPalette.stepped)) {
            assertThat(bgCanvasDefault).isEqualTo(Color(0xff141417))
            assertThat(bgSubtleSecondary).isEqualTo(Color(0xff1b1b1f))
            assertThat(bgCanvasDefaultLevel1).isEqualTo(Color(0xff1d1d22))
        }
        assertThat(interComColorsDarkStepped.forTimeline(InterComPalette.stepped).bgSubtleSecondary).isEqualTo(Color(0xff121215))
        // The rail: the desktop's in either style.
        assertThat(InterComPalette.midnight.rail).isEqualTo(Color(0xff040405))
        assertThat(InterComPalette.stepped.rail).isEqualTo(Color(0xff060608))
        // The default style is Midnight's, and a style that is stored but unknown is Midnight too.
        assertThat(DarkStyle.Midnight.colors).isEqualTo(interComColorsDark)
        assertThat(DarkStyle.Dark.colors).isEqualTo(interComColorsDarkStepped)
        assertThat(interComColorsLight.bgAccentRest).isEqualTo(Color(0xff4f5bd5))
        assertThat(interComColorsLight.textPrimary).isEqualTo(Color(0xff1b1d22))
    }

    @Test
    fun `green stays for success and nothing else, the accent replaces it everywhere else`() {
        for ((ours, compound) in listOf(interComColorsDark to compoundColorsDark, interComColorsLight to compoundColorsLight)) {
            assertThat(ours.textSuccessPrimary).isEqualTo(compound.textSuccessPrimary)
            assertThat(ours.iconSuccessPrimary).isEqualTo(compound.iconSuccessPrimary)
            assertThat(ours.bgSuccessRest).isEqualTo(compound.bgSuccessRest)
            val green = compound.bgAccentRest
            val accentRoles = listOf(
                ours.bgAccentRest,
                ours.bgAccentHovered,
                ours.bgAccentPressed,
                ours.borderAccentPrimary,
                ours.borderAccentSubtle,
                ours.iconAccentPrimary,
                ours.iconAccentTertiary,
                ours.textActionAccent,
                ours.textBadgeAccent,
                ours.bgBadgeAccent,
                ours.bgAccentSubtle,
                ours.gradientActionStop1,
                ours.gradientActionStop2,
                ours.gradientActionStop3,
                ours.gradientActionStop4,
            )
            assertThat(accentRoles).doesNotContain(green)
            // Blue more than green, in every accent role.
            accentRoles.forEach { assertThat(it.blue).isGreaterThan(it.green) }
        }
    }

    @Test
    fun `text is readable on every surface`() {
        for (colors in palettes) {
            // What text is written on: the canvas, what is raised from it, and a row that is pressed.
            for (surface in listOf(colors.bgCanvasDefault, colors.bgCanvasDefaultLevel1, colors.bgSubtleSecondary)) {
                assertThat(contrast(colors.textSecondary, surface)).isAtLeast(4.5f)
                assertThat(contrast(colors.textActionAccent, surface)).isAtLeast(4.5f)
                assertThat(contrast(colors.textCriticalPrimary, surface)).isAtLeast(4.5f)
            }
            for (surface in colors.surfaces()) {
                assertThat(contrast(colors.textPrimary, surface)).isAtLeast(7f)
                assertThat(contrast(colors.textSecondary, surface)).isAtLeast(4f)
                assertThat(contrast(colors.textActionAccent, surface)).isAtLeast(4f)
                assertThat(contrast(colors.textSuccessPrimary, surface)).isAtLeast(3f)
                assertThat(contrast(colors.iconSecondary, surface)).isAtLeast(3f)
                assertThat(contrast(colors.iconTertiary, surface)).isAtLeast(3f)
                assertThat(contrast(colors.textDisabled, surface)).isAtLeast(3f)
            }
            // What is written on a filled button.
            assertThat(contrast(colors.textOnSolidPrimary, colors.bgAccentRest)).isAtLeast(4.5f)
            assertThat(contrast(colors.textOnSolidPrimary, colors.bgActionPrimaryRest)).isAtLeast(7f)
            assertThat(contrast(colors.textOnSolidPrimary, colors.bgCriticalPrimary)).isAtLeast(4.5f)
            assertThat(contrast(colors.textBadgeAccent, colors.bgBadgeAccent)).isAtLeast(4.5f)
            assertThat(contrast(colors.textActionAccent, colors.bgAccentSubtle)).isAtLeast(4.5f)
        }
    }

    @Test
    fun `each dark style has three surfaces a step apart, and its greys are neutral`() {
        for (style in DarkStyle.entries) {
            with(style.colors) {
                val all = surfaces() + listOf(bgActionTertiaryHovered, bgActionTertiarySelected, bgCanvasDisabled)
                assertThat(all.distinct()).hasSize(3)
                assertThat(bgCanvasDefault.luminance()).isLessThan(bgSubtleSecondary.luminance())
                assertThat(bgSubtleSecondary.luminance()).isLessThan(bgSubtlePrimary.luminance())
                assertThat(bgActionTertiaryHovered).isEqualTo(bgSubtleSecondary)
                assertThat(bgActionTertiarySelected).isEqualTo(bgSubtlePrimary)
                // The hairline is under the selected step, above the chat.
                assertThat(separatorSecondary.luminance()).isGreaterThan(bgCanvasDefault.luminance())
                assertThat(separatorSecondary.luminance()).isLessThan(bgSubtlePrimary.luminance())
            }
            with(style.greys) {
                // What sits on the room list is a step above it, and a menu over it a step more.
                assertThat(listRaised.luminance()).isGreaterThan(list.luminance())
                assertThat(float.luminance()).isGreaterThan(list.luminance())
                assertThat(card.luminance()).isGreaterThan(chat.luminance())
                assertThat(card.luminance()).isAtMost(raised.luminance())
                // The rail of spaces is the darkest surface, as on the desktop.
                assertThat(rail.luminance()).isLessThan(list.luminance())
                assertThat(rail.luminance()).isLessThan(chat.luminance())
                for (grey in listOf(rail, list, chat, hairline, card, raised, listRaised, float, selected)) {
                    assertThat(grey.blue - grey.red).isLessThan(0.03f)
                }
            }
        }
        // Midnight is the darker of the two, and in the stepped style the room list is brighter than the chat.
        assertThat(InterComPalette.midnight.chat.luminance()).isLessThan(InterComPalette.stepped.chat.luminance())
        assertThat(InterComPalette.stepped.list.luminance()).isGreaterThan(InterComPalette.stepped.chat.luminance())
    }

    @Test
    fun `a stored dark style is read back, Midnight when there is none or one this version does not know`() = runTest {
        assertThat(flowOf(null).mapToDarkStyle().first()).isEqualTo(DarkStyle.Midnight)
        assertThat(flowOf("Midnight").mapToDarkStyle().first()).isEqualTo(DarkStyle.Midnight)
        assertThat(flowOf("Dark").mapToDarkStyle().first()).isEqualTo(DarkStyle.Dark)
        assertThat(flowOf("Sepia").mapToDarkStyle().first()).isEqualTo(DarkStyle.Midnight)
    }
}
