/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.notifications

import io.element.android.libraries.architecture.AsyncAction

/**
 * Lattice: the settings of the built-in push connection, while it is the session's push provider.
 *
 * @property serverUrl the push server in use.
 * @property defaultServerUrl the push server used unless the user chooses another one.
 * @property isIgnoringBatteryOptimizations whether Android lets the app run in the background without restrictions.
 * @property showChangeServerDialog whether the dialog to change the push server is shown.
 * @property changeServerAction the change of push server under way, or its error.
 */
data class BuiltInPushSettingsState(
    val serverUrl: String,
    val defaultServerUrl: String,
    val isIgnoringBatteryOptimizations: Boolean,
    val showChangeServerDialog: Boolean,
    val changeServerAction: AsyncAction<Unit>,
) {
    val isDefaultServer: Boolean = serverUrl == defaultServerUrl
}
