/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import io.element.android.features.miniplayer.api.VideoEmbeds
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull

/**
 * Lattice: reads link previews: the homeserver's (Open Graph fields, from `preview_url`), and those the sender's app
 * sent with a message, in its `com.beeper.linkpreviews` (MSC4095), with their picture encrypted in an encrypted room.
 */
object LinkPreviewParser {
    const val BUNDLE_FIELD = "com.beeper.linkpreviews"
    const val MATCHED_URL = "matched_url"
    const val IMAGE_ENCRYPTION = "beeper:image:encryption"

    private const val MAX_TITLE_LENGTH = 300
    private const val MAX_DESCRIPTION_LENGTH = 1000
    private val colorPattern = Regex("#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})")

    /**
     * The homeserver's preview of [url], from the Open Graph fields it returned, or null if there is nothing to show: no
     * field, or only what a plain link says ([GenericLinkPreviews]).
     */
    fun fromOpenGraph(url: String, json: String): LinkPreview? {
        val fields = parseObject(json) ?: return null
        return fromFields(url, fields)
    }

    /**
     * The previews the sender bundled into an event, from its JSON as the timeline has it (decrypted, in an encrypted
     * room); those of its latest edit, from [latestEditJson], win.
     */
    fun bundledIn(originalJson: String?, latestEditJson: String? = null): List<LinkPreview> {
        val edit = parseObject(latestEditJson)?.objectAt("content")?.objectAt("m.new_content")
        val content = edit ?: parseObject(originalJson)?.objectAt("content") ?: return emptyList()
        val entries = content[BUNDLE_FIELD] as? JsonArray ?: return emptyList()
        return entries.mapNotNull { entry ->
            val fields = entry as? JsonObject ?: return@mapNotNull null
            val url = fields.string(MATCHED_URL) ?: fields.string("og:url") ?: return@mapNotNull null
            fromFields(url, fields)
        }
    }

    private fun fromFields(url: String, fields: JsonObject): LinkPreview? {
        val ogVideo = fields.string("og:video:secure_url") ?: fields.string("og:video:url") ?: fields.string("og:video")
        val preview = LinkPreview(
            url = url,
            siteName = fields.string("og:site_name"),
            title = fields.string("og:title")?.take(MAX_TITLE_LENGTH),
            description = fields.string("og:description")?.take(MAX_DESCRIPTION_LENGTH),
            image = imageOf(fields),
            themeColor = (fields.string("theme-color") ?: fields.string("og:theme-color"))?.let(::parseColor),
            video = VideoEmbeds.parse(url) ?: ogVideo?.let(VideoEmbeds::parseVideoFile),
        )
        return preview.takeIf { it.hasContent && !GenericLinkPreviews.isGeneric(it) }
    }

    private fun imageOf(fields: JsonObject): LinkPreviewImage? {
        val encryption = fields.objectAt(IMAGE_ENCRYPTION)
        val source = if (encryption != null) {
            // An encrypted file, as an attachment's: the SDK reads it as the media source {"file": ...}.
            val url = encryption.string("url")?.takeIf { it.startsWith("mxc://") } ?: return null
            MediaSource(url = url, json = buildJsonObject { put("file", encryption) }.toString())
        } else {
            // Only the homeserver's media: a picture on another site is never loaded from it.
            val url = fields.string("og:image")?.takeIf { it.startsWith("mxc://") } ?: return null
            MediaSource(url = url)
        }
        return LinkPreviewImage(
            source = source,
            width = fields.number("og:image:width")?.toInt(),
            height = fields.number("og:image:height")?.toInt(),
            mimeType = fields.string("og:image:type"),
            size = fields.number("matrix:image:size"),
        )
    }

    /** A colour written `#rgb` or `#rrggbb`, as ARGB. */
    fun parseColor(value: String): Int? {
        val match = colorPattern.matchEntire(value.trim()) ?: return null
        val hex = match.groupValues[1].let { if (it.length == 3) it.map { c -> "$c$c" }.joinToString("") else it }
        return (0xFF000000 or hex.toLong(16)).toInt()
    }

    private fun parseObject(json: String?): JsonObject? {
        if (json.isNullOrBlank()) return null
        return try {
            Json.parseToJsonElement(json) as? JsonObject
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun JsonObject.objectAt(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.string(key: String): String? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun JsonObject.number(key: String): Long? {
        val element: JsonElement = this[key] ?: return null
        val content = (element as? JsonPrimitive)?.contentOrNull ?: return null
        return content.trim().toLongOrNull()?.takeIf { it >= 0 }
    }
}
