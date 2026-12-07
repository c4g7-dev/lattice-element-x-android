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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
 *
 * They are made while the message is written ([prepare]), and a message is sent at once with those that are ready
 * ([readyBundleFor]): it never waits for them, so it is in the timeline as soon as it is sent. The SDK's send queue
 * cannot hold a message back, nor add to one it holds, so a preview that comes later cannot go with it; its readers'
 * apps then look the link up themselves where their rules allow it (an unencrypted room), and an encrypted room shows
 * no card for it.
 */
interface LinkPreviewBundler {
    /**
     * Makes the previews of the links in a message being written, through the user's homeserver; in an encrypted room
     * also their pictures, encrypted and uploaded. What is made is kept for [readyBundleFor].
     */
    suspend fun prepare(body: String, htmlBody: String?, isEncrypted: Boolean)

    /**
     * The extra content to send with a message now: the previews of its links that are ready, as
     * `com.beeper.linkpreviews`; a link whose preview is not in yet is named alone (`matched_url`), so that the readers'
     * apps may look it up by their own rules. Null when none is ready. Never waits.
     */
    fun readyBundleFor(body: String, htmlBody: String?, isEncrypted: Boolean): String?
}

@ContributesBinding(SessionScope::class)
class DefaultLinkPreviewBundler(
    private val matrixClient: MatrixClient,
    private val repository: LinkPreviewRepository,
    private val dispatchers: CoroutineDispatchers,
) : LinkPreviewBundler {
    /**
     * The encrypted copies of previews' pictures made for this composer's room, by the homeserver's picture; null for
     * one too large to be sent. One that could not be loaded or uploaded is tried again as the message changes.
     */
    private val encryptedPictures = mutableMapOf<String, Picture?>()

    override suspend fun prepare(body: String, htmlBody: String?, isEncrypted: Boolean) {
        if (!repository.settings.filterNotNull().first().sendPreviews) return
        val urls = LinkPreviewUrls.extract(body, htmlBody?.let(Jsoup::parse))
        coroutineScope {
            urls.map { url ->
                async {
                    val image = repository.fetch(url)?.image
                    if (isEncrypted && image != null && !encryptedPictureKnown(image)) {
                        val knownSize = image.size ?: 0
                        val tooLarge = knownSize > MAX_ENCRYPTED_PICTURE_SIZE
                        val picture = if (tooLarge) null else encryptedPicture(image)
                        if (picture != null || tooLarge) {
                            synchronized(encryptedPictures) { encryptedPictures[image.source.safeUrl] = picture }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    override fun readyBundleFor(body: String, htmlBody: String?, isEncrypted: Boolean): String? {
        if (repository.settings.value?.sendPreviews != true) return null
        val urls = LinkPreviewUrls.extract(body, htmlBody?.let(Jsoup::parse))
        if (urls.isEmpty()) return null
        var ready = false
        val entries = urls.mapNotNull { url ->
            when {
                // Not looked up yet: named alone
                !repository.isKnown(url) -> buildJsonObject { put(MATCHED_URL, url) }
                // The homeserver has none: left out, as before
                else -> repository.cached(url)?.let { preview ->
                    ready = true
                    entryFor(preview, readyPicture(preview.image, isEncrypted))
                }
            }
        }
        if (!ready) return null
        return buildJsonObject {
            putJsonArray(BUNDLE_FIELD) { entries.forEach(::add) }
        }.toString()
    }

    private fun encryptedPictureKnown(image: LinkPreviewImage): Boolean =
        synchronized(encryptedPictures) { encryptedPictures.containsKey(image.source.safeUrl) }

    /** The picture as the message can carry it now: as it is, unencrypted; in an encrypted room its copy, if made. */
    private fun readyPicture(image: LinkPreviewImage?, isEncrypted: Boolean): Picture? = when {
        image == null -> null
        !isEncrypted -> Picture(image.source.safeUrl, encryption = null, size = image.size)
        else -> synchronized(encryptedPictures) { encryptedPictures[image.source.safeUrl] }
    }

    private fun entryFor(preview: LinkPreview, picture: Picture?): JsonObject {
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
     * For an encrypted room: the homeserver's picture, downloaded, encrypted with a key of its own and uploaded again;
     * without it the preview goes without a picture.
     */
    private suspend fun encryptedPicture(image: LinkPreviewImage): Picture? {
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
