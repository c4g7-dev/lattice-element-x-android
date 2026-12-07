/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import android.view.View
import android.webkit.WebChromeClient
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class PlayerChromeClientTest : RobolectricTest() {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class Callback : WebChromeClient.CustomViewCallback {
        var hidden = 0
        override fun onCustomViewHidden() {
            hidden++
        }
    }

    private class Window(var isFullScreen: Boolean = false) {
        val asked = mutableListOf<Boolean>()
        fun onFullScreenChange(isFullScreen: Boolean) {
            asked += isFullScreen
            this.isFullScreen = isFullScreen
        }
    }

    @Test
    fun `the player's own full screen button shows its view over the whole screen, and its exit puts the window back`() {
        val pageFullScreen = PageFullScreen()
        val window = Window()
        val client = PlayerChromeClient(pageFullScreen, { window.isFullScreen }, window::onFullScreenChange)
        val view = View(context)
        val callback = Callback()

        client.onShowCustomView(view, callback)
        assertThat(pageFullScreen.view).isSameInstanceAs(view)
        assertThat(window.asked).containsExactly(true)

        client.onHideCustomView()
        assertThat(pageFullScreen.view).isNull()
        assertThat(window.asked).containsExactly(true, false).inOrder()
        // The page ended it itself: it is not told again
        assertThat(callback.hidden).isEqualTo(0)
    }

    @Test
    fun `a window already over the whole screen stays so after the page's full screen`() {
        val pageFullScreen = PageFullScreen()
        val window = Window(isFullScreen = true)
        val client = PlayerChromeClient(pageFullScreen, { window.isFullScreen }, window::onFullScreenChange)
        client.onShowCustomView(View(context), Callback())
        client.onHideCustomView()
        assertThat(window.asked).containsExactly(true)
        assertThat(window.isFullScreen).isTrue()
    }

    @Test
    fun `the window leaving full screen (its button, Back) ends the page's full screen`() {
        val pageFullScreen = PageFullScreen()
        val window = Window()
        val client = PlayerChromeClient(pageFullScreen, { window.isFullScreen }, window::onFullScreenChange)
        val callback = Callback()
        client.onShowCustomView(View(context), callback)

        pageFullScreen.end()
        assertThat(pageFullScreen.view).isNull()
        assertThat(callback.hidden).isEqualTo(1)
        // The web view then says the page has left full screen: nothing more happens
        client.onHideCustomView()
        assertThat(window.asked).containsExactly(true)
        // Ended once only
        pageFullScreen.end()
        assertThat(callback.hidden).isEqualTo(1)
    }

    @Test
    fun `a hide without a show does nothing`() {
        val window = Window()
        PlayerChromeClient(PageFullScreen(), { window.isFullScreen }, window::onFullScreenChange).onHideCustomView()
        assertThat(window.asked).isEmpty()
    }
}
