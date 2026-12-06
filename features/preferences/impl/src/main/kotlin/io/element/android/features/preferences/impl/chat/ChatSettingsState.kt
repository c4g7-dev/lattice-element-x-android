/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.chat

import io.element.android.libraries.preferences.api.store.LinkPreviewSettings

/**
 * Lattice: the chat's settings, as on the desktop: the link previews'.
 *
 * @property linkPreviews the settings, or null while they are read.
 * @property eventSink receives the user's changes.
 */
data class ChatSettingsState(
    val linkPreviews: LinkPreviewSettings?,
    val eventSink: (ChatSettingsEvent) -> Unit,
)
