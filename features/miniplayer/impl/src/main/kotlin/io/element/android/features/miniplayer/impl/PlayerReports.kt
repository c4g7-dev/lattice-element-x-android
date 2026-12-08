/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.impl

import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import io.element.android.features.miniplayer.api.PlayerReport
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Lattice: how often a player is asked where it is, in ms. */
internal const val REPORT_INTERVAL_MS = 500L

/** How long a web page has to answer, in ms. */
private const val READ_TIMEOUT_MS = 1_000L

/**
 * Reads the state of the video of the player's page (YouTube's, Vimeo's), from its own `<video>` element: whether it
 * is paused, whether it has ended, where it is and how long it is, as `paused,ended,currentTime,duration` (`-1` for a
 * duration not known yet). Null while there is no video, before it has loaded, and while YouTube shows an ad, whose
 * state is not the video's.
 */
internal const val READ_VIDEO_SCRIPT = "(function(){" +
    "var p=document.getElementById('movie_player');" +
    "if(p&&p.classList&&p.classList.contains('ad-showing'))return null;" +
    "var v=document.querySelector('video');" +
    "if(!v||v.readyState<1)return null;" +
    "return [v.paused?1:0,v.ended?1:0,v.currentTime,isFinite(v.duration)?v.duration:-1].join(',');" +
    "})()"

/** Pauses the video of the player's page. */
internal const val PAUSE_VIDEO_SCRIPT = "(function(){var v=document.querySelector('video');if(v)v.pause();})()"

/**
 * What [READ_VIDEO_SCRIPT] gives, as `evaluateJavascript` hands it over (a string in JSON, with its quotes), read as a
 * report; null when the page could not tell.
 */
internal fun parseVideoState(result: String?): PlayerReport? {
    val text = result?.trim()?.removeSurrounding("\"")
    val parts = text?.split(',')
    if (parts?.size != 4) return null
    val seconds = parts[2].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 } ?: return null
    val duration = parts[3].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val isPaused = parts[0] == "1"
    val hasEnded = parts[1] == "1"
    return PlayerReport(
        seconds = seconds,
        durationSeconds = duration,
        isPlaying = !isPaused && !hasEnded,
        hasEnded = hasEnded && duration != null,
    )
}

/**
 * What the app does with a player's page in a web view: asks it where its video is, and pauses it. No interface of the
 * app is given to the page: it is only read, with scripts run by the app.
 */
internal class WebPlayerControl {
    /** The web view of the page, while it is shown. */
    var webView: WebView? = null

    fun pause() {
        webView?.evaluateJavascript(PAUSE_VIDEO_SCRIPT, null)
    }

    suspend fun read(): PlayerReport? {
        val view = webView ?: return null
        return withTimeoutOrNull(READ_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                view.evaluateJavascript(READ_VIDEO_SCRIPT) { result ->
                    if (continuation.isActive) continuation.resume(parseVideoState(result))
                }
            }
        }
    }
}

/** Asks a player where it is every [REPORT_INTERVAL_MS], and passes on what it says; nothing when it cannot tell. */
@Composable
internal fun ReportPlayerState(
    read: suspend () -> PlayerReport?,
    onReport: (PlayerReport) -> Unit,
) {
    val currentRead by rememberUpdatedState(read)
    val currentOnReport by rememberUpdatedState(onReport)
    LaunchedEffect(Unit) {
        while (true) {
            delay(REPORT_INTERVAL_MS)
            currentRead()?.let(currentOnReport)
        }
    }
}
