/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class LinkPreviewParserTest {
    @Test
    fun `the homeserver's preview`() {
        val json = """
            {
              "og:title": "A walk along the harbour",
              "og:description": "Seven kilometres of quays.",
              "og:site_name": "Example News",
              "og:image": "mxc://example.org/abc",
              "og:image:width": 1200,
              "og:image:height": "630",
              "og:image:type": "image/jpeg",
              "matrix:image:size": 102400
            }
        """.trimIndent()
        val preview = LinkPreviewParser.fromOpenGraph("https://example.org/a", json)
        assertThat(preview).isEqualTo(
            LinkPreview(
                url = "https://example.org/a",
                siteName = "Example News",
                title = "A walk along the harbour",
                description = "Seven kilometres of quays.",
                image = LinkPreviewImage(MediaSource("mxc://example.org/abc"), 1200, 630, "image/jpeg", 102_400),
                themeColor = null,
                video = null,
            )
        )
        assertThat(preview?.layout).isEqualTo(LinkPreviewLayout.LargeImage)
    }

    @Test
    fun `a picture on another site is never loaded`() {
        val preview = LinkPreviewParser.fromOpenGraph("https://example.org/a", """{"og:title":"T","og:image":"https://tracker.example.org/p.png"}""")
        assertThat(preview?.image).isNull()
    }

    @Test
    fun `nothing to show, no preview`() {
        assertThat(LinkPreviewParser.fromOpenGraph("https://example.org/a", """{"og:title":"  "}""")).isNull()
        assertThat(LinkPreviewParser.fromOpenGraph("https://example.org/a", "{}")).isNull()
        assertThat(LinkPreviewParser.fromOpenGraph("https://example.org/a", "not json")).isNull()
        assertThat(LinkPreviewParser.fromOpenGraph("https://example.org/a", "[1]")).isNull()
    }

    @Test
    fun `a video link is a video card, and so is a preview whose og-video is a file`() {
        val youTube = LinkPreviewParser.fromOpenGraph("https://youtu.be/aBc_12-xYz9?t=90", """{"og:title":"Bread"}""")
        assertThat(youTube?.video).isEqualTo(VideoEmbed.YouTube("aBc_12-xYz9", 90))
        val file = LinkPreviewParser.fromOpenGraph(
            "https://example.org/watch/1",
            """{"og:title":"Clip","og:video":"https://cdn.example.org/clip.webm"}""",
        )
        assertThat(file?.video).isEqualTo(VideoEmbed.File("https://cdn.example.org/clip.webm"))
        val notPlayable = LinkPreviewParser.fromOpenGraph(
            "https://example.org/watch/2",
            """{"og:title":"Clip","og:video":"https://example.org/player.html"}""",
        )
        assertThat(notPlayable?.video).isNull()
    }

    @Test
    fun `the site's colour`() {
        assertThat(LinkPreviewParser.parseColor("#ff0000")).isEqualTo(0xFFFF0000.toInt())
        assertThat(LinkPreviewParser.parseColor("#0f0")).isEqualTo(0xFF00FF00.toInt())
        assertThat(LinkPreviewParser.parseColor("red")).isNull()
        assertThat(LinkPreviewParser.parseColor("#12345")).isNull()
        val preview = LinkPreviewParser.fromOpenGraph("https://example.org/a", """{"og:title":"T","theme-color":"#336699"}""")
        assertThat(preview?.themeColor).isEqualTo(0xFF336699.toInt())
    }

    @Test
    fun `the previews bundled in a message, with an encrypted picture`() {
        val event = """
            {
              "type": "m.room.message",
              "content": {
                "msgtype": "m.text",
                "body": "https://example.org/a and https://example.org/b",
                "com.beeper.linkpreviews": [
                  {
                    "matched_url": "https://example.org/a",
                    "og:title": "First",
                    "og:image:width": 300,
                    "og:image:height": 300,
                    "beeper:image:encryption": {
                      "v": "v2",
                      "url": "mxc://example.org/encrypted",
                      "key": {"kty": "oct", "key_ops": ["encrypt", "decrypt"], "alg": "A256CTR", "k": "a2V5", "ext": true},
                      "iv": "aXY",
                      "hashes": {"sha256": "aGFzaA"}
                    }
                  },
                  {"matched_url": "https://example.org/b", "og:description": "Second", "og:image": "mxc://example.org/plain"},
                  {"og:title": "No link"},
                  "not an object"
                ]
              }
            }
        """.trimIndent()
        val previews = LinkPreviewParser.bundledIn(event)
        assertThat(previews.map { it.url }).containsExactly("https://example.org/a", "https://example.org/b").inOrder()
        val encrypted = previews[0].image!!
        assertThat(encrypted.isEncrypted).isTrue()
        assertThat(encrypted.source.safeUrl).isEqualTo("mxc://example.org/encrypted")
        // The SDK reads an encrypted media source as {"file": <the encrypted file>}.
        val file = Json.parseToJsonElement(encrypted.source.json!!).jsonObject["file"]!!.jsonObject
        assertThat(file["url"]!!.jsonPrimitive.content).isEqualTo("mxc://example.org/encrypted")
        assertThat(file["iv"]!!.jsonPrimitive.content).isEqualTo("aXY")
        assertThat(previews[0].layout).isEqualTo(LinkPreviewLayout.Thumbnail)
        assertThat(previews[1].image).isEqualTo(LinkPreviewImage(MediaSource("mxc://example.org/plain"), null, null, null, null))
        assertThat(previews[1].image!!.isEncrypted).isFalse()
    }

    @Test
    fun `an edit's previews win`() {
        val original = """{"content":{"body":"x","com.beeper.linkpreviews":[{"matched_url":"https://example.org/a","og:title":"Old"}]}}"""
        val edit = """{"content":{"m.new_content":{"body":"y","com.beeper.linkpreviews":[{"matched_url":"https://example.org/b","og:title":"New"}]}}}"""
        assertThat(LinkPreviewParser.bundledIn(original, edit).map { it.title }).containsExactly("New")
        assertThat(LinkPreviewParser.bundledIn(original, null).map { it.title }).containsExactly("Old")
        assertThat(LinkPreviewParser.bundledIn(null, null)).isEmpty()
        assertThat(LinkPreviewParser.bundledIn("""{"content":{"body":"x"}}""")).isEmpty()
    }

    @Test
    fun `the layout - a wide picture spans the card, others are thumbnails`() {
        fun layoutOf(width: Int?, height: Int?) = aLinkPreview(image = aLinkPreviewImage(width, height)).layout
        assertThat(layoutOf(1200, 630)).isEqualTo(LinkPreviewLayout.LargeImage)
        assertThat(layoutOf(400, 300)).isEqualTo(LinkPreviewLayout.LargeImage)
        assertThat(layoutOf(400, null)).isEqualTo(LinkPreviewLayout.LargeImage)
        assertThat(layoutOf(399, 200)).isEqualTo(LinkPreviewLayout.Thumbnail)
        assertThat(layoutOf(800, 800)).isEqualTo(LinkPreviewLayout.Thumbnail)
        assertThat(layoutOf(600, 900)).isEqualTo(LinkPreviewLayout.Thumbnail)
        assertThat(layoutOf(null, null)).isEqualTo(LinkPreviewLayout.Thumbnail)
        assertThat(aLinkPreview(image = null).layout).isEqualTo(LinkPreviewLayout.TextOnly)
        // A video always has its picture, or a black one, across the card, with its ▶.
        assertThat(aLinkPreview(image = null, video = VideoEmbed.Vimeo("1", null)).layout).isEqualTo(LinkPreviewLayout.LargeImage)
        assertThat(aLinkPreview(image = aLinkPreviewImage(100, 100), video = VideoEmbed.Vimeo("1", null)).layout).isEqualTo(LinkPreviewLayout.LargeImage)
    }

    @Test
    fun `the site's name, otherwise the host`() {
        assertThat(aLinkPreview(siteName = "Example").displaySiteName).isEqualTo("Example")
        assertThat(aLinkPreview(url = "https://www.example.org/a", siteName = null).displaySiteName).isEqualTo("example.org")
        assertThat(aLinkPreview(url = "https://docs.example.org/a", siteName = " ").displaySiteName).isEqualTo("docs.example.org")
    }

    @Test
    fun `a page that says nothing a plain link does not gives no card`() {
        // What Synapse's own parser makes of TikTok's page for its robot, for a short link and a full one alike
        val tiktok = """{"og:title":"TikTok - Make Your Day","og:description":null}"""
        assertThat(LinkPreviewParser.fromOpenGraph("https://vm.tiktok.com/ZTabc1234/", tiktok)).isNull()
        assertThat(LinkPreviewParser.fromOpenGraph("https://www.tiktok.com/@harbourclips/video/7300000000000000001", tiktok)).isNull()
        // Instagram's login page: its name and its logo
        val instagramLogin = """{"og:title":"Instagram","og:image":"mxc://example.org/logo","og:image:width":160,"og:image:height":160}"""
        assertThat(LinkPreviewParser.fromOpenGraph("https://www.instagram.com/reel/Cabc123xyz/", instagramLogin)).isNull()
        // Nor is such a preview bundled in a message
        val event = """
            {"content":{"body":"x","com.beeper.linkpreviews":[{"matched_url":"https://vm.tiktok.com/ZTabc1234/","og:title":"TikTok - Make Your Day"}]}}
        """.trimIndent()
        assertThat(LinkPreviewParser.bundledIn(event)).isEmpty()
    }

    @Test
    fun `a page that says something keeps its card`() {
        val post = LinkPreviewParser.fromOpenGraph(
            "https://www.instagram.com/p/Cabc123xyz/",
            """
                {"og:site_name":"Instagram","og:title":"Harbour Clips on Instagram: \"Lights on the quay tonight\"",
                "og:description":"120 likes, 4 comments - harbourclips on December 1, 2026: \"Lights on the quay tonight\"",
                "og:image":"mxc://example.org/post","og:image:width":1080,"og:image:height":1350}
            """.trimIndent(),
        )
        assertThat(post?.title).isEqualTo("Harbour Clips on Instagram: \"Lights on the quay tonight\"")
        val article = LinkPreviewParser.fromOpenGraph(
            "https://news.example.org/harbour-lights",
            """{"og:site_name":"Harbour News","og:title":"The harbour's new lights go on this weekend"}""",
        )
        assertThat(article?.title).isEqualTo("The harbour's new lights go on this weekend")
        // A site with only a picture: the picture, under the host
        val picture = LinkPreviewParser.fromOpenGraph(
            "https://photos.example.org/p/1",
            """{"og:image":"mxc://example.org/photo","og:image:width":1200,"og:image:height":800}""",
        )
        assertThat(picture?.layout).isEqualTo(LinkPreviewLayout.LargeImage)
        assertThat(picture?.siteLabel).isEqualTo("photos.example.org")
    }

    @Test
    fun `what the card shows - the site's name unless it repeats the title, no description on a video site's card`() {
        assertThat(aLinkPreview(siteName = "Example News").siteLabel).isEqualTo("Example News")
        assertThat(aLinkPreview(siteName = "Instagram", title = "Instagram").siteLabel).isNull()
        assertThat(aLinkPreview(video = VideoEmbed.YouTube("aBc_12-xYz9", 0)).cardDescription).isNull()
        assertThat(aLinkPreview(video = VideoEmbed.Vimeo("76979871", null)).cardDescription).isNull()
        val file = aLinkPreview(video = VideoEmbed.File("https://cdn.example.org/clip.webm"))
        assertThat(file.cardDescription).isEqualTo(file.description)
        assertThat(aLinkPreview(title = "Same words", description = "Same words").cardDescription).isNull()
    }
}
