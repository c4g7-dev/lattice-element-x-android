/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.api.store

/**
 * Lattice: how the timeline draws messages, chosen in the settings as on the desktop (Appearance → Message layout).
 */
enum class MessageLayout {
    /**
     * As the desktop's, which is Discord's: everyone's messages on the left, the sender's avatar, name and the time on one
     * line above the text, no bubbles, and the following messages of the same sender under it without them.
     */
    Lattice,

    /** Element's bubbles: other people's messages on the left, one's own on the right. */
    Bubbles;

    companion object {
        /** Until the user picks one: the desktop's default. */
        val Default = Lattice

        /** The layout of a stored name, [Default] for none or one this version does not know. */
        fun fromStoredName(name: String?): MessageLayout = entries.firstOrNull { it.name == name } ?: Default
    }
}
