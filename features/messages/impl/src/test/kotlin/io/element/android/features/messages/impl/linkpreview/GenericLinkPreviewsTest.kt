/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.VideoEmbed
import org.junit.Test

/** The same fixtures as the desktop app's `GenericCards.test.ts`. */
class GenericLinkPreviewsTest {
    @Test
    fun `the site's own name in a host`() {
        mapOf(
            "vm.tiktok.com" to "tiktok",
            "www.tiktok.com" to "tiktok",
            "instagram.com" to "instagram",
            "www.bbc.co.uk" to "bbc",
            "news.example.org" to "example",
            "x.com" to "x",
            "localhost" to "localhost",
        ).forEach { (host, brand) -> assertThat(GenericLinkPreviews.hostBrand(host)).isEqualTo(brand) }
    }

    @Test
    fun `names read alike whatever their case, spaces and signs`() {
        assertThat(GenericLinkPreviews.normaliseName("Tik-Tok ")).isEqualTo("tiktok")
        assertThat(GenericLinkPreviews.normaliseName("X (formerly Twitter)")).isEqualTo("xformerlytwitter")
        assertThat(GenericLinkPreviews.normaliseName("Café")).isEqualTo("cafe")
    }

    @Test
    fun `titles that say no more than the site's name`() {
        listOf(
            // What TikTok gives a robot for every link, short or not
            Triple("TikTok - Make Your Day", "https://vm.tiktok.com/ZTabc1234/", "vm.tiktok.com"),
            Triple("TikTok - Make Your Day", "https://www.tiktok.com/@harbourclips/video/7300000000000000001", "tiktok.com"),
            // Instagram and others behind their login
            Triple("Instagram", "https://www.instagram.com/reel/Cabc123xyz/", "instagram.com"),
            Triple("Log in • Instagram", "https://www.instagram.com/p/Cabc123xyz/", "Instagram"),
            Triple("Facebook - log in or sign up", "https://www.facebook.com/some.page", "facebook.com"),
            Triple("LinkedIn: Log In or Sign Up", "https://www.linkedin.com/posts/123", "linkedin.com"),
            Triple("X", "https://x.com/someone", "X"),
            Triple("news.example.org", "https://news.example.org/a", "news.example.org"),
            Triple("https://example.org/a", "https://example.org/a", "example.org"),
            Triple("", "https://example.org/a", "example.org"),
            Triple(null, "https://example.org/a", "example.org"),
            Triple("Harbour News", "https://news.example.org/a", "Harbour News"),
        ).forEach { (title, url, siteName) ->
            assertThat(GenericLinkPreviews.isGenericTitle(title, url, siteName)).isTrue()
        }
    }

    @Test
    fun `a page's own title is not generic`() {
        listOf(
            Triple("The harbour's new lights go on this weekend", "https://news.example.org/a", "Harbour News"),
            // A page's own title beside the site's name is longer than a slogan
            Triple("The harbour's new lights go on at last this weekend - Harbour News", "https://news.example.org/a", "Harbour News"),
            Triple("Weather station", "https://wiki.example.org/Weather_station", "wiki.example.org"),
            // The site's name inside a longer title is not the title
            Triple("TikTok creators meet in the harbour", "https://news.example.org/tiktok", "Harbour News"),
            Triple("Example Domain", "https://example.org/", "example.org"),
        ).forEach { (title, url, siteName) ->
            assertThat(GenericLinkPreviews.isGenericTitle(title, url, siteName)).isFalse()
        }
    }

    private val tiktok = aLinkPreview(
        url = "https://vm.tiktok.com/ZTabc1234/",
        siteName = null,
        title = "TikTok - Make Your Day",
        description = null,
        image = null,
    )

    @Test
    fun `a preview with only the site's name or slogan is generic, and so is one with its logo`() {
        assertThat(GenericLinkPreviews.isGeneric(tiktok)).isTrue()
        val instagramLogin = aLinkPreview(
            url = "https://www.instagram.com/reel/Cabc123xyz/",
            siteName = null,
            title = "Instagram",
            description = null,
            image = aLinkPreviewImage(width = 160, height = 160),
        )
        assertThat(GenericLinkPreviews.isGeneric(instagramLogin)).isTrue()
    }

    @Test
    fun `a preview with a description, a large picture or a video is kept`() {
        assertThat(GenericLinkPreviews.isGeneric(tiktok.copy(description = "A clip of the harbour at dusk"))).isFalse()
        assertThat(GenericLinkPreviews.isGeneric(tiktok.copy(image = aLinkPreviewImage(width = 1200, height = 630)))).isFalse()
        assertThat(GenericLinkPreviews.isGeneric(tiktok.copy(video = VideoEmbed.File("https://cdn.example.org/clip.mp4")))).isFalse()
        val notes = aLinkPreview(url = "https://example.org/notes", siteName = null, title = "Notes from the meeting", description = null, image = null)
        assertThat(GenericLinkPreviews.isGeneric(notes)).isFalse()
    }

    @Test
    fun `a site's name that only repeats the title`() {
        assertThat(GenericLinkPreviews.repeatsTitle("Instagram", "instagram")).isTrue()
        assertThat(GenericLinkPreviews.repeatsTitle("photos.example.org", "photos.example.org")).isTrue()
        assertThat(GenericLinkPreviews.repeatsTitle("Harbour News", "The harbour's new lights")).isFalse()
        assertThat(GenericLinkPreviews.repeatsTitle("", "")).isFalse()
        assertThat(GenericLinkPreviews.repeatsTitle("Harbour News", null)).isFalse()
    }
}
