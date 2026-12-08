/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.miniplayer.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoEmbedsTest {
    private val id = "aBc_12-xYz9"

    @Test
    fun `every YouTube form plays`() {
        listOf(
            "https://youtube.com/watch?v=$id",
            "https://www.youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?v=$id",
            "https://www.youtube.com/watch?feature=share&v=$id",
            "https://www.youtube.com/live/$id",
            "https://www.youtube.com/embed/$id",
            "https://youtu.be/$id",
            "https://youtube-nocookie.com/embed/$id",
            "https://WWW.YouTube.com/watch?v=$id",
        ).forEach { url ->
            assertThat(VideoEmbeds.parse(url)).isEqualTo(VideoEmbed.YouTube(videoId = id, startSeconds = 0))
        }
    }

    @Test
    fun `a Short plays upright`() {
        listOf(
            "https://www.youtube.com/shorts/$id",
            "https://youtube.com/shorts/$id/",
            "https://m.youtube.com/shorts/$id?feature=share",
        ).forEach { url ->
            val embed = VideoEmbeds.parse(url)
            assertThat(embed).isEqualTo(VideoEmbed.YouTube(videoId = id, startSeconds = 0, isShort = true))
            assertThat(embed?.isPortrait).isTrue()
            // The same player as any video's
            assertThat(embed?.playerUrl).isEqualTo(VideoEmbed.YouTube(id, 0).playerUrl)
        }
        listOf("https://www.youtube.com/watch?v=$id", "https://youtu.be/$id", "https://www.youtube.com/live/$id").forEach { url ->
            assertThat(VideoEmbeds.parse(url)?.isPortrait).isFalse()
        }
        assertThat(VideoEmbed.Vimeo("76979871", null).isPortrait).isFalse()
    }

    @Test
    fun `YouTube start times`() {
        assertThat(VideoEmbeds.parse("https://youtu.be/$id?t=90")).isEqualTo(VideoEmbed.YouTube(id, 90))
        assertThat(VideoEmbeds.parse("https://youtu.be/$id?t=90s")).isEqualTo(VideoEmbed.YouTube(id, 90))
        assertThat(VideoEmbeds.parse("https://www.youtube.com/watch?v=$id&t=1m30s")).isEqualTo(VideoEmbed.YouTube(id, 90))
        assertThat(VideoEmbeds.parse("https://www.youtube.com/watch?v=$id&t=1h2m3s")).isEqualTo(VideoEmbed.YouTube(id, 3723))
        assertThat(VideoEmbeds.parse("https://www.youtube.com/embed/$id?start=42")).isEqualTo(VideoEmbed.YouTube(id, 42))
        assertThat(VideoEmbeds.parse("https://youtu.be/$id?t=soon")).isEqualTo(VideoEmbed.YouTube(id, 0))
        assertThat(VideoEmbeds.parseStartTime("2m")).isEqualTo(120)
        assertThat(VideoEmbeds.parseStartTime("")).isNull()
        assertThat(VideoEmbeds.parseStartTime("1x")).isNull()
    }

    @Test
    fun `the YouTube player`() {
        assertThat(VideoEmbed.YouTube(id, 90).playerUrl)
            .isEqualTo("https://www.youtube-nocookie.com/embed/$id?autoplay=1&start=90&rel=0&playsinline=1")
    }

    @Test
    fun `the players from where a video was left, or from the link's own start time`() {
        // YouTube: start=, in whole seconds, in place of the link's
        assertThat(VideoEmbed.YouTube(id, 90).playerUrlFrom(125.7))
            .isEqualTo("https://www.youtube-nocookie.com/embed/$id?autoplay=1&start=125&rel=0&playsinline=1")
        assertThat(VideoEmbed.YouTube(id, 90).playerUrlFrom(null)).isEqualTo(VideoEmbed.YouTube(id, 90).playerUrl)
        // Vimeo: #t= in the address's fragment
        assertThat(VideoEmbed.Vimeo("123456", "abc123").playerUrlFrom(75.2))
            .isEqualTo("https://player.vimeo.com/video/123456?autoplay=1&dnt=1&h=abc123#t=75s")
        assertThat(VideoEmbed.Vimeo("123456", null).playerUrlFrom(0.4)).isEqualTo("https://player.vimeo.com/video/123456?autoplay=1&dnt=1")
        assertThat(VideoEmbed.Vimeo("123456", null).playerUrlFrom(null)).isEqualTo(VideoEmbed.Vimeo("123456", null).playerUrl)
        // A file: the app's own player starts there itself
        assertThat(VideoEmbed.File("https://example.org/a.mp4").playerUrlFrom(30.0)).isNull()
    }

    @Test
    fun `YouTube rejects`() {
        listOf(
            // Not https.
            "http://www.youtube.com/watch?v=$id",
            // Not YouTube.
            "https://youtube.com.evil.org/watch?v=$id",
            "https://evil.org/youtube.com/watch?v=$id",
            "https://notyoutube.com/watch?v=$id",
            // Skipped.
            "https://music.youtube.com/watch?v=$id",
            // Not an id.
            "https://www.youtube.com/watch?v=short",
            "https://www.youtube.com/watch?v=${id}x",
            "https://youtu.be/$id/more",
            "https://www.youtube.com/channel/$id",
            "https://www.youtube.com/watch",
            "https://www.youtube.com/@someone",
            // A user name in the link.
            "https://user@youtube.com/watch?v=$id",
        ).forEach { url ->
            assertThat(VideoEmbeds.parse(url)).isNull()
        }
    }

    @Test
    fun `Vimeo plays, with the hash of an unlisted video`() {
        assertThat(VideoEmbeds.parse("https://vimeo.com/123456")).isEqualTo(VideoEmbed.Vimeo("123456", null))
        assertThat(VideoEmbeds.parse("https://vimeo.com/123456/abc123def0")).isEqualTo(VideoEmbed.Vimeo("123456", "abc123def0"))
        assertThat(VideoEmbeds.parse("https://player.vimeo.com/video/123456")).isEqualTo(VideoEmbed.Vimeo("123456", null))
        assertThat(VideoEmbeds.parse("https://player.vimeo.com/video/123456?h=abc123")).isEqualTo(VideoEmbed.Vimeo("123456", "abc123"))
        assertThat(VideoEmbed.Vimeo("123456", null).playerUrl).isEqualTo("https://player.vimeo.com/video/123456?autoplay=1&dnt=1")
        assertThat(VideoEmbed.Vimeo("123456", "abc123").playerUrl).isEqualTo("https://player.vimeo.com/video/123456?autoplay=1&dnt=1&h=abc123")
    }

    @Test
    fun `Vimeo rejects`() {
        listOf(
            "http://vimeo.com/123456",
            "https://vimeo.com/channels/staffpicks",
            "https://vimeo.com/about",
            "https://vimeo.com.evil.org/123456",
            "https://player.vimeo.com/123456",
        ).forEach { url ->
            assertThat(VideoEmbeds.parse(url)).isNull()
        }
    }

    @Test
    fun `a video file plays in the app's own player`() {
        listOf(
            "https://example.org/clips/harbour.mp4",
            "https://example.org/clips/harbour.webm",
            "https://example.org/clips/harbour.m4v",
            "https://example.org/clips/Harbour.MOV",
            "https://example.org/clips/harbour.mp4?token=1",
        ).forEach { url ->
            assertThat(VideoEmbeds.parse(url)).isEqualTo(VideoEmbed.File(url))
        }
        assertThat(VideoEmbed.File("https://example.org/a.mp4").playerUrl).isNull()
    }

    @Test
    fun `other links are normal cards`() {
        listOf(
            "http://example.org/clips/harbour.mp4",
            "https://example.org/clips/harbour.mp4.html",
            "https://example.org/clips/mp4",
            "https://www.twitch.tv/someone",
            "https://www.tiktok.com/@someone/video/123",
            "https://example.org/",
            "not a link",
            "",
        ).forEach { url ->
            assertThat(VideoEmbeds.parse(url)).isNull()
        }
    }
}
