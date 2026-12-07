/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import java.net.URI
import java.net.URISyntaxException
import java.text.Normalizer

/**
 * Lattice: previews that say nothing a plain link does not. Some sites give robots, among them the homeserver that
 * makes the previews, a generic page instead of the one linked: TikTok answers every link, short or not, with
 * "TikTok - Make Your Day" and nothing else; Instagram answers a post behind its login with "Instagram" and its logo.
 * Such a preview gets no card: the link in the message is enough.
 *
 * The same rule as the desktop app's (`GenericCards.ts`).
 */
object GenericLinkPreviews {
    /** At most this many words beside the site's name are a slogan ("Make Your Day"), not a page's title. */
    const val MAX_SLOGAN_WORDS = 6

    /** What separates a page's title from the site's name or slogan: "Title - Site", "Site | Slogan", "Site: Slogan". */
    private val titleSeparator = Regex("""\s[-–—|·•»]+\s|:\s""")

    /** The second-level domains under which a site's own name is one label further left: bbc.co.uk. */
    private val secondLevelDomains = setOf("co", "com", "org", "net", "gov", "edu", "ac", "or", "ne", "go")
    private val notLetterOrDigit = Regex("""[^\p{L}\p{N}]""")
    private val letterOrDigit = Regex("""[\p{L}\p{N}]""")
    private val whitespace = Regex("""\s+""")

    /** A name in lower case, letters and digits only: "TikTok", "tiktok" and "Tik-Tok" read the same. */
    fun normaliseName(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKD).lowercase().replace(notLetterOrDigit, "")

    /** The site's own name in a host: `tiktok` for vm.tiktok.com, `bbc` for www.bbc.co.uk. */
    fun hostBrand(host: String): String {
        val labels = host.lowercase().split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return labels.firstOrNull().orEmpty()
        val tld = labels[labels.size - 1]
        val second = labels[labels.size - 2]
        return if (labels.size >= 3 && tld.length == 2 && second in secondLevelDomains) labels[labels.size - 3] else second
    }

    /** The names a site goes by, normalised: its host's brand, its host, and the name it gives itself. */
    private fun siteNames(url: String, siteName: String?): Set<String> = buildSet {
        hostOf(url)?.removePrefix("www.")?.let { host ->
            add(normaliseName(hostBrand(host)))
            add(normaliseName(host))
        }
        siteName?.let { add(normaliseName(it)) }
        remove("")
    }

    private fun wordCount(text: String): Int = text.split(whitespace).count { letterOrDigit.containsMatchIn(it) }

    /**
     * Whether a title says no more than the site's name does: none, the link itself, or the site's name, alone or beside
     * a short slogan ("TikTok - Make Your Day", "Log in • Instagram"). A page's own title beside the site's name ("The
     * harbour's new lights go on this weekend - Harbour News") is longer than a slogan.
     */
    fun isGenericTitle(title: String?, url: String, siteName: String?): Boolean {
        val text = title?.trim().orEmpty()
        if (text.isEmpty() || text == url) return true
        val names = siteNames(url, siteName)
        if (normaliseName(text) in names) return true
        val parts = text.split(titleSeparator)
        if (parts.size < 2) return false
        val named = parts.indexOfFirst { normaliseName(it) in names }
        if (named < 0) return false
        return wordCount(parts.filterIndexed { index, _ -> index != named }.joinToString(" ")) <= MAX_SLOGAN_WORDS
    }

    /**
     * Whether a preview says nothing a plain link does not: it plays no video, has no description, no large picture (a
     * small one is most likely the site's logo), and its title says no more than the site's name ([isGenericTitle]).
     */
    fun isGeneric(preview: LinkPreview): Boolean {
        if (preview.video != null) return false
        if (!preview.description.isNullOrBlank()) return false
        if (preview.layout == LinkPreviewLayout.LargeImage) return false
        return isGenericTitle(preview.title, preview.url, preview.displaySiteName)
    }

    /** Whether the site's name only repeats the title ("Instagram" over "Instagram"): it is then left out. */
    fun repeatsTitle(siteName: String, title: String?): Boolean {
        val name = normaliseName(siteName)
        return name.isNotEmpty() && name == normaliseName(title.orEmpty())
    }

    private fun hostOf(url: String): String? = try {
        URI(url.trim()).host
    } catch (_: URISyntaxException) {
        null
    }
}
