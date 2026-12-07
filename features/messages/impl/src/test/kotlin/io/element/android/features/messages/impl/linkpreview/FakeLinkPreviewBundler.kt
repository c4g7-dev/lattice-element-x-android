/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

class FakeLinkPreviewBundler(
    private val prepareLambda: suspend (String, String?, Boolean) -> Unit = { _, _, _ -> },
    private val readyBundleForLambda: (String, String?, Boolean) -> String? = { _, _, _ -> null },
) : LinkPreviewBundler {
    override suspend fun prepare(body: String, htmlBody: String?, isEncrypted: Boolean) = prepareLambda(body, htmlBody, isEncrypted)

    override fun readyBundleFor(body: String, htmlBody: String?, isEncrypted: Boolean): String? = readyBundleForLambda(body, htmlBody, isEncrypted)
}
