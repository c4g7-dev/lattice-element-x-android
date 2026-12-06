/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.pushproviders.api.PushServer
import io.element.android.libraries.pushproviders.api.PushServerSource
import org.junit.Test

class PushServerChoiceTest {
    @Test
    fun `the server the user picked comes first`() {
        assertThat(choosePushServer("https://push.example.net", AdvertisedPushServer("https://ntfy.example.org")))
            .isEqualTo(PushServer("https://push.example.net", PushServerSource.User))
        assertThat(choosePushServer("https://ntfy.sh", AdvertisedPushServer("https://ntfy.example.org")))
            .isEqualTo(PushServer("https://ntfy.sh", PushServerSource.User))
        assertThat(choosePushServer("https://push.example.net", null))
            .isEqualTo(PushServer("https://push.example.net", PushServerSource.User))
    }

    @Test
    fun `then the one the homeserver advertises`() {
        assertThat(choosePushServer(null, AdvertisedPushServer("https://ntfy.example.org")))
            .isEqualTo(PushServer("https://ntfy.example.org", PushServerSource.Homeserver))
    }

    @Test
    fun `then ntfy-sh`() {
        assertThat(choosePushServer(null, null)).isEqualTo(PushServer("https://ntfy.sh", PushServerSource.Default))
    }

    @Test
    fun `an advertised server which could not be used is skipped`() {
        assertThat(choosePushServer(null, AdvertisedPushServer("https://ntfy.example.org", lastFailureMillis = 1_765_000_000_000)))
            .isEqualTo(PushServer("https://ntfy.sh", PushServerSource.Default))
    }
}
