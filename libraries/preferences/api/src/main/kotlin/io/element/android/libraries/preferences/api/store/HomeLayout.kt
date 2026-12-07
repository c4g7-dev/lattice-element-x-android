/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.preferences.api.store

/**
 * Lattice: how the home screen is laid out, chosen in the settings.
 */
enum class HomeLayout {
    /**
     * As the desktop's, which is Discord's on a phone: a rail of spaces down the left (Home, then each space), and beside
     * it the channels of what is selected, in categories.
     */
    Lattice,

    /** Element's: one list of every chat, the spaces in a tab of their own. */
    Classic;

    companion object {
        /** Until the user picks one: the desktop's. */
        val Default = Lattice

        /** The layout of a stored name, [Default] for none or one this version does not know. */
        fun fromStoredName(name: String?): HomeLayout = entries.firstOrNull { it.name == name } ?: Default
    }
}
