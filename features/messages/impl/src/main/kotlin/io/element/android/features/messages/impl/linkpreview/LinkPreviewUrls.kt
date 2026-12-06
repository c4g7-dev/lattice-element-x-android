/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import org.jsoup.nodes.Document
import java.net.URI
import java.net.URISyntaxException

/**
 * Lattice: the links of a message that may show a preview card: `http` and `https` links, not in code, not a
 * Matrix permalink; each once, at most [MAX_LINK_PREVIEWS].
 */
object LinkPreviewUrls {
    const val MAX_LINK_PREVIEWS = 3

    private val urlPattern = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
    private val fencedCode = Regex("```[\\s\\S]*?(```|$)")
    private val inlineCode = Regex("`[^`\\n]*`")
    private const val TRAILING_PUNCTUATION = ".,;:!?'\"*_~>"
    private val ignoredHosts = setOf("matrix.to")

    fun extract(body: String, htmlDocument: Document?): List<String> {
        val candidates = if (htmlDocument != null) fromHtml(htmlDocument) else fromText(body)
        return candidates
            .map(::trimEnd)
            .filter(::isPreviewable)
            .distinct()
            .take(MAX_LINK_PREVIEWS)
    }

    private fun fromHtml(document: Document): List<String> {
        val copy = document.clone()
        // Code, and the quoted message of a reply, show no previews.
        copy.select("code, pre, mx-reply").remove()
        val links = copy.select("a[href]").map { it.attr("href") }
        val bareLinks = urlPattern.findAll(copy.text()).map { it.value }
        return links + bareLinks
    }

    private fun fromText(body: String): List<String> {
        val withoutCode = body.replace(fencedCode, " ").replace(inlineCode, " ")
        return urlPattern.findAll(withoutCode).map { it.value }.toList()
    }

    /** "(see https://example.org/a)." ends with the link's ")" only if the link opened one. */
    private fun trimEnd(url: String): String {
        var result = url
        while (result.isNotEmpty()) {
            val last = result.last()
            result = when {
                last in TRAILING_PUNCTUATION -> result.dropLast(1)
                last == ')' && result.count { it == '(' } < result.count { it == ')' } -> result.dropLast(1)
                else -> return result
            }
        }
        return result
    }

    private fun isPreviewable(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return false
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        return (scheme == "https" || scheme == "http") && !host.isNullOrEmpty() && host !in ignoredHosts && uri.rawUserInfo == null
    }
}
