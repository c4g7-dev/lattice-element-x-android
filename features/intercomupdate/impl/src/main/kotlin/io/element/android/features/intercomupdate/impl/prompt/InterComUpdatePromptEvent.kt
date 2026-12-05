/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

sealed interface InterComUpdatePromptEvent {
    data object UpdateNow : InterComUpdatePromptEvent

    /** Not now: the release is not brought up again for a day. */
    data object Later : InterComUpdatePromptEvent

    /** Closes the progress or the failure; the update itself goes on. */
    data object Hide : InterComUpdatePromptEvent

    /** "What's new ›" of the release on offer: its notes, and those of the releases it skips. */
    data object ShowWhatsNew : InterComUpdatePromptEvent

    /** Opens or closes the row of a release before the newest one in "What's new". */
    data class ToggleEarlier(val versionName: String) : InterComUpdatePromptEvent

    /** "What's new" was closed, in whatever way: the notes of an offer give way to the offer again. */
    data object DismissWhatsNew : InterComUpdatePromptEvent

    /** The app is on screen again: the time has moved on, and what the user allowed may have changed. */
    data object Resumed : InterComUpdatePromptEvent
}
