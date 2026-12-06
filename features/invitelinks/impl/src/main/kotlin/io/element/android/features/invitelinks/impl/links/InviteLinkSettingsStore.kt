/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.links

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first

/**
 * Lattice: the last choices of "Edit invite link", which the next link of any space is made with.
 */
interface InviteLinkSettingsStore {
    suspend fun load(): InviteLinkSettings

    suspend fun save(settings: InviteLinkSettings)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultInviteLinkSettingsStore(
    preferenceDataStoreFactory: PreferenceDataStoreFactory,
) : InviteLinkSettingsStore {
    private val store = preferenceDataStoreFactory.create("lattice_invite_link_settings")
    private val expiresInKey = longPreferencesKey("expires_in_s")
    private val maxUsesKey = longPreferencesKey("max_uses")

    override suspend fun load(): InviteLinkSettings {
        val prefs = runCatchingExceptions { store.data.first() }.getOrNull() ?: return InviteLinkSettings.DEFAULT
        val expiresIn = prefs[expiresInKey] ?: return InviteLinkSettings.DEFAULT
        val maxUses = prefs[maxUsesKey] ?: return InviteLinkSettings.DEFAULT
        // 0 stands for never and no limit; anything that is no choice (any more) gives the default.
        val settings = InviteLinkSettings(expiresInS = expiresIn.takeIf { it != 0L }, maxUses = maxUses.takeIf { it != 0L })
        val isValid = settings.expiresInS in InviteLinkSettings.EXPIRY_CHOICES && settings.maxUses in InviteLinkSettings.MAX_USES_CHOICES
        return if (isValid) settings else InviteLinkSettings.DEFAULT
    }

    override suspend fun save(settings: InviteLinkSettings) {
        runCatchingExceptions {
            store.edit { prefs ->
                prefs[expiresInKey] = settings.expiresInS ?: 0L
                prefs[maxUsesKey] = settings.maxUses ?: 0L
            }
        }
    }
}
