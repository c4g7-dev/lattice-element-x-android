/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.pushproviders.builtin.DefaultPushServerDiscovery.Companion.clientWellKnownUrl
import io.element.android.libraries.pushproviders.builtin.DefaultPushServerDiscovery.Companion.parseNtfyServerUrl
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class DefaultPushServerDiscoveryTest {
    @Test
    fun `the ntfy server of Lattice Server's well-known`() {
        val wellKnown = """
            {
              "m.homeserver": {"base_url": "https://matrix.example.org"},
              "io.lattice.media": {"server_egress_budget_mbps": 80},
              "io.lattice.push": {"ntfy_url": "https://ntfy.example.org"}
            }
        """.trimIndent()
        assertThat(parseNtfyServerUrl(wellKnown)).isEqualTo("https://ntfy.example.org")
    }

    @Test
    fun `the address is stored as the settings store it`() {
        assertThat(parseNtfyServerUrl(aWellKnown("https://ntfy.example.org/"))).isEqualTo("https://ntfy.example.org")
        assertThat(parseNtfyServerUrl(aWellKnown("https://ntfy.example.org:443"))).isEqualTo("https://ntfy.example.org")
        assertThat(parseNtfyServerUrl(aWellKnown("https://ntfy.example.org:8443"))).isEqualTo("https://ntfy.example.org:8443")
        assertThat(parseNtfyServerUrl(aWellKnown("HTTPS://NTFY.example.org"))).isEqualTo("https://ntfy.example.org")
        assertThat(parseNtfyServerUrl(aWellKnown("https://[2001:db8::1]:8443"))).isEqualTo("https://[2001:db8::1]:8443")
    }

    @Test
    fun `no server where there is none`() {
        assertThat(parseNtfyServerUrl("""{"m.homeserver": {"base_url": "https://matrix.example.org"}}""")).isNull()
        assertThat(parseNtfyServerUrl("""{"io.lattice.push": {}}""")).isNull()
        assertThat(parseNtfyServerUrl("""{"io.lattice.push": "https://ntfy.example.org"}""")).isNull()
        assertThat(parseNtfyServerUrl("""{"io.lattice.push": {"ntfy_url": null}}""")).isNull()
        assertThat(parseNtfyServerUrl("""{"io.lattice.push": {"ntfy_url": 443}}""")).isNull()
        assertThat(parseNtfyServerUrl("""{"io.lattice.push": {"ntfy_url": ["https://ntfy.example.org"]}}""")).isNull()
        assertThat(parseNtfyServerUrl("""{"org.lattice.push": {"ntfy_url": "https://ntfy.example.org"}}""")).isNull()
        assertThat(parseNtfyServerUrl("""["io.lattice.push"]""")).isNull()
        assertThat(parseNtfyServerUrl("<html>Not found</html>")).isNull()
        assertThat(parseNtfyServerUrl("")).isNull()
    }

    @Test
    fun `only https`() {
        assertThat(parseNtfyServerUrl(aWellKnown("http://ntfy.example.org"))).isNull()
        assertThat(parseNtfyServerUrl(aWellKnown("http://localhost:8080"))).isNull()
        assertThat(parseNtfyServerUrl(aWellKnown("wss://ntfy.example.org"))).isNull()
        assertThat(parseNtfyServerUrl(aWellKnown("ntfy.example.org"))).isNull()
        assertThat(parseNtfyServerUrl(aWellKnown("//ntfy.example.org"))).isNull()
    }

    @Test
    fun `no path tricks, users, queries or fragments`() {
        listOf(
            "https://ntfy.example.org/up",
            "https://ntfy.example.org/../evil",
            "https://ntfy.example.org/%2e%2e/",
            "https://ntfy.example.org//",
            "https://ntfy.example.org?x=1",
            "https://ntfy.example.org/?",
            "https://ntfy.example.org#up",
            "https://user@ntfy.example.org",
            "https://user:secret@ntfy.example.org",
            "https://ntfy.example.org@evil.example.org",
            "https://ntfy.example.org\\@evil.example.org",
            "https://ntfy.example.org\\evil",
            "https:/ntfy.example.org",
            "https://",
            "https:// ntfy.example.org",
            " https://ntfy.example.org",
            "https://ntfy.example.org\n",
            "https://ntfy.example.org:notaport",
            "https://ntfy.example.org:99999",
        ).forEach { url ->
            assertThat(parseNtfyServerUrl(aWellKnown(url))).isNull()
        }
    }

    @Test
    fun `the well-known is on the host of the user id's server name`() {
        assertThat(clientWellKnownUrl("example.org")).isEqualTo("https://example.org/.well-known/matrix/client")
        assertThat(clientWellKnownUrl("example.org:8448")).isEqualTo("https://example.org/.well-known/matrix/client")
        assertThat(clientWellKnownUrl("[2001:db8::1]:8448")).isEqualTo("https://[2001:db8::1]/.well-known/matrix/client")
    }

    @Test
    fun `findAdvertisedServer reads the well-known of the session's server`() = runTest {
        val urls = mutableListOf<String>()
        val client = FakeMatrixClient(
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = { url ->
                urls += url
                Result.success(aWellKnown("https://ntfy.example.org").toByteArray())
            },
        )
        assertThat(DefaultPushServerDiscovery().findAdvertisedServer(client).getOrNull()).isEqualTo("https://ntfy.example.org")
        assertThat(urls).containsExactly("https://example.org/.well-known/matrix/client")
    }

    @Test
    fun `findAdvertisedServer tells a well-known without a server from one which can't be read`() = runTest {
        val withoutServer = FakeMatrixClient(
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = { Result.success("""{"m.homeserver": {"base_url": "https://matrix.example.org"}}""".toByteArray()) },
        )
        val result = DefaultPushServerDiscovery().findAdvertisedServer(withoutServer)
        assertThat(result.isSuccess).isTrue()
        assertThat(result.getOrNull()).isNull()
        val offline = FakeMatrixClient(
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = { Result.failure(IOException("offline")) },
        )
        assertThat(DefaultPushServerDiscovery().findAdvertisedServer(offline).isFailure).isTrue()
    }

    private fun aWellKnown(ntfyUrl: String): String {
        val escaped = ntfyUrl.replace("\\", "\\\\").replace("\n", "\\n")
        return """{"io.lattice.push": {"ntfy_url": "$escaped"}}"""
    }
}
