/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.logic

import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The picture the app was built with, which "What's new" shows over the notes of its own release. The build
 * (`WhatsNewPictureTask` of the Gradle plugins) copies the file of the main repository's docs/images that the first
 * picture of the release's section of CHANGELOG.md names into the app's assets, `whats-new/<file>`, beside a note of
 * which it is, `whats-new/picture.json`. Nothing is loaded from the network: a release that is not the one the app was
 * built as (an update not installed yet, a release that was skipped) or a build without the changelog beside it has no
 * picture, and the dialog shows a band with Lattice's mark instead.
 */
data class BundledPicture(
    /** e.g. `26.11.1-lattice.21` (`26.11.1-intercom.20` up to that one). */
    val versionName: String,
    /** e.g. `android-roles-timeline.png`. */
    val file: String,
    /** What the picture shows: its alt text in the release's notes. */
    val alt: String,
) {
    /** The path of the picture among the app's assets. */
    val path: String get() = "$DIRECTORY/$file"

    /** This picture where it is that of the release [versionName], the newest one "What's new" shows; else null. */
    fun forRelease(versionName: String): BundledPicture? = takeIf { it.versionName == versionName }

    companion object {
        /** Where the build puts the picture and its note among the app's assets. */
        const val DIRECTORY = "whats-new"
        const val NOTE_PATH = "$DIRECTORY/picture.json"

        private val version = Regex("""^\d+\.\d+\.\d+-(?:lattice|intercom)\.\d+$""")
        private val fileName = Regex("""^[A-Za-z0-9][A-Za-z0-9._-]*\.(?:png|jpe?g|webp|gif)$""", RegexOption.IGNORE_CASE)
        private val json = Json { ignoreUnknownKeys = true }

        /** What the note says, where it says it as the build writes it; null for anything else. */
        fun read(note: String): BundledPicture? {
            val read = runCatchingExceptions { json.decodeFromString<Note>(note) }.getOrNull() ?: return null
            if (!version.matches(read.version) || !fileName.matches(read.file)) return null
            return BundledPicture(read.version, read.file, read.alt.trim())
        }
    }

    @Serializable
    private data class Note(val version: String, val file: String, val alt: String = "")
}
