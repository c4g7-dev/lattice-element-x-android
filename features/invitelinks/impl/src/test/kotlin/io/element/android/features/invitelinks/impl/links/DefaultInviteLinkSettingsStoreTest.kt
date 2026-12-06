/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.links

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultInviteLinkSettingsStoreTest {
    @Test
    fun `the last choices are kept, never and no limit too, and nothing saved gives 7 days without limit`() = runTest {
        val store = DefaultInviteLinkSettingsStore(FakePreferenceDataStoreFactory())
        assertThat(store.load()).isEqualTo(InviteLinkSettings.DEFAULT)
        store.save(InviteLinkSettings(expiresInS = 3600, maxUses = 25))
        assertThat(store.load()).isEqualTo(InviteLinkSettings(expiresInS = 3600, maxUses = 25))
        store.save(InviteLinkSettings(expiresInS = null, maxUses = null))
        assertThat(store.load()).isEqualTo(InviteLinkSettings(expiresInS = null, maxUses = null))
    }

    @Test
    fun `a choice that isn't one gives the default`() = runTest {
        val store = DefaultInviteLinkSettingsStore(FakePreferenceDataStoreFactory())
        store.save(InviteLinkSettings(expiresInS = 1234, maxUses = 25))
        assertThat(store.load()).isEqualTo(InviteLinkSettings.DEFAULT)
    }
}
