/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.api

import java.net.URI
import java.net.URISyntaxException

/**
 * Lattice: a video a link points to, which plays in the app: the same rules as the desktop app's.
 */
sealed interface VideoEmbed {
    /** The page that plays it in a web view, or null for a file, which the app's own player plays. */
    val playerUrl: String?

    /** What tells it apart from other videos: the site and its ID, or the file's address. */
    val id: String

    /** Whether it is made to be watched upright (YouTube's Shorts): its card's frame is 9:16, and the mini player is upright. */
    val isPortrait: Boolean get() = this is YouTube && isShort

    /**
     * The page that plays it from [seconds] on (where it was left), or from its link's own start time when null; null for
     * a file, which the app's own player starts there itself.
     */
    fun playerUrlFrom(seconds: Double?): String?

    /**
     * A YouTube video, played from `youtube-nocookie.com`, from [startSeconds]. [isShort] for a Short (`/shorts/ID`),
     * made to be watched upright: see [isPortrait].
     */
    data class YouTube(val videoId: String, val startSeconds: Int, val isShort: Boolean = false) : VideoEmbed {
        override val playerUrl = playerUrlFrom(null)
        override val id: String get() = "youtube:$videoId"

        override fun playerUrlFrom(seconds: Double?): String {
            val start = seconds?.toInt() ?: startSeconds
            return "https://www.youtube-nocookie.com/embed/$videoId?autoplay=1&start=$start&rel=0&playsinline=1"
        }
    }

    /** A Vimeo video, with the [hash] of an unlisted one, played without tracking. */
    data class Vimeo(val videoId: String, val hash: String?) : VideoEmbed {
        override val playerUrl = playerUrlFrom(null)
        override val id: String get() = "vimeo:$videoId"

        // Vimeo's player starts at the time in its address's fragment
        override fun playerUrlFrom(seconds: Double?): String {
            val start = seconds?.toInt()?.takeIf { it > 0 }?.let { "#t=${it}s" }.orEmpty()
            return "https://player.vimeo.com/video/$videoId?autoplay=1&dnt=1" + hash?.let { "&h=$it" }.orEmpty() + start
        }
    }

    /** A video file on the web. */
    data class File(val url: String) : VideoEmbed {
        override val playerUrl: String? = null
        override val id: String get() = url

        override fun playerUrlFrom(seconds: Double?): String? = null
    }
}

/**
 * Lattice: the rules that tell a playable video from a link, kept the same as the desktop app's. Only `https:` links
 * play; anything else (Twitch, TikTok, Instagram, X) is a normal link card.
 */
object VideoEmbeds {
    private val youTubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtube-nocookie.com")
    private const val YOUTU_BE = "youtu.be"
    private val youTubeIdPattern = Regex("[A-Za-z0-9_-]{11}")
    private val youTubePathKinds = setOf("shorts", "live", "embed")
    private val vimeoIdPattern = Regex("[0-9]+")
    private val vimeoHashPattern = Regex("[A-Za-z0-9]+")
    private val videoFileExtensions = listOf(".mp4", ".webm", ".m4v", ".mov")
    private val startTimePattern = Regex("(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s?)?")

    /** The video [url] points to, or null if it is not one that plays in the app. */
    fun parse(url: String): VideoEmbed? {
        val uri = parseHttps(url) ?: return null
        val host = uri.host.lowercase()
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotEmpty() }
        val query = queryOf(uri)
        return when {
            host == YOUTU_BE -> segments.singleOrNull()?.let { youTube(it, query) }
            host in youTubeHosts -> youTubeId(segments, query)?.let { youTube(it, query, isShort = segments.first() == "shorts") }
            host == "vimeo.com" -> vimeo(segments, hashFromQuery = null)
            host == "player.vimeo.com" -> segments.takeIf { it.size == 2 && it[0] == "video" }
                ?.let { vimeo(listOf(it[1]), hashFromQuery = query["h"]) }
            else -> parseVideoFile(url)
        }
    }

    /** A video file: an `https:` link whose path ends in `.mp4`, `.webm`, `.m4v` or `.mov`; also for a preview's `og:video`. */
    fun parseVideoFile(url: String): VideoEmbed.File? {
        val uri = parseHttps(url) ?: return null
        val path = uri.rawPath.orEmpty().lowercase()
        return if (videoFileExtensions.any { path.endsWith(it) }) VideoEmbed.File(url) else null
    }

    /** A start time, as YouTube writes them: `90`, `90s`, `1m30s`, `1h2m3s`. */
    fun parseStartTime(value: String?): Int? {
        if (value.isNullOrEmpty()) return null
        val match = startTimePattern.matchEntire(value) ?: return null
        val (hours, minutes, seconds) = match.destructured
        if (hours.isEmpty() && minutes.isEmpty() && seconds.isEmpty()) return null
        return (hours.toIntOrNull() ?: 0) * 3600 + (minutes.toIntOrNull() ?: 0) * 60 + (seconds.toIntOrNull() ?: 0)
    }

    private fun youTubeId(segments: List<String>, query: Map<String, String>): String? = when {
        segments == listOf("watch") -> query["v"]
        segments.size == 2 && segments[0] in youTubePathKinds -> segments[1]
        else -> null
    }

    private fun youTube(id: String, query: Map<String, String>, isShort: Boolean = false): VideoEmbed.YouTube? {
        if (!youTubeIdPattern.matches(id)) return null
        val start = parseStartTime(query["t"]) ?: parseStartTime(query["start"]) ?: 0
        return VideoEmbed.YouTube(videoId = id, startSeconds = start, isShort = isShort)
    }

    private fun vimeo(segments: List<String>, hashFromQuery: String?): VideoEmbed.Vimeo? {
        val id = segments.firstOrNull()?.takeIf { vimeoIdPattern.matches(it) } ?: return null
        val hash = when (segments.size) {
            1 -> hashFromQuery
            2 -> segments[1]
            else -> return null
        }
        return VideoEmbed.Vimeo(videoId = id, hash = hash?.takeIf { vimeoHashPattern.matches(it) })
    }

    private fun parseHttps(url: String): URI? {
        val uri = try {
            URI(url.trim())
        } catch (_: URISyntaxException) {
            return null
        }
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrEmpty()) return null
        // user@host links are not followed.
        if (uri.rawUserInfo != null) return null
        return uri
    }

    private fun queryOf(uri: URI): Map<String, String> {
        return uri.rawQuery.orEmpty().split('&')
            .mapNotNull { part ->
                val name = part.substringBefore('=')
                if (name.isEmpty() || !part.contains('=')) null else name to part.substringAfter('=')
            }
            // The first of a repeated name counts.
            .reversed()
            .toMap()
    }
}
