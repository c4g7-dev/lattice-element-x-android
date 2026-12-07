/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import timber.log.Timber

/** Where a link's preview comes from, by the privacy rules shared with the desktop app. */
enum class LinkPreviewSource {
    /** No preview is shown. */
    None,

    /** The preview the sender's app sent with the message. */
    Bundled,

    /** The user's own homeserver fetches it, and so sees the link. */
    Homeserver,
}

/**
 * Lattice: the privacy rules. A bundled preview is shown in any room. Otherwise, in an unencrypted room, the user's
 * homeserver fetches it; in an encrypted one only if the user allowed it, as no server should learn the links of an
 * encrypted chat by default.
 */
fun linkPreviewSource(settings: LinkPreviewSettings, isEncrypted: Boolean, hasBundle: Boolean): LinkPreviewSource = when {
    !settings.showPreviews -> LinkPreviewSource.None
    hasBundle -> LinkPreviewSource.Bundled
    !isEncrypted -> LinkPreviewSource.Homeserver
    !settings.onlySenderPreviewsInEncryptedRooms -> LinkPreviewSource.Homeserver
    else -> LinkPreviewSource.None
}

/**
 * Lattice: the session's link previews: those the homeserver made, kept while the app runs, and the messages whose
 * preview cards their sender hid.
 */
@SingleIn(SessionScope::class)
@Inject
class LinkPreviewRepository(
    private val matrixClient: MatrixClient,
    sessionPreferencesStore: SessionPreferencesStore,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) {
    private val cache = object : LinkedHashMap<String, LinkPreview?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LinkPreview?>?): Boolean = size > MAX_CACHED_PREVIEWS
    }
    private val hidden = MutableStateFlow<Set<EventId>>(emptySet())

    /** The settings, or null until they are read. */
    val settings: StateFlow<LinkPreviewSettings?> = sessionPreferencesStore.getLinkPreviewSettings()
        .stateIn(sessionCoroutineScope, SharingStarted.Eagerly, null)

    /** The messages whose cards the user hid, until the app is closed. */
    val hiddenEventIds: StateFlow<Set<EventId>> = hidden.asStateFlow()

    /** The homeserver's preview of [url] if it was fetched already, or null. */
    fun cached(url: String): LinkPreview? = synchronized(cache) { cache[url] }

    /** Whether the homeserver was asked for [url]'s preview already, and answered (with one or with none). */
    fun isKnown(url: String): Boolean = synchronized(cache) { cache.containsKey(url) }

    /** The homeserver's preview of [url], fetched once; null if it has none. A failure is tried again next time. */
    suspend fun fetch(url: String): LinkPreview? {
        synchronized(cache) {
            if (cache.containsKey(url)) return cache[url]
        }
        return matrixClient.getUrlPreview(url)
            .map { json -> json?.let { LinkPreviewParser.fromOpenGraph(url, it) } }
            .onSuccess { preview -> synchronized(cache) { cache[url] = preview } }
            .onFailure { Timber.d(it, "No link preview") }
            .getOrNull()
    }

    fun hide(eventId: EventId) {
        hidden.update { it + eventId }
    }

    private companion object {
        const val MAX_CACHED_PREVIEWS = 300
    }
}
