/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import android.content.Context
import androidx.core.content.edit
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class SharedPreferencesBuiltInPushStoreTest : RobolectricTest() {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `a server set before the homeserver could advertise one was picked by the user`() {
        legacyPreferences().edit { putString("server_url", "https://ntfy.example.org") }
        val store = SharedPreferencesBuiltInPushStore(context)
        assertThat(store.getChosenServerUrl()).isEqualTo("https://ntfy.example.org")
        assertThat(choosePushServer(store.getChosenServerUrl(), store.getAdvertisedServer("aClientSecret")).url)
            .isEqualTo("https://ntfy.example.org")
        assertThat(legacyPreferences().contains("server_url")).isFalse()
    }

    @Test
    fun `without a server set before, none is picked`() {
        val store = SharedPreferencesBuiltInPushStore(context)
        assertThat(store.getChosenServerUrl()).isNull()
    }

    @Test
    fun `the migration runs once`() {
        legacyPreferences().edit { putString("server_url", "https://ntfy.example.org") }
        SharedPreferencesBuiltInPushStore(context).setChosenServerUrl(null)
        // Should an older version write the old key again, it means nothing any more.
        legacyPreferences().edit { putString("server_url", "https://push.example.net") }
        assertThat(SharedPreferencesBuiltInPushStore(context).getChosenServerUrl()).isNull()
    }

    @Test
    fun `the chosen and the advertised servers are kept`() {
        val store = SharedPreferencesBuiltInPushStore(context)
        store.setChosenServerUrl("https://ntfy.sh")
        store.setAdvertisedServer("aClientSecret", AdvertisedPushServer("https://ntfy.example.org", lastFailureMillis = 1_765_000_000_000))
        val reopened = SharedPreferencesBuiltInPushStore(context)
        assertThat(reopened.getChosenServerUrl()).isEqualTo("https://ntfy.sh")
        assertThat(reopened.getAdvertisedServer("aClientSecret")).isEqualTo(AdvertisedPushServer("https://ntfy.example.org", lastFailureMillis = 1_765_000_000_000))
        assertThat(reopened.getAdvertisedServer("anotherClientSecret")).isNull()
        reopened.setAdvertisedServer("aClientSecret", null)
        assertThat(SharedPreferencesBuiltInPushStore(context).getAdvertisedServer("aClientSecret")).isNull()
    }

    private fun legacyPreferences() = context.getSharedPreferences("lattice_builtin_push", Context.MODE_PRIVATE)
}
