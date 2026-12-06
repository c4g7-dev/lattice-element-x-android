/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import com.google.common.truth.Truth.assertThat
import org.jsoup.Jsoup
import org.junit.Test

class LinkPreviewUrlsTest {
    @Test
    fun `links of a plain message`() {
        assertThat(LinkPreviewUrls.extract("See https://example.org/a, and (https://example.org/b).", null))
            .containsExactly("https://example.org/a", "https://example.org/b")
            .inOrder()
        assertThat(LinkPreviewUrls.extract("A wiki page: https://example.org/wiki/Harbour_(town)!", null))
            .containsExactly("https://example.org/wiki/Harbour_(town)")
        assertThat(LinkPreviewUrls.extract("http://example.org/old", null)).containsExactly("http://example.org/old")
    }

    @Test
    fun `at most three, each once`() {
        val body = (1..5).joinToString(" ") { "https://example.org/$it" } + " https://example.org/1"
        assertThat(LinkPreviewUrls.extract(body, null))
            .containsExactly("https://example.org/1", "https://example.org/2", "https://example.org/3")
            .inOrder()
    }

    @Test
    fun `no previews for code, permalinks and other schemes`() {
        val body = """
            `https://example.org/inline`
            ```
            https://example.org/block
            ```
            https://matrix.to/#/@someone:example.org
            mailto:someone@example.org ftp://example.org/file
            https://user@example.org/a
        """.trimIndent()
        assertThat(LinkPreviewUrls.extract(body, null)).isEmpty()
    }

    @Test
    fun `links of a formatted message, not in code nor in a reply's quote`() {
        val html = """
            <mx-reply><blockquote><a href="https://example.org/quoted">quoted</a></blockquote></mx-reply>
            <p>Read <a href="https://example.org/article">this</a> and https://example.org/bare</p>
            <pre><code>https://example.org/code</code></pre>
            <a href="https://matrix.to/#/@someone:example.org">Someone</a>
        """.trimIndent()
        assertThat(LinkPreviewUrls.extract("Read this and https://example.org/bare", Jsoup.parse(html)))
            .containsExactly("https://example.org/article", "https://example.org/bare")
            .inOrder()
    }
}
