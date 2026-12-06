/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.links

import com.google.common.truth.Truth.assertThat
import io.element.android.features.invitelinks.impl.service.InviteLinkObject
import io.element.android.libraries.matrix.api.core.RoomAlias
import io.element.android.libraries.matrix.test.room.aRoomInfo
import org.junit.Test

class InviteLinkSettingsTest {
    @Test
    fun `the newest active link of the user with the same settings and half its lifetime left is reused`() {
        val now = 10 * DAY
        val links = listOf(
            aLink(code = "Other111", createdBy = "@bob:example.org", createdAt = now - HOUR),
            aLink(code = "Settings", createdAt = now - HOUR, maxUses = 10),
            aLink(code = "UsedUp11", createdAt = now - HOUR, maxUses = 1, uses = 1),
            aLink(code = "Reusable", createdAt = now - 3 * DAY),
            aLink(code = "OlderOne", createdAt = now - 3 * DAY - HOUR),
        )
        val picked = pickReusableLink(links, ME, InviteLinkSettings.DEFAULT, now)
        assertThat(picked?.code).isEqualTo("Reusable")
    }

    @Test
    fun `a link with less than half its lifetime left, or expired, is not reused`() {
        val now = 10 * DAY
        assertThat(pickReusableLink(listOf(aLink(createdAt = now - 4 * DAY)), ME, InviteLinkSettings.DEFAULT, now)).isNull()
        assertThat(pickReusableLink(listOf(aLink(createdAt = now - 3 * DAY - DAY / 2)), ME, InviteLinkSettings.DEFAULT, now)).isNotNull()
        assertThat(pickReusableLink(listOf(aLink(createdAt = now - 7 * DAY)), ME, InviteLinkSettings.DEFAULT, now)).isNull()
    }

    @Test
    fun `a link that never expires is reused while it has uses left`() {
        val never = InviteLinkSettings(expiresInS = null, maxUses = 5)
        val link = aLink(createdAt = 0, expiresAt = null, maxUses = 5, uses = 4)
        assertThat(pickReusableLink(listOf(link), ME, never, now = 100 * DAY)).isEqualTo(link)
        assertThat(pickReusableLink(listOf(link.copy(uses = 5)), ME, never, now = 100 * DAY)).isNull()
        assertThat(pickReusableLink(listOf(link), ME, InviteLinkSettings.DEFAULT, now = 100 * DAY)).isNull()
    }

    @Test
    fun `the settings of a link are read from its times`() {
        assertThat(aLink(createdAt = 1000, expiresAt = 1000 + 1_800_400).settings()).isEqualTo(InviteLinkSettings(expiresInS = 1800, maxUses = null))
        assertThat(aLink(expiresAt = null, maxUses = 25).settings()).isEqualTo(InviteLinkSettings(expiresInS = null, maxUses = 25))
    }

    @Test
    fun `the time left is in the largest unit that fits`() {
        assertThat(remainingTime(null, 0)).isNull()
        assertThat(remainingTime(7 * DAY, 0)).isEqualTo(InviteRemainingTime(InviteTimeUnit.Days, 7))
        assertThat(remainingTime(DAY - HOUR / 2, 0)).isEqualTo(InviteRemainingTime(InviteTimeUnit.Days, 1))
        assertThat(remainingTime(DAY - HOUR / 2 - 1, 0)).isEqualTo(InviteRemainingTime(InviteTimeUnit.Hours, 23))
        assertThat(remainingTime(6 * HOUR, 0)).isEqualTo(InviteRemainingTime(InviteTimeUnit.Hours, 6))
        assertThat(remainingTime(HOUR - MINUTE / 2 - 1, 0)).isEqualTo(InviteRemainingTime(InviteTimeUnit.Minutes, 59))
        assertThat(remainingTime(30 * MINUTE, 0)).isEqualTo(InviteRemainingTime(InviteTimeUnit.Minutes, 30))
        // Expired or almost: at least a minute.
        assertThat(remainingTime(0, 5 * MINUTE)).isEqualTo(InviteRemainingTime(InviteTimeUnit.Minutes, 1))
    }

    @Test
    fun `the choices of expire after are named in their unit`() {
        assertThat(InviteLinkSettings.EXPIRY_CHOICES.filterNotNull().map { durationOf(it) }).containsExactly(
            InviteRemainingTime(InviteTimeUnit.Minutes, 30),
            InviteRemainingTime(InviteTimeUnit.Hours, 1),
            InviteRemainingTime(InviteTimeUnit.Hours, 6),
            InviteRemainingTime(InviteTimeUnit.Hours, 12),
            InviteRemainingTime(InviteTimeUnit.Days, 1),
            InviteRemainingTime(InviteTimeUnit.Days, 7),
        ).inOrder()
    }

    @Test
    fun `the address link is the canonical alias, else the first other one`() {
        val canonical = RoomAlias("#harbour:example.org")
        val other = RoomAlias("#port:example.org")
        assertThat(aRoomInfo(canonicalAlias = canonical, alternativeAliases = listOf(other)).addressLink())
            .isEqualTo("https://matrix.to/#/#harbour:example.org")
        assertThat(aRoomInfo(canonicalAlias = null, alternativeAliases = listOf(other)).addressLink()).isEqualTo("https://matrix.to/#/#port:example.org")
        assertThat(aRoomInfo(canonicalAlias = null, alternativeAliases = emptyList()).addressLink()).isNull()
    }

    @Test
    fun `a local part is made from the name`() {
        assertThat(localpartFromName("  Harbour Club  ")).isEqualTo("harbour-club")
        assertThat(localpartFromName("Café & Co.")).isEqualTo("caf--co")
        assertThat(cleanLocalpart("harbour club:#x")).isEqualTo("harbour-club-x")
    }

    private fun aLink(
        code: String = "Ab3dE9xY",
        createdBy: String = ME,
        createdAt: Long = 0,
        expiresAt: Long? = createdAt + 7 * DAY,
        maxUses: Long? = null,
        uses: Long = 0,
    ) = InviteLinkObject(
        code = code,
        url = "https://matrix.example.org/invite/$code",
        spaceId = "!harbour:example.org",
        createdBy = createdBy,
        createdAt = createdAt,
        expiresAt = expiresAt,
        maxUses = maxUses,
        uses = uses,
    )

    private companion object {
        const val ME = "@alice:example.org"
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}
