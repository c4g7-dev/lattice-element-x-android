/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.api

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/**
 * Lattice: an invite link of Lattice Server's invite service, `https://<host>/invite/<code>`.
 *
 * @property url the link, as the service writes it.
 * @property code the link's code.
 * @property baseUrl the invite service that made it, which previews and redeems it.
 */
data class ParsedInviteLink(
    val url: String,
    val code: String,
    val baseUrl: String,
)

/**
 * Lattice: reads invite links, as the desktop's `InviteLinks.ts` and `intercom-invite-links.ts` do.
 */
object InviteLinks {
    private val CODE_REGEX = Regex("^[ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789]{8}$")
    private val SCHEME_REGEX = Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE)
    private val HTTP_REGEX = Regex("^https?://", RegexOption.IGNORE_CASE)
    private const val PAGE_PATH = "/invite/"
    private const val API_PATH = "/_lattice/invites"
    private const val DEEP_LINK_SCHEME = "lattice"
    private const val DEEP_LINK_ACTION = "invite"

    /** Discord's invite links have the same shape; they are not ours. */
    private val FOREIGN_INVITE_HOSTS = listOf("discord.com", "discord.gg", "discordapp.com")

    /**
     * Reads an invite link the user typed or pasted, with or without `https://`. A bare code is not a link: which
     * server would it be for?
     *
     * @return the link, or null if [text] is not one.
     */
    fun parse(text: String): ParsedInviteLink? {
        var value = text.trim()
        if (value.isEmpty()) return null
        if (!SCHEME_REGEX.containsMatchIn(value)) value = "https://$value"
        val uri = try {
            URI(value)
        } catch (e: URISyntaxException) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (!isAllowedScheme(scheme, host) || uri.rawUserInfo != null) return null
        if (!host.contains('.') && !host.contains(':') && host != "localhost") return null
        val path = uri.rawPath ?: return null
        if (!path.startsWith(PAGE_PATH)) return null
        val code = path.removePrefix(PAGE_PATH).removeSuffix("/")
        if (!CODE_REGEX.matches(code)) return null
        val defaultPort = if (scheme == "https") 443 else 80
        val authority = if (uri.port == -1 || uri.port == defaultPort) host else "$host:${uri.port}"
        return ParsedInviteLink(
            url = "$scheme://$authority$PAGE_PATH$code",
            code = code,
            baseUrl = "$scheme://$authority$API_PATH",
        )
    }

    /**
     * Whether a link in a message is an invite link, which opens the Join screen rather than the browser.
     */
    fun isLatticeInviteLink(href: String): Boolean {
        val parsed = parse(href) ?: return false
        if (!HTTP_REGEX.containsMatchIn(href.trim())) return false
        val host = URI(parsed.url).host.lowercase()
        return FOREIGN_INVITE_HOSTS.none { foreign -> host == foreign || host.endsWith(".$foreign") }
    }

    /**
     * The invite link that a link in a message is, normalised, or null if it is not one: see [isLatticeInviteLink].
     */
    fun inviteLinkInMessage(href: String): String? = if (isLatticeInviteLink(href)) parse(href)?.url else null

    /**
     * Reads a `lattice://invite?url=<the link>` link, which the invite page's "Open in Lattice" button opens. The
     * link must be https.
     *
     * @return the invite link, or null if [deepLink] is not one.
     */
    fun parseDeepLink(deepLink: String): ParsedInviteLink? {
        val value = deepLink.trim()
        val schemeEnd = value.indexOf(':')
        if (schemeEnd < 0 || !value.substring(0, schemeEnd).equals(DEEP_LINK_SCHEME, ignoreCase = true)) return null
        // lattice://invite?url=… has the action as its host, lattice:invite?url=… as its path.
        val rest = value.substring(schemeEnd + 1).substringBefore('#')
        val action = rest.substringBefore('?').trimStart('/').trimEnd('/').lowercase()
        if (action != DEEP_LINK_ACTION) return null
        val query = rest.substringAfter('?', missingDelimiterValue = "")
        val target = query.split('&')
            .firstOrNull { it.substringBefore('=') == "url" }
            ?.substringAfter('=', missingDelimiterValue = "")
            ?.let { decode(it) }
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        if (!target.trim().startsWith("https://", ignoreCase = true)) return null
        return parse(target)?.takeIf { it.url.startsWith("https://") }
    }

    private fun isAllowedScheme(scheme: String, host: String): Boolean {
        if (scheme == "https") return true
        return scheme == "http" && (host == "localhost" || host == "127.0.0.1")
    }

    private fun decode(value: String): String? = try {
        URLDecoder.decode(value, Charsets.UTF_8.name())
    } catch (e: IllegalArgumentException) {
        null
    }
}
