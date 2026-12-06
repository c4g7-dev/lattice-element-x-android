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
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import timber.log.Timber

/**
 * Lattice: an embedded site's player (YouTube's, Vimeo's), in a web view, with its own controls.
 *
 * YouTube's player wants to know which app embeds it, by the HTTP `Referer` of the page's request, or it shows
 * "Error 153". As YouTube documents for an Android WebView that loads the player's page directly, it is given with
 * `loadUrl`'s headers: `https://` and the app's id, such as `https://com.example.app`.
 *
 * Nothing is loaded from the site before this is shown, that is before the user presses play.
 *
 * @param playerUrl the player's page.
 * @param referer the app, as YouTube asks it to be named.
 * @param modifier the player's modifier.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbedWebPlayer(
    playerUrl: String,
    referer: String,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(Color.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webChromeClient = WebChromeClient()
                webViewClient = PlayerWebViewClient(playerHost = Uri.parse(playerUrl).host)
                loadUrl(playerUrl, mapOf("Referer" to referer))
            }
        },
        onRelease = { webView ->
            webView.stopLoading()
            webView.destroy()
        },
    )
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
