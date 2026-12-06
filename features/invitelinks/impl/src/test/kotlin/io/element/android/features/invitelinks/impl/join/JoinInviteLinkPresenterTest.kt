/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

import app.cash.turbine.TurbineTestContext
import com.google.common.truth.Truth.assertThat
import im.vector.app.features.analytics.plan.JoinedRoom
import io.element.android.features.invitelinks.impl.service.A_BASE_URL
import io.element.android.features.invitelinks.impl.service.A_HOMESERVER
import io.element.android.features.invitelinks.impl.service.A_SPACE_ID
import io.element.android.features.invitelinks.impl.service.FakeInviteHttp
import io.element.android.features.invitelinks.impl.service.FakeInviteOpenIdTokens
import io.element.android.features.invitelinks.impl.service.InviteErrorKind
import io.element.android.features.invitelinks.impl.service.answer
import io.element.android.libraries.matrix.api.core.RoomAlias
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.api.permalink.PermalinkData
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.join.JoinRoom
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.join.FakeJoinRoom
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class JoinInviteLinkPresenterTest {
    @Test
    fun `an empty field offers nothing to join`() = runTest {
        val presenter = createJoinInviteLinkPresenter()
        presenter.test {
            val state = awaitItem()
            assertThat(state.text).isEmpty()
            assertThat(state.status).isEqualTo(JoinInviteLinkStatus.Empty)
            assertThat(state.canJoin).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a bare code is refused without asking the server`() = runTest {
        val http = FakeInviteHttp()
        val presenter = createJoinInviteLinkPresenter(http = http)
        presenter.test {
            awaitItem().eventSink(JoinInviteLinkEvent.UpdateText("Ab3dE9xY"))
            val state = awaitUntil { it.status == JoinInviteLinkStatus.NotALink }
            assertThat(state.text).isEqualTo("Ab3dE9xY")
            assertThat(state.canJoin).isFalse()
            assertThat(http.requests).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a typed link is looked up once it is whole, and only the last one`() = runTest {
        val http = FakeInviteHttp { answer(200, A_PREVIEW) }
        val presenter = createJoinInviteLinkPresenter(http = http)
        presenter.test {
            val initial = awaitItem()
            initial.eventSink(JoinInviteLinkEvent.UpdateText("https://matrix.example.org/invite/Zz9yX8wV"))
            initial.eventSink(JoinInviteLinkEvent.UpdateText(A_LINK))
            assertThat(awaitUntil { it.status == JoinInviteLinkStatus.Loading }.canJoin).isFalse()
            val ready = awaitUntil { it.status == JoinInviteLinkStatus.Ready }
            assertThat(ready.preview?.name).isEqualTo("Harbour Club")
            assertThat(ready.preview?.memberCount).isEqualTo(42L)
            assertThat(ready.isAddress).isFalse()
            assertThat(ready.foreignHost).isNull()
            assertThat(ready.canJoin).isTrue()
            assertThat(http.requests.map { it.url }).containsExactly("https://matrix.example.org/_lattice/invites/v1/links/Ab3dE9xY")
            assertThat(http.requests.single().headers).doesNotContainKey("Authorization")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a link given at the start is looked up at once`() = runTest {
        val presenter = createJoinInviteLinkPresenter(initialLink = A_LINK, http = FakeInviteHttp { answer(200, A_PREVIEW) })
        presenter.test {
            assertThat(awaitItem().text).isEqualTo(A_LINK)
            assertThat(awaitUntil { it.status == JoinInviteLinkStatus.Ready }.preview?.spaceId).isEqualTo(A_SPACE_ID)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an invalid link, or one whose server can't be reached, can't be joined`() = runTest {
        val gone = answer(410, """{"errcode": "LATTICE_INVITE_INVALID", "reason": "unknown", "error": "Unknown invite"}""")
        var previews = 0
        val http = FakeInviteHttp {
            previews++
            if (previews == 1) gone else throw IOException("Offline")
        }
        val presenter = createJoinInviteLinkPresenter(initialLink = A_LINK, http = http)
        presenter.test {
            val invalid = awaitUntil { it.status == JoinInviteLinkStatus.Failed && it.error != null }
            assertThat(invalid.error).isEqualTo(InviteErrorKind.Invalid)
            assertThat(invalid.canJoin).isFalse()
            invalid.eventSink(JoinInviteLinkEvent.UpdateText("$A_LINK/"))
            val unreachable = awaitUntil { it.error == InviteErrorKind.Unreachable && it.status == JoinInviteLinkStatus.Failed }
            assertThat(unreachable.text).isEqualTo("$A_LINK/")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `joining redeems the link, joins the space through the service's servers, and opens it`() = runTest {
        val http = FakeInviteHttp { request ->
            if (request.method == "POST") answer(200, """{"space_id": "$A_SPACE_ID", "via": ["example.org"]}""") else answer(200, A_PREVIEW)
        }
        val joins = mutableListOf<Pair<RoomIdOrAlias, List<String>>>()
        val navigator = FakeJoinInviteLinkNavigator()
        val tokens = FakeInviteOpenIdTokens()
        val presenter = createJoinInviteLinkPresenter(
            initialLink = A_LINK,
            http = http,
            navigator = navigator,
            tokens = tokens,
            joinRoom = FakeJoinRoom { roomIdOrAlias, serverNames, trigger ->
                assertThat(trigger).isEqualTo(JoinedRoom.Trigger.Invite)
                joins += roomIdOrAlias to serverNames
                Result.success(Unit)
            },
        )
        presenter.test {
            awaitUntil { it.status == JoinInviteLinkStatus.Ready }.eventSink(JoinInviteLinkEvent.Join)
            assertThat(awaitUntil { it.status == JoinInviteLinkStatus.Joining }.canJoin).isFalse()
            advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(navigator.joinedSpaces).containsExactly(RoomId(A_SPACE_ID))
        assertThat(joins).containsExactly(RoomId(A_SPACE_ID).toRoomIdOrAlias() to listOf("example.org"))
        val redeem = http.requests.last()
        assertThat(redeem.url).isEqualTo("https://matrix.example.org/_lattice/invites/v1/links/Ab3dE9xY/redeem")
        assertThat(redeem.headers["Authorization"]).isEqualTo("Bearer an_openid_token")
        assertThat(redeem.headers["X-Matrix-Server-Name"]).isEqualTo("example.org")
        assertThat(tokens.requestedFor).containsExactly(A_BASE_URL)
    }

    @Test
    fun `a link of another server is previewed without a token, says where it comes from, and gets a token of its own on Join`() = runTest {
        val elsewhere = "https://invites.elsewhere.net/_lattice/invites"
        val http = FakeInviteHttp { request ->
            if (request.method == "POST") answer(200, """{"space_id": "$A_SPACE_ID", "via": ["elsewhere.net"]}""") else answer(200, A_PREVIEW)
        }
        val tokens = FakeInviteOpenIdTokens()
        val presenter = createJoinInviteLinkPresenter(
            initialLink = "https://Invites.Elsewhere.net/invite/Ab3dE9xY",
            http = http,
            tokens = tokens,
            joinRoom = FakeJoinRoom { _, _, _ -> Result.success(Unit) },
        )
        presenter.test {
            val ready = awaitUntil { it.status == JoinInviteLinkStatus.Ready }
            assertThat(ready.foreignHost).isEqualTo("invites.elsewhere.net")
            advanceUntilIdle()
            // Nothing but the preview, and no token of any kind, before Join.
            assertThat(tokens.requestedFor).isEmpty()
            assertThat(http.requests.map { it.method to it.url }).containsExactly("GET" to "$elsewhere/v1/links/Ab3dE9xY")
            assertThat(http.requests.single().headers.keys).containsExactly("Accept")
            ready.eventSink(JoinInviteLinkEvent.Join)
            advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(tokens.requestedFor).containsExactly(elsewhere)
        val redeem = http.requests.last()
        assertThat(redeem.url).isEqualTo("$elsewhere/v1/links/Ab3dE9xY/redeem")
        assertThat(redeem.headers["Authorization"]).isEqualTo("Bearer an_openid_token_for_$elsewhere")
        assertThat(http.requests.none { it.headers["Authorization"] == "Bearer an_openid_token" }).isTrue()
    }

    @Test
    fun `a link of the homeserver, or of the server of the user's ID, comes from no other server`() = runTest {
        listOf("https://matrix.example.org/invite/Ab3dE9xY", "https://server.org/invite/Ab3dE9xY").forEach { link ->
            val presenter = createJoinInviteLinkPresenter(initialLink = link, http = FakeInviteHttp { answer(200, A_PREVIEW) })
            presenter.test {
                assertThat(awaitUntil { it.status == JoinInviteLinkStatus.Ready }.foreignHost).isNull()
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `a ban by the homeserver while joining is told, and Join can be tried again`() = runTest {
        val http = FakeInviteHttp { request ->
            if (request.method == "POST") answer(200, """{"space_id": "$A_SPACE_ID", "via": ["example.org"]}""") else answer(200, A_PREVIEW)
        }
        val presenter = createJoinInviteLinkPresenter(
            initialLink = A_LINK,
            http = http,
            joinRoom = FakeJoinRoom { _, _, _ -> Result.failure(JoinRoom.Failures.UnauthorizedJoin) },
        )
        presenter.test {
            awaitUntil { it.status == JoinInviteLinkStatus.Ready }.eventSink(JoinInviteLinkEvent.Join)
            val failed = awaitUntil { it.status == JoinInviteLinkStatus.Failed && it.error != null }
            assertThat(failed.error).isEqualTo(InviteErrorKind.Banned)
            assertThat(failed.preview).isNotNull()
            assertThat(failed.canJoin).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a link of a server without federation, and a ban the client knows of`() = runTest {
        val ownUsers = answer(403, """{"errcode": "M_FORBIDDEN", "error": "This server's invite links are for its own users only"}""")
        val http = FakeInviteHttp { request -> if (request.method == "POST") ownUsers else answer(200, A_PREVIEW) }
        val client = FakeMatrixClient(homeserverUrl = A_HOMESERVER)
        val presenter = createJoinInviteLinkPresenter(initialLink = A_LINK, http = http, client = client)
        presenter.test {
            awaitUntil { it.status == JoinInviteLinkStatus.Ready }.eventSink(JoinInviteLinkEvent.Join)
            val ownServer = awaitUntil { it.status == JoinInviteLinkStatus.Failed && it.error != null }
            assertThat(ownServer.error).isEqualTo(InviteErrorKind.OwnServerOnly)
            client.getRoomInfoLambda = { Result.success(aRoomInfo(id = RoomId(A_SPACE_ID), currentUserMembership = CurrentUserMembership.BANNED)) }
            ownServer.eventSink(JoinInviteLinkEvent.Join)
            assertThat(awaitUntil { it.error == InviteErrorKind.Banned }.status).isEqualTo(JoinInviteLinkStatus.Failed)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a matrix to address goes to the app's own join`() = runTest {
        val alias = RoomAlias("#harbour:example.org")
        val navigator = FakeJoinInviteLinkNavigator()
        val presenter = createJoinInviteLinkPresenter(
            navigator = navigator,
            permalinkParser = FakePermalinkParser { PermalinkData.RoomLink(alias.toRoomIdOrAlias(), viaParameters = persistentListOf("example.org")) },
        )
        presenter.test {
            awaitItem().eventSink(JoinInviteLinkEvent.UpdateText("https://matrix.to/#/#harbour:example.org"))
            val ready = awaitUntil { it.status == JoinInviteLinkStatus.Ready }
            assertThat(ready.isAddress).isTrue()
            assertThat(ready.canJoin).isTrue()
            ready.eventSink(JoinInviteLinkEvent.Join)
            assertThat(navigator.addresses).containsExactly(alias.toRoomIdOrAlias() to listOf("example.org"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a matrix to link to a person is not an address to join`() = runTest {
        val presenter = createJoinInviteLinkPresenter(
            permalinkParser = FakePermalinkParser { PermalinkData.UserLink(UserId("@bob:example.org")) },
        )
        presenter.test {
            awaitItem().eventSink(JoinInviteLinkEvent.UpdateText("https://matrix.to/#/@bob:example.org"))
            assertThat(awaitUntil { it.status == JoinInviteLinkStatus.NotALink }.isAddress).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun TurbineTestContext<JoinInviteLinkState>.awaitUntil(predicate: (JoinInviteLinkState) -> Boolean): JoinInviteLinkState {
        return consumeItemsUntilPredicate(predicate = predicate).last()
    }

    private fun createJoinInviteLinkPresenter(
        initialLink: String? = null,
        http: FakeInviteHttp = FakeInviteHttp(),
        navigator: FakeJoinInviteLinkNavigator = FakeJoinInviteLinkNavigator(),
        joinRoom: FakeJoinRoom = FakeJoinRoom { _, _, _ -> lambdaError() },
        client: FakeMatrixClient = FakeMatrixClient(homeserverUrl = A_HOMESERVER),
        permalinkParser: FakePermalinkParser = FakePermalinkParser(),
        tokens: FakeInviteOpenIdTokens = FakeInviteOpenIdTokens(),
    ) = JoinInviteLinkPresenter(
        initialLink = initialLink,
        navigator = navigator,
        client = client,
        http = http,
        tokens = tokens,
        joinRoom = joinRoom,
        permalinkParser = permalinkParser,
    )

    private companion object {
        const val A_LINK = "https://matrix.example.org/invite/Ab3dE9xY"
        val A_PREVIEW = """{"code": "Ab3dE9xY", "space_id": "$A_SPACE_ID", "name": "Harbour Club", "topic": "Boats", "member_count": 42, "expires_at": null}"""
    }
}
