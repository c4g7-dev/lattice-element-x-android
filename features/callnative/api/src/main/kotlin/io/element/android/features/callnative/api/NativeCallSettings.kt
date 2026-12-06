/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.api

import io.element.android.call.api.ElementCallPreferences
import io.element.android.call.api.ElementCallVoiceSettings
import kotlinx.coroutines.flow.Flow

/**
 * Lattice: the user's own call settings for this session, read and changed with or without a call, as the desktop has
 * them in its user panel: the microphone and deafen every call joins with.
 *
 * The call component keeps them on the device: a running call takes a change at once, the next call joins with it.
 */
interface NativeCallSettings {
    /** The settings as they stand, or null while native calls are off, when there is nothing to show. */
    val state: Flow<NativeCallSettingsState?>

    /** Changes one setting. */
    fun change(change: NativeCallSettingsChange)
}

/** What [NativeCallSettings.state] says. */
data class NativeCallSettingsState(
    /** The microphone and deafen: the running call's, or what the next call joins with. */
    val voice: ElementCallVoiceSettings,
    val preferences: ElementCallPreferences,
)

/** One change to the user's call settings. */
sealed interface NativeCallSettingsChange {
    /** Unmuting while deafened undeafens too, as the call's own button does. */
    data class MicrophoneMuted(val muted: Boolean) : NativeCallSettingsChange

    /** Deafening mutes the microphone; undeafening puts it back as it was. */
    data class Deafened(val deafened: Boolean) : NativeCallSettingsChange
}
