/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.data

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.intercomupdate.impl.logic.BundledPicture
import io.element.android.features.intercomupdate.impl.prompt.WhatsNewPicture
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.InputStream

fun interface WhatsNewPictureSource {
    /** The picture to show over the notes of the release [versionName]: the one the app was built with, where it is that release's. */
    suspend fun pictureFor(versionName: String): WhatsNewPicture?
}

/** Reads the picture the build bundled among the app's assets, see [BundledPicture]. */
@ContributesBinding(AppScope::class)
class AssetWhatsNewPictureSource(
    @ApplicationContext private val context: Context,
    private val dispatchers: CoroutineDispatchers,
) : WhatsNewPictureSource {
    override suspend fun pictureFor(versionName: String): WhatsNewPicture? = withContext(dispatchers.io) {
        val bundled = read(BundledPicture.NOTE_PATH) { it.readBytes().decodeToString() }
            ?.let(BundledPicture::read)
            ?.forRelease(versionName)
            ?: return@withContext null
        val bitmap = read(bundled.path) { BitmapFactory.decodeStream(it) } ?: return@withContext null
        WhatsNewPicture(alt = bundled.alt, painter = BitmapPainter(bitmap.asImageBitmap()))
    }

    /** What [block] reads of the asset at [path]; null where there is no such asset, as in a build without a picture. */
    private fun <T> read(path: String, block: (InputStream) -> T?): T? {
        return runCatchingExceptions { context.assets.open(path).use(block) }.getOrNull()
    }
}
