/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.messages.impl.linkpreview.LinkPreviewParser.BUNDLE_FIELD
import io.element.android.features.messages.impl.linkpreview.LinkPreviewParser.IMAGE_ENCRYPTION
import io.element.android.features.messages.impl.linkpreview.LinkPreviewParser.MATCHED_URL
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.mediaupload.api.EncryptedAttachment
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.jsoup.Jsoup
import timber.log.Timber

/**
 * Lattice: the previews of a message's links, sent with it (MSC4095), so that its readers see them without their
 * servers learning the links, as the desktop app does.
 */
fun interface LinkPreviewBundler {
    /**
     * The extra content to send with a message: its links' previews, as `com.beeper.linkpreviews`, made through the
     * user's homeserver; in an encrypted room their pictures are encrypted. Null when there are none to send.
     */
    suspend fun bundleFor(body: String, htmlBody: String?, isEncrypted: Boolean): String?
}

@ContributesBinding(SessionScope::class)
class DefaultLinkPreviewBundler(
    private val matrixClient: MatrixClient,
    private val repository: LinkPreviewRepository,
    private val dispatchers: CoroutineDispatchers,
) : LinkPreviewBundler {
    override suspend fun bundleFor(body: String, htmlBody: String?, isEncrypted: Boolean): String? {
        if (!repository.settings.filterNotNull().first().sendPreviews) return null
        val urls = LinkPreviewUrls.extract(body, htmlBody?.let(Jsoup::parse))
        if (urls.isEmpty()) return null
        val entries = urls.mapNotNull { url -> repository.fetch(url)?.let { entryFor(it, isEncrypted) } }
        if (entries.isEmpty()) return null
        return buildJsonObject {
            putJsonArray(BUNDLE_FIELD) { entries.forEach(::add) }
        }.toString()
    }

    private suspend fun entryFor(preview: LinkPreview, isEncrypted: Boolean): JsonObject {
        val picture = preview.image?.let { picture(it, isEncrypted) }
        return buildJsonObject {
            put(MATCHED_URL, preview.url)
            preview.siteName?.let { put("og:site_name", it) }
            preview.title?.let { put("og:title", it) }
            preview.description?.let { put("og:description", it) }
            val video = preview.video
            if (video is VideoEmbed.File && video.url != preview.url) put("og:video", video.url)
            if (picture != null) {
                when (val encryption = picture.encryption) {
                    null -> put("og:image", picture.url)
                    else -> putEncryptedFile(IMAGE_ENCRYPTION, picture.url, encryption)
                }
                preview.image?.width?.let { put("og:image:width", it) }
                preview.image?.height?.let { put("og:image:height", it) }
                preview.image?.mimeType?.let { put("og:image:type", it) }
                picture.size?.let { put("matrix:image:size", it) }
            }
        }
    }

    private class Picture(val url: String, val encryption: EncryptedAttachment?, val size: Long?)

    /**
     * The homeserver's picture as it is, in an unencrypted room. In an encrypted room, it is downloaded, encrypted with
     * a key of its own, and uploaded again; without it the preview goes without a picture.
     */
    private suspend fun picture(image: LinkPreviewImage, isEncrypted: Boolean): Picture? {
        if (!isEncrypted) return Picture(image.source.safeUrl, encryption = null, size = image.size)
        val knownSize = image.size ?: 0
        if (knownSize > MAX_ENCRYPTED_PICTURE_SIZE) return null
        val plain = matrixClient.matrixMediaLoader.loadMediaContent(image.source)
            .onFailure { Timber.w(it, "The preview's picture could not be loaded") }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_ENCRYPTED_PICTURE_SIZE }
            ?: return null
        val encrypted = withContext(dispatchers.computation) { EncryptedAttachment.encrypt(plain) }
        return matrixClient.uploadMedia(mimeType = "application/octet-stream", data = encrypted.data)
            .onFailure { Timber.w(it, "The preview's picture could not be uploaded") }
            .map { url -> Picture(url, encrypted, plain.size.toLong()) }
            .getOrNull()
    }

    private fun JsonObjectBuilder.putEncryptedFile(key: String, url: String, encryption: EncryptedAttachment) {
        putJsonObject(key) {
            put("v", "v2")
            put("url", url)
            putJsonObject("key") {
                put("kty", "oct")
                putJsonArray("key_ops") {
                    add("encrypt")
                    add("decrypt")
                }
                put("alg", "A256CTR")
                put("k", encryption.key)
                put("ext", true)
            }
            put("iv", encryption.iv)
            putJsonObject("hashes") { put("sha256", encryption.sha256) }
        }
    }

    private companion object {
        const val MAX_ENCRYPTED_PICTURE_SIZE = 4L * 1024 * 1024
    }
}
