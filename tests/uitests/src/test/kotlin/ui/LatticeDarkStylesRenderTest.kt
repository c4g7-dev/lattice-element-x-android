/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package ui

import android.content.res.Configuration
import base.ComposablePreviewProvider
import base.PaparazziPreviewRule
import base.ScreenshotTest
import com.google.testing.junit.testparameterinjector.TestParameter
import com.google.testing.junit.testparameterinjector.TestParameterInjector
import com.google.testing.junit.testparameterinjector.TestParameterValuesProvider
import io.element.android.compound.theme.DarkStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import sergio.sastre.composable.preview.scanner.android.AndroidComposablePreviewScanner
import sergio.sastre.composable.preview.scanner.android.AndroidPreviewInfo
import sergio.sastre.composable.preview.scanner.core.preview.ComposablePreview

/**
 * Lattice: the screens whose greys the dark style changes, in each style (Midnight, Dark), to look at them side by side:
 * `./gradlew :tests:uitests:recordPaparazziDebug --tests ui.LatticeDarkStylesRenderTest`. Only the dark previews; the
 * pictures' names end in the style's, `_Midnight` or `_Dark`. As with [LatticeRenderTest], nothing is committed.
 */
object LatticeDarkStylesPreviews : TestParameterValuesProvider() {
    private val names = listOf(
        // The chat list, the settings with the choice
        "HomeViewInDarkStylePreview",
        // The rail of spaces beside the channel list
        "HomeViewLatticePreview",
        "PreferencesRootInDarkStylePreview",
        // The timeline with a link card, and a room with its composer
        "TimelineViewWithLinkCardsPreview",
        "MessagesViewPreview",
        // The timeline in either message layout
        "TimelineViewLatticeLayoutPreview",
        "TimelineViewBubblesLayoutPreview",
        // The call
        "CallScreenInLatticeColorsPreview",
    )

    private val ownPreviews by lazy { AndroidComposablePreviewScanner().scanPackageTrees("ui.lattice").getPreviews() }

    override fun provideValues(context: Context): List<ComposablePreview<AndroidPreviewInfo>> =
        (ComposablePreviewProvider.values.map { it.value } + ownPreviews)
            .filter { preview -> names.any { preview.methodName == it } }
            .filter { preview -> preview.previewInfo.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
            // The room of MessagesView: its first state only
            .filter { preview -> preview.methodName != "MessagesViewPreview" || preview.previewIndex in setOf(null, 0) }
}

@RunWith(TestParameterInjector::class)
class LatticeDarkStylesRenderTest(
    @TestParameter(valuesProvider = LatticeDarkStylesPreviews::class)
    val preview: ComposablePreview<AndroidPreviewInfo>,
    @TestParameter
    val darkStyle: DarkStyle,
) {
    @get:Rule
    val paparazziRule = PaparazziPreviewRule.createFor(preview, locale = "en")

    @Test
    fun snapshot() {
        ScreenshotTest.runTest(paparazzi = paparazziRule, preview = preview, localeStr = "en", darkStyle = darkStyle)
    }
}
