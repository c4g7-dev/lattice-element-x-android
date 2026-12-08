/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.element.android.features.miniplayer.api.PlayerReport
import timber.log.Timber

/**
 * Lattice: an embedded site's player (YouTube's, Vimeo's), in a web view, with its own controls.
 *
 * YouTube's player wants to know which app embeds it, by the HTTP `Referer` of the page's request, or it shows
 * "Error 153". As YouTube documents for an Android WebView that loads the player's page directly, it is given with
 * `loadUrl`'s headers: `https://` and the app's id, such as `https://com.example.app`.
 *
 * The player's own full screen button works: a web view shows a page's full screen only if the app does
 * (`WebChromeClient.onShowCustomView`). The view it gives is drawn over the player, and the mini player goes over the
 * whole screen with it; the page leaving full screen, or the mini player (its button, Back), ends both.
 *
 * Nothing is loaded from the site before this is shown, that is before the user presses play.
 *
 * Where its video is, and whether it plays, is read from the page every [REPORT_INTERVAL_MS] (see [WebPlayerControl]) and
 * given to [onReport]; a page that cannot tell gives nothing.
 *
 * @param playerUrl the player's page.
 * @param referer the app, as YouTube asks it to be named.
 * @param isFullScreen whether the mini player is over the whole screen.
 * @param onFullScreenChange asks for the mini player over the whole screen, or back in its window.
 * @param onReport told where the video is, and whether it plays.
 * @param modifier the player's modifier.
 * @param control what the app does with the page: given the web view while it is shown.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbedWebPlayer(
    playerUrl: String,
    referer: String,
    isFullScreen: Boolean,
    onFullScreenChange: (Boolean) -> Unit,
    onReport: (PlayerReport) -> Unit,
    modifier: Modifier = Modifier,
    control: WebPlayerControl? = null,
) {
    val ownControl = remember { WebPlayerControl() }
    val pageControl = control ?: ownControl
    val pageFullScreen = remember { PageFullScreen() }
    val currentOnFullScreenChange by rememberUpdatedState(onFullScreenChange)
    val currentIsFullScreen by rememberUpdatedState(isFullScreen)
    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webChromeClient = PlayerChromeClient(
                        pageFullScreen = pageFullScreen,
                        isFullScreen = { currentIsFullScreen },
                        onFullScreenChange = { currentOnFullScreenChange(it) },
                    )
                    webViewClient = PlayerWebViewClient(playerHost = Uri.parse(playerUrl).host)
                    loadUrl(playerUrl, mapOf("Referer" to referer))
                    pageControl.webView = this
                }
            },
            onRelease = { webView ->
                pageControl.webView = null
                pageFullScreen.end()
                webView.stopLoading()
                webView.destroy()
            },
        )
        // The page's full screen: the view the web view gives for it, over the player
        pageFullScreen.view?.let { view ->
            key(view) {
                AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            }
        }
    }
    // The mini player back in its window: the page's full screen ends with it
    LaunchedEffect(isFullScreen) {
        if (!isFullScreen) pageFullScreen.end()
    }
    ReportPlayerState(read = pageControl::read, onReport = onReport)
}

/** The view a page shows full screen, while it does, and how to tell the page it is over. */
internal class PageFullScreen {
    var view: View? by mutableStateOf(null)
        private set
    private var hideCallback: WebChromeClient.CustomViewCallback? = null

    fun start(view: View, callback: WebChromeClient.CustomViewCallback) {
        hideCallback?.onCustomViewHidden()
        this.view = view
        hideCallback = callback
    }

    /** The page has left full screen. */
    fun ended() {
        view = null
        hideCallback = null
    }

    /** Ends the page's full screen, from the app's side. */
    fun end() {
        val callback = hideCallback ?: return
        ended()
        callback.onCustomViewHidden()
    }
}

/**
 * Shows the page's full screen (its own button) with the mini player over the whole screen, and puts the mini player
 * back as it was once the page leaves it: in its window, or over the whole screen if it was already.
 */
internal class PlayerChromeClient(
    private val pageFullScreen: PageFullScreen,
    private val isFullScreen: () -> Boolean,
    private val onFullScreenChange: (Boolean) -> Unit,
) : WebChromeClient() {
    private var wasFullScreen = false

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
        if (pageFullScreen.view == null) wasFullScreen = isFullScreen()
        pageFullScreen.start(view, callback)
        onFullScreenChange(true)
    }

    override fun onHideCustomView() {
        if (pageFullScreen.view == null) return
        pageFullScreen.ended()
        if (!wasFullScreen) onFullScreenChange(false)
    }
}

/** The player stays on its own site; a link away from it ("Watch on YouTube") opens in the user's browser or app. */
private class PlayerWebViewClient(private val playerHost: String?) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame || request.url.host == playerHost) return false
        try {
            view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "No app opens the player's link")
        }
        return true
    }
}
