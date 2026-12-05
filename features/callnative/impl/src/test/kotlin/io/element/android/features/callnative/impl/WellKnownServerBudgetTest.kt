/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.callnative.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.features.callnative.impl.WellKnownServerBudget.Companion.clientWellKnownUrl
import io.element.android.features.callnative.impl.WellKnownServerBudget.Companion.parseServerEgressBudget
import io.element.android.libraries.matrix.test.FakeMatrixClient
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WellKnownServerBudgetTest {
    @Test
    fun `the budget is read from io_lattice_media`() {
        assertThat(parseServerEgressBudget(aWellKnown("20"))).isEqualTo(20.0)
        assertThat(parseServerEgressBudget(aWellKnown("2.5"))).isEqualTo(2.5)
        assertThat(parseServerEgressBudget(aWellKnown("0.001"))).isEqualTo(0.001)
        assertThat(parseServerEgressBudget(aWellKnown("100000"))).isEqualTo(100_000.0)
        assertThat(parseServerEgressBudget(aWellKnown("1e3"))).isEqualTo(1_000.0)
        assertThat(parseServerEgressBudget(aWellKnown("2.5E1"))).isEqualTo(25.0)
    }

    @Test
    fun `anything but a JSON number from 0,001 to 100 000 is no budget`() {
        listOf(
            "0",
            "0.0",
            "-20",
            "0.0009",
            "100000.5",
            "1e300",
            "1e400",
            "\"20\"",
            "true",
            "null",
            "[20]",
            "{\"mbps\":20}",
            // Not JSON numbers, whatever a lenient parser makes of them.
            "NaN",
            "Infinity",
            "20f",
            "0x14",
            "+20",
            "020",
            ".5",
        ).forEach { value ->
            assertThat(parseServerEgressBudget(aWellKnown(value))).isNull()
        }
    }

    @Test
    fun `a well-known without the budget, or that is not one, is no budget`() {
        listOf(
            "",
            "not json",
            "[]",
            "20",
            """{"m.homeserver":{"base_url":"https://matrix.example.org"}}""",
            """{"io.lattice.media":20}""",
            """{"io.lattice.media":{}}""",
            """{"io.lattice.media":{"server_egress_budget":20}}""",
            """{"io.lattice.media":[{"server_egress_budget_mbps":20}]}""",
            """{"io.lattice.media":null}""",
        ).forEach { json ->
            assertThat(parseServerEgressBudget(json)).isNull()
        }
    }

    @Test
    fun `the well-known is on the server name's host, without its port`() {
        assertThat(clientWellKnownUrl("example.org")).isEqualTo("https://example.org/.well-known/matrix/client")
        assertThat(clientWellKnownUrl("example.org:8448")).isEqualTo("https://example.org/.well-known/matrix/client")
        assertThat(clientWellKnownUrl("[2001:db8::1]:8448")).isEqualTo("https://[2001:db8::1]/.well-known/matrix/client")
        assertThat(clientWellKnownUrl("192.0.2.7")).isEqualTo("https://192.0.2.7/.well-known/matrix/client")
    }

    @Test
    fun `the session's client fetches it from the user's server name`() = runTest {
        val urls = mutableListOf<String>()
        val client = FakeMatrixClient(
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = { url ->
                urls += url
                Result.success(aWellKnown("20").encodeToByteArray())
            },
        )
        assertThat(WellKnownServerBudget(client).egressBudgetMbps()).isEqualTo(20.0)
        assertThat(urls).containsExactly("https://example.org/.well-known/matrix/client")
    }

    @Test
    fun `a server without a well-known has no budget`() = runTest {
        val client = FakeMatrixClient(
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = { Result.failure(IllegalStateException("404")) },
        )
        assertThat(WellKnownServerBudget(client).egressBudgetMbps()).isNull()
    }

    private fun aWellKnown(budget: String) =
        """{"m.homeserver":{"base_url":"https://matrix.example.org"},"io.lattice.media":{"server_egress_budget_mbps":$budget}}"""
}
