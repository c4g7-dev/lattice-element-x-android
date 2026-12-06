/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

import com.google.common.truth.Truth.assertThat
import io.element.android.features.invitelinks.impl.service.DefaultInviteServiceDiscovery.Companion.parseInvitesBaseUrl
import io.element.android.libraries.matrix.test.FakeMatrixClient
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class DefaultInviteServiceDiscoveryTest {
    @Test
    fun `the base URL is read from the well-known, without trailing slashes`() {
        assertThat(parseInvitesBaseUrl("""{"io.lattice.invites": {"base_url": "https://matrix.example.org/_lattice/invites/"}}"""))
            .isEqualTo("https://matrix.example.org/_lattice/invites")
        assertThat(parseInvitesBaseUrl("""{"io.lattice.invites": {"base_url": "http://localhost:8080/_lattice/invites"}}"""))
            .isEqualTo("http://localhost:8080/_lattice/invites")
    }

    @Test
    fun `anything else is no service`() {
        assertThat(parseInvitesBaseUrl("""{"m.homeserver": {"base_url": "https://matrix.example.org"}}""")).isNull()
        assertThat(parseInvitesBaseUrl("""{"io.lattice.invites": {"base_url": "http://example.org/_lattice/invites"}}""")).isNull()
        assertThat(parseInvitesBaseUrl("""{"io.lattice.invites": {"base_url": 3}}""")).isNull()
        assertThat(parseInvitesBaseUrl("""{"io.lattice.invites": "https://example.org"}""")).isNull()
        assertThat(parseInvitesBaseUrl("""{"io.lattice.invites": {"base_url": "not a url"}}""")).isNull()
        assertThat(parseInvitesBaseUrl("not json")).isNull()
        assertThat(parseInvitesBaseUrl("[]")).isNull()
    }

    @Test
    fun `the service is found through the homeserver's well-known, and its info is asked once`() = runTest {
        val urls = mutableListOf<String>()
        val client = FakeMatrixClient(
            homeserverUrl = A_HOMESERVER,
            userIdServerNameLambda = { "example.org:8448" },
            getUrlLambda = { url ->
                urls += url
                Result.success("""{"io.lattice.invites": {"base_url": "https://matrix.example.org/_lattice/invites"}}""".toByteArray())
            },
        )
        val http = FakeInviteHttp {
            answer(200, """{"version": 1, "bot_user_id": "@lattice-invites:example.org", "link_base": "https://matrix.example.org/invite/"}""")
        }
        val discovery = DefaultInviteServiceDiscovery(client, http)
        val handle = discovery.find()!!
        assertThat(handle.api.baseUrl).isEqualTo(A_BASE_URL)
        assertThat(handle.info?.botUserId).isEqualTo("@lattice-invites:example.org")
        assertThat(discovery.find()?.info).isEqualTo(handle.info)
        assertThat(urls).containsExactly("https://example.org/.well-known/matrix/client")
        assertThat(http.requests).hasSize(1)
    }

    @Test
    fun `without the key there is no service, and a service that doesn't answer has no info`() = runTest {
        val withoutService = FakeMatrixClient(
            homeserverUrl = A_HOMESERVER,
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = { Result.success("""{"m.homeserver": {"base_url": "https://matrix.example.org"}}""".toByteArray()) },
        )
        assertThat(DefaultInviteServiceDiscovery(withoutService, FakeInviteHttp()).find()).isNull()
        val withService = FakeMatrixClient(
            homeserverUrl = A_HOMESERVER,
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = { Result.success("""{"io.lattice.invites": {"base_url": "https://matrix.example.org/_lattice/invites"}}""".toByteArray()) },
        )
        val handle = DefaultInviteServiceDiscovery(withService, FakeInviteHttp { throw IOException("Offline") }).find()
        assertThat(handle).isNotNull()
        assertThat(handle?.info).isNull()
    }

    @Test
    fun `a service on another origin than the homeserver is none, and is not asked anything`() = runTest {
        listOf(
            "https://invites.elsewhere.net/_lattice/invites",
            "https://example.org/_lattice/invites",
            "https://matrix.example.org:8443/_lattice/invites",
        ).forEach { baseUrl ->
            val client = FakeMatrixClient(
                homeserverUrl = A_HOMESERVER,
                userIdServerNameLambda = { "example.org" },
                getUrlLambda = { Result.success("""{"io.lattice.invites": {"base_url": "$baseUrl"}}""".toByteArray()) },
            )
            val http = FakeInviteHttp()
            val discovery = DefaultInviteServiceDiscovery(client, http)
            assertThat(discovery.find()).isNull()
            assertThat(discovery.find()).isNull()
            assertThat(http.requests).isEmpty()
        }
    }

    @Test
    fun `a well-known that can't be read is read again next time`() = runTest {
        var reads = 0
        val client = FakeMatrixClient(
            homeserverUrl = A_HOMESERVER,
            userIdServerNameLambda = { "example.org" },
            getUrlLambda = {
                reads++
                if (reads == 1) Result.failure(IOException("Offline")) else Result.success("{}".toByteArray())
            },
        )
        val discovery = DefaultInviteServiceDiscovery(client, FakeInviteHttp())
        assertThat(discovery.find()).isNull()
        assertThat(discovery.find()).isNull()
        assertThat(discovery.find()).isNull()
        assertThat(reads).isEqualTo(2)
    }
}
