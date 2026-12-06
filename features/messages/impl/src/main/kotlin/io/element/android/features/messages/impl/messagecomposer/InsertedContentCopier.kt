/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.androidutils.file.createTmpFile
import io.element.android.libraries.androidutils.file.safeDelete
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.InputStream

/**
 * Lattice: keeps a picture inserted into the composer (from the keyboard, pasted or dropped) readable until the
 * attachment tray sends it. The app may read it only for a while: a drop's grant ends as soon as its callback returns,
 * the keyboard's when the system collects it. So it is opened at once, and copied into the app's cache.
 */
fun interface InsertedContentCopier {
    /**
     * Opens [uri] at once, while the grant to read it holds. Call it from the callback that received it.
     *
     * @return the opened content, to be copied, or null if it cannot be read.
     */
    fun open(uri: Uri): InsertedContent?
}

fun interface InsertedContent {
    /**
     * Copies the content into the app's cache, and closes it.
     *
     * @return the copy, a temporary file of the app's own (deleted once sent or removed), or null if it failed.
     */
    suspend fun copyToCache(): InsertedContentCopy?
}

data class InsertedContentCopy(
    val uri: Uri,
    val mimeType: String?,
)

@ContributesBinding(AppScope::class)
class DefaultInsertedContentCopier(
    @ApplicationContext private val context: Context,
    private val dispatchers: CoroutineDispatchers,
) : InsertedContentCopier {
    override fun open(uri: Uri): InsertedContent? {
        val resolver = context.contentResolver
        return runCatchingExceptions {
            val mimeType = resolver.getType(uri)
            val input = resolver.openInputStream(uri) ?: return null
            InsertedContent { copy(input, mimeType) }
        }.onFailure {
            Timber.w(it, "An inserted item cannot be read")
        }.getOrNull()
    }

    private suspend fun copy(input: InputStream, mimeType: String?): InsertedContentCopy? = withContext(dispatchers.io) {
        // Named for its type: the file provider tells the type from the name.
        val extension = mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val file = context.createTmpFile(extension = extension)
        runCatchingExceptions {
            input.use { source -> file.outputStream().use { source.copyTo(it) } }
            InsertedContentCopy(
                uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
                mimeType = mimeType,
            )
        }.onFailure {
            Timber.w(it, "An inserted item could not be copied")
            file.safeDelete()
        }.getOrNull()
    }
}
