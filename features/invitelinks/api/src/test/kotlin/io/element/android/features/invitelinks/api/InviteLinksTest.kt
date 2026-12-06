/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.api

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InviteLinksTest {
    @Test
    fun `an https link gives its code and the service that made it`() {
        val link = InviteLinks.parse("https://matrix.example.org/invite/Ab3dE9xY")
        assertThat(link).isEqualTo(
            ParsedInviteLink(
                url = "https://matrix.example.org/invite/Ab3dE9xY",
                code = "Ab3dE9xY",
                baseUrl = "https://matrix.example.org/_lattice/invites",
            )
        )
    }

    @Test
    fun `a link without https, with spaces, a trailing slash, a query or a fragment is read too`() {
        val expected = "https://matrix.example.org/invite/Ab3dE9xY"
        assertThat(InviteLinks.parse("  matrix.example.org/invite/Ab3dE9xY  ")?.url).isEqualTo(expected)
        assertThat(InviteLinks.parse("https://matrix.example.org/invite/Ab3dE9xY/")?.url).isEqualTo(expected)
        assertThat(InviteLinks.parse("https://matrix.example.org/invite/Ab3dE9xY?from=chat#top")?.url).isEqualTo(expected)
        assertThat(InviteLinks.parse("HTTPS://Matrix.Example.org/invite/Ab3dE9xY")?.url).isEqualTo(expected)
    }

    @Test
    fun `a port is kept, the default one is not`() {
        assertThat(InviteLinks.parse("https://example.org:8443/invite/Ab3dE9xY")?.baseUrl).isEqualTo("https://example.org:8443/_lattice/invites")
        assertThat(InviteLinks.parse("https://example.org:443/invite/Ab3dE9xY")?.url).isEqualTo("https://example.org/invite/Ab3dE9xY")
    }

    @Test
    fun `http only on this device`() {
        assertThat(InviteLinks.parse("http://localhost:8080/invite/Ab3dE9xY")?.baseUrl).isEqualTo("http://localhost:8080/_lattice/invites")
        assertThat(InviteLinks.parse("http://127.0.0.1/invite/Ab3dE9xY")?.code).isEqualTo("Ab3dE9xY")
        assertThat(InviteLinks.parse("http://example.org/invite/Ab3dE9xY")).isNull()
    }

    @Test
    fun `a bare code is refused, so is anything that is not an invite link`() {
        assertThat(InviteLinks.parse("Ab3dE9xY")).isNull()
        assertThat(InviteLinks.parse("")).isNull()
        assertThat(InviteLinks.parse("   ")).isNull()
        // Ambiguous letters are not in codes.
        assertThat(InviteLinks.parse("https://example.org/invite/Ab3dE9x0")).isNull()
        assertThat(InviteLinks.parse("https://example.org/invite/Ab3dE9xYZ")).isNull()
        assertThat(InviteLinks.parse("https://example.org/invite/Ab3dE9xY/more")).isNull()
        assertThat(InviteLinks.parse("https://example.org/join/Ab3dE9xY")).isNull()
        assertThat(InviteLinks.parse("https://user:secret@example.org/invite/Ab3dE9xY")).isNull()
        assertThat(InviteLinks.parse("https://intranet/invite/Ab3dE9xY")).isNull()
        assertThat(InviteLinks.parse("ftp://example.org/invite/Ab3dE9xY")).isNull()
        assertThat(InviteLinks.parse("lattice://invite?url=https%3A%2F%2Fexample.org%2Finvite%2FAb3dE9xY")).isNull()
        assertThat(InviteLinks.parse("https://matrix.to/#/#lounge:example.org")).isNull()
    }

    @Test
    fun `in messages, only http links of other sites than Discord are invite links`() {
        assertThat(InviteLinks.isLatticeInviteLink("https://matrix.example.org/invite/Ab3dE9xY")).isTrue()
        assertThat(InviteLinks.isLatticeInviteLink("matrix.example.org/invite/Ab3dE9xY")).isFalse()
        assertThat(InviteLinks.isLatticeInviteLink("https://discord.com/invite/Ab3dE9xY")).isFalse()
        assertThat(InviteLinks.isLatticeInviteLink("https://ptb.discord.com/invite/Ab3dE9xY")).isFalse()
        assertThat(InviteLinks.isLatticeInviteLink("https://discord.gg/invite/Ab3dE9xY")).isFalse()
        assertThat(InviteLinks.isLatticeInviteLink("https://matrix.to/#/#lounge:example.org")).isFalse()
        assertThat(InviteLinks.isLatticeInviteLink("https://example.org/")).isFalse()
    }

    @Test
    fun `a link in a message gives its invite link, normalised`() {
        assertThat(InviteLinks.inviteLinkInMessage("https://Matrix.Example.org:443/invite/Ab3dE9xY/")).isEqualTo("https://matrix.example.org/invite/Ab3dE9xY")
        assertThat(InviteLinks.inviteLinkInMessage("https://discord.com/invite/Ab3dE9xY")).isNull()
        assertThat(InviteLinks.inviteLinkInMessage("https://example.org/")).isNull()
    }

    @Test
    fun `a lattice link gives the invite link it carries`() {
        val expected = "https://matrix.example.org/invite/Ab3dE9xY"
        val encoded = "https%3A%2F%2Fmatrix.example.org%2Finvite%2FAb3dE9xY"
        assertThat(InviteLinks.parseDeepLink("lattice://invite?url=$encoded")?.url).isEqualTo(expected)
        assertThat(InviteLinks.parseDeepLink("lattice:invite?url=$encoded")?.url).isEqualTo(expected)
        assertThat(InviteLinks.parseDeepLink("lattice:///invite/?url=$encoded")?.url).isEqualTo(expected)
        assertThat(InviteLinks.parseDeepLink("LATTICE://Invite?other=1&url=$encoded")?.url).isEqualTo(expected)
        assertThat(InviteLinks.parseDeepLink("lattice://invite?url=https://matrix.example.org/invite/Ab3dE9xY/")?.url).isEqualTo(expected)
    }

    @Test
    fun `a lattice link must carry an https invite link`() {
        assertThat(InviteLinks.parseDeepLink("lattice://invite")).isNull()
        assertThat(InviteLinks.parseDeepLink("lattice://invite?url=")).isNull()
        assertThat(InviteLinks.parseDeepLink("lattice://join?url=https%3A%2F%2Fexample.org%2Finvite%2FAb3dE9xY")).isNull()
        assertThat(InviteLinks.parseDeepLink("lattice://invite?url=http%3A%2F%2Flocalhost%2Finvite%2FAb3dE9xY")).isNull()
        assertThat(InviteLinks.parseDeepLink("lattice://invite?url=example.org%2Finvite%2FAb3dE9xY")).isNull()
        assertThat(InviteLinks.parseDeepLink("lattice://invite?url=Ab3dE9xY")).isNull()
        assertThat(InviteLinks.parseDeepLink("lattice://invite?url=https%3A%2F%2Fu%3Ap%40example.org%2Finvite%2FAb3dE9xY")).isNull()
        assertThat(InviteLinks.parseDeepLink("intercom://invite?url=https%3A%2F%2Fexample.org%2Finvite%2FAb3dE9xY")).isNull()
        assertThat(InviteLinks.parseDeepLink("https://example.org/invite/Ab3dE9xY")).isNull()
    }
}
