/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.space

import app.cash.turbine.TurbineTestContext
import com.google.common.truth.Truth.assertThat
import io.element.android.features.invitelinks.impl.links.FakeInviteLinkSettingsStore
import io.element.android.features.invitelinks.impl.links.InviteLinkSettings
import io.element.android.features.invitelinks.impl.links.InviteRemainingTime
import io.element.android.features.invitelinks.impl.links.InviteTimeUnit
import io.element.android.features.invitelinks.impl.service.AN_ACCESS_AUTH
import io.element.android.features.invitelinks.impl.service.A_BASE_URL
import io.element.android.features.invitelinks.impl.service.A_SPACE_ID
import io.element.android.features.invitelinks.impl.service.FakeInviteAccessTokens
import io.element.android.features.invitelinks.impl.service.FakeInviteHttp
import io.element.android.features.invitelinks.impl.service.FakeInviteServiceDiscovery
import io.element.android.features.invitelinks.impl.service.InviteErrorKind
import io.element.android.features.invitelinks.impl.service.InviteHttpAnswer
import io.element.android.features.invitelinks.impl.service.InviteServiceHandle
import io.element.android.features.invitelinks.impl.service.InviteServiceInfo
import io.element.android.features.invitelinks.impl.service.InvitesApi
import io.element.android.features.invitelinks.impl.service.RecordedInviteRequest
import io.element.android.features.invitelinks.impl.service.aLinkJson
import io.element.android.features.invitelinks.impl.service.answer
import io.element.android.libraries.androidutils.clipboard.FakeClipboardHelper
import io.element.android.libraries.matrix.api.core.RoomAlias
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.powerlevels.FakeRoomPermissions
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.test
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test

class SpaceInvitePresenterTest {
    @Test
    fun `without a service, a private space can only be invited to by name`() = runTest {
        val presenter = createSpaceInvitePresenter(room = aSpace(joinRule = JoinRule.Invite), discovery = FakeInviteServiceDiscovery { null })
        presenter.test {
            val state = awaitUntil { it.mode != SpaceInviteMode.Loading && it.canInviteByName }
            assertThat(state.mode).isEqualTo(SpaceInviteMode.Private)
            assertThat(state.spaceName).isEqualTo("Harbour Club")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `without a service, a public space gives its address, which is copied for 2 seconds`() = runTest {
        val clipboard = FakeClipboardHelper()
        val presenter = createSpaceInvitePresenter(
            room = aSpace(joinRule = JoinRule.Public, canonicalAlias = RoomAlias("#harbour:example.org")),
            discovery = FakeInviteServiceDiscovery { null },
            clipboardHelper = clipboard,
        )
        presenter.test {
            val state = awaitUntil { it.mode != SpaceInviteMode.Loading }
            assertThat(state.mode).isEqualTo(SpaceInviteMode.Address("https://matrix.to/#/#harbour:example.org"))
            state.eventSink(SpaceInviteEvent.CopyLink)
            assertThat(awaitUntil { it.isLinkCopied }.isLinkCopied).isTrue()
            assertThat(clipboard.clipboardContents).isEqualTo("https://matrix.to/#/#harbour:example.org")
            assertThat(awaitUntil { !it.isLinkCopied }.isLinkCopied).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `without a service, a public space without an address gets one`() = runTest {
        val published = mutableListOf<RoomAlias>()
        val canonical = mutableListOf<RoomAlias?>()
        val presenter = createSpaceInvitePresenter(
            room = aSpace(
                joinRule = JoinRule.Public,
                canSendState = { it == StateEventType.RoomCanonicalAlias },
                publishRoomAliasResult = { alias ->
                    published += alias
                    Result.success(published.size > 1)
                },
                updateCanonicalAliasResult = { alias, _ ->
                    canonical += alias
                    Result.success(Unit)
                },
            ),
            discovery = FakeInviteServiceDiscovery { null },
        )
        presenter.test {
            val state = awaitUntil { it.mode != SpaceInviteMode.Loading }
            assertThat(state.mode).isEqualTo(
                SpaceInviteMode.CreateAddress(canCreate = true, localpart = "harbour-club", serverName = "example.org", isWorking = false, error = null)
            )
            state.eventSink(SpaceInviteEvent.CreateAddress)
            val taken = awaitUntil { (it.mode as? SpaceInviteMode.CreateAddress)?.error != null }
            assertThat((taken.mode as SpaceInviteMode.CreateAddress).error).isEqualTo(InviteErrorKind.AddressTaken)
            taken.eventSink(SpaceInviteEvent.UpdateLocalpart("the harbour"))
            val renamed = awaitUntil { (it.mode as? SpaceInviteMode.CreateAddress)?.localpart == "the-harbour" }
            assertThat((renamed.mode as SpaceInviteMode.CreateAddress).error).isNull()
            renamed.eventSink(SpaceInviteEvent.CreateAddress)
            val created = awaitUntil { it.mode is SpaceInviteMode.Address }
            assertThat(created.mode).isEqualTo(SpaceInviteMode.Address("https://matrix.to/#/#the-harbour:example.org"))
            assertThat(published).containsExactly(RoomAlias("#harbour-club:example.org"), RoomAlias("#the-harbour:example.org")).inOrder()
            assertThat(canonical).containsExactly(RoomAlias("#the-harbour:example.org"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `without a service and the right to give an address, an admin must`() = runTest {
        val presenter = createSpaceInvitePresenter(room = aSpace(joinRule = JoinRule.Public), discovery = FakeInviteServiceDiscovery { null })
        presenter.test {
            val state = awaitUntil { it.mode != SpaceInviteMode.Loading }
            assertThat((state.mode as SpaceInviteMode.CreateAddress).canCreate).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a service that doesn't answer fails, and Retry asks again`() = runTest {
        var finds = 0
        val presenter = createSpaceInvitePresenter(
            discovery = FakeInviteServiceDiscovery {
                finds++
                // The second time, the homeserver names no service.
                if (finds == 1) InviteServiceHandle(api = InvitesApi(A_BASE_URL, FakeInviteHttp()), info = null) else null
            },
        )
        presenter.test {
            val state = awaitUntil { it.mode != SpaceInviteMode.Loading }
            assertThat(state.mode).isEqualTo(SpaceInviteMode.Failed(InviteErrorKind.Unreachable))
            state.eventSink(SpaceInviteEvent.Retry)
            assertThat(awaitUntil { it.mode == SpaceInviteMode.Private }.mode).isEqualTo(SpaceInviteMode.Private)
            assertThat(finds).isEqualTo(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `who may not invite asks an admin, in a private space`() = runTest {
        val http = aServiceHttp()
        val presenter = createSpaceInvitePresenter(room = aSpace(iMayInvite = false), http = http)
        presenter.test {
            assertThat(awaitUntil { it.mode != SpaceInviteMode.Loading }.mode).isEqualTo(SpaceInviteMode.AskAdmin)
            assertThat(http.requests).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `who may not invite gets the address of a public space`() = runTest {
        val presenter = createSpaceInvitePresenter(
            room = aSpace(iMayInvite = false, joinRule = JoinRule.Public, canonicalAlias = RoomAlias("#harbour:example.org")),
            http = aServiceHttp(),
        )
        presenter.test {
            assertThat(awaitUntil { it.mode != SpaceInviteMode.Loading }.mode).isEqualTo(SpaceInviteMode.Address("https://matrix.to/#/#harbour:example.org"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the newest good link of the user is shown again, rather than a new one`() = runTest {
        val http = aServiceHttp(
            links = listOf(
                aLinkJson(code = "BobsLink", createdBy = "@bob:example.org", createdAt = NOW - HOUR, expiresAt = "${NOW + DAY}"),
                aLinkJson(code = "MyLinkAb", createdBy = A_SESSION_ID.value, createdAt = NOW - DAY, expiresAt = "${NOW + 6 * DAY}"),
            ),
        )
        val clipboard = FakeClipboardHelper()
        val presenter = createSpaceInvitePresenter(
            room = aSpace(joinRule = JoinRule.Public, canonicalAlias = RoomAlias("#harbour:example.org")),
            http = http,
            clipboardHelper = clipboard,
        )
        presenter.test {
            val state = awaitUntil { it.mode != SpaceInviteMode.Loading }
            val link = state.mode as SpaceInviteMode.Link
            assertThat(link.url).isEqualTo("https://matrix.example.org/invite/MyLinkAb")
            assertThat(link.remainingTime).isEqualTo(InviteRemainingTime(InviteTimeUnit.Days, 6))
            assertThat(link.settings).isEqualTo(InviteLinkSettings.DEFAULT)
            assertThat(link.addressLink).isEqualTo("https://matrix.to/#/#harbour:example.org")
            assertThat(http.requests.map { it.method }).containsExactly("GET")
            state.eventSink(SpaceInviteEvent.CopyLink)
            assertThat(clipboard.clipboardContents).isEqualTo("https://matrix.example.org/invite/MyLinkAb")
            state.eventSink(SpaceInviteEvent.CopyAddress)
            assertThat(awaitUntil { it.isAddressCopied }.isAddressCopied).isTrue()
            assertThat(clipboard.clipboardContents).isEqualTo("https://matrix.to/#/#harbour:example.org")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `without a good link, one is made with the last settings, with the access token and no OpenID token`() = runTest {
        val accessTokens = FakeInviteAccessTokens()
        val http = aServiceHttp(
            onCreate = {
                answer(201, aLinkJson(code = "NewLinkA", createdBy = A_SESSION_ID.value, createdAt = NOW, expiresAt = "${NOW + HOUR}", maxUses = "5"))
            },
        )
        val presenter = createSpaceInvitePresenter(
            http = http,
            settingsStore = FakeInviteLinkSettingsStore(InviteLinkSettings(expiresInS = 3600, maxUses = 5)),
            accessTokens = accessTokens,
        )
        presenter.test {
            val link = awaitUntil { it.mode != SpaceInviteMode.Loading }.mode as SpaceInviteMode.Link
            assertThat(link.url).isEqualTo("https://matrix.example.org/invite/NewLinkA")
            assertThat(link.remainingTime).isEqualTo(InviteRemainingTime(InviteTimeUnit.Hours, 1))
            assertThat(link.settings).isEqualTo(InviteLinkSettings(expiresInS = 3600, maxUses = 5))
            assertThat(link.addressLink).isNull()
            val create = http.requests.last()
            assertThat(create.method).isEqualTo("POST")
            assertThat(create.headers["Authorization"]).isEqualTo("Bearer ${AN_ACCESS_AUTH.token}")
            assertThat(http.requests.filter { it.path.startsWith(LINKS_PATH) }.map { it.headers["Authorization"] }.toSet())
                .containsExactly("Bearer ${AN_ACCESS_AUTH.token}")
            assertThat(http.requests.none { it.headers.containsKey("X-Matrix-Server-Name") }).isTrue()
            assertThat(accessTokens.requests).containsExactly(A_BASE_URL to false)
            assertThat(Json.parseToJsonElement(create.body!!)).isEqualTo(Json.parseToJsonElement("""{"expires_in_s": 3600, "max_uses": 5}"""))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a new link is made with the editor's choices, which are kept`() = runTest {
        var created = 0
        val http = aServiceHttp(
            onCreate = {
                created++
                answer(201, aLinkJson(code = "Generatd", createdBy = A_SESSION_ID.value, createdAt = NOW, expiresAt = "${NOW + DAY}", maxUses = "25"))
            },
            links = listOf(aLinkJson(code = "MyLinkAb", createdBy = A_SESSION_ID.value, createdAt = NOW, expiresAt = "${NOW + 7 * DAY}")),
        )
        val settingsStore = FakeInviteLinkSettingsStore()
        val presenter = createSpaceInvitePresenter(http = http, settingsStore = settingsStore)
        presenter.test {
            val shown = awaitUntil { it.mode is SpaceInviteMode.Link }
            shown.eventSink(SpaceInviteEvent.OpenEditor)
            val editing = awaitUntil { (it.mode as? SpaceInviteMode.Link)?.editor != null }
            assertThat((editing.mode as SpaceInviteMode.Link).editor).isEqualTo(InviteLinkSettings.DEFAULT)
            editing.eventSink(SpaceInviteEvent.SetExpiry(86_400))
            editing.eventSink(SpaceInviteEvent.SetMaxUses(25))
            val chosen = awaitUntil { (it.mode as? SpaceInviteMode.Link)?.editor == InviteLinkSettings(expiresInS = 86_400, maxUses = 25) }
            chosen.eventSink(SpaceInviteEvent.Generate)
            val generated = awaitUntil { (it.mode as? SpaceInviteMode.Link)?.url?.endsWith("Generatd") == true }.mode as SpaceInviteMode.Link
            assertThat(generated.editor).isNull()
            assertThat(generated.isBusy).isFalse()
            assertThat(generated.settings).isEqualTo(InviteLinkSettings(expiresInS = 86_400, maxUses = 25))
            assertThat(settingsStore.settings).isEqualTo(InviteLinkSettings(expiresInS = 86_400, maxUses = 25))
            assertThat(Json.parseToJsonElement(http.requests.last().body!!)).isEqualTo(Json.parseToJsonElement("""{"expires_in_s": 86400, "max_uses": 25}"""))
            assertThat(created).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `closing the editor drops its choices, and a new link that fails keeps the old one`() = runTest {
        val http = aServiceHttp(
            onCreate = { answer(429, """{"errcode": "M_LIMIT_EXCEEDED", "error": "Too many", "retry_after_ms": 60000}""") },
            links = listOf(aLinkJson(code = "MyLinkAb", createdBy = A_SESSION_ID.value, createdAt = NOW, expiresAt = "${NOW + 7 * DAY}")),
        )
        val settingsStore = FakeInviteLinkSettingsStore()
        val presenter = createSpaceInvitePresenter(http = http, settingsStore = settingsStore)
        presenter.test {
            val shown = awaitUntil { it.mode is SpaceInviteMode.Link }
            shown.eventSink(SpaceInviteEvent.OpenEditor)
            shown.eventSink(SpaceInviteEvent.SetMaxUses(1))
            shown.eventSink(SpaceInviteEvent.CloseEditor)
            shown.eventSink(SpaceInviteEvent.OpenEditor)
            val reopened = awaitUntil { (it.mode as? SpaceInviteMode.Link)?.editor != null }
            assertThat((reopened.mode as SpaceInviteMode.Link).editor).isEqualTo(InviteLinkSettings.DEFAULT)
            reopened.eventSink(SpaceInviteEvent.Generate)
            val failed = awaitUntil { (it.mode as? SpaceInviteMode.Link)?.error != null }.mode as SpaceInviteMode.Link
            assertThat(failed.error).isEqualTo(InviteErrorKind.RateLimited)
            assertThat(failed.url).isEqualTo("https://matrix.example.org/invite/MyLinkAb")
            assertThat(failed.isBusy).isFalse()
            assertThat(failed.editor).isEqualTo(InviteLinkSettings.DEFAULT)
            assertThat(settingsStore.settings).isEqualTo(InviteLinkSettings.DEFAULT)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a missing helper account is invited by who may, then the link is shown`() = runTest {
        var helperMembership: RoomMembershipState? = null
        var reads = 0
        val invited = mutableListOf<UserId>()
        val http = aServiceHttp()
        val presenter = createSpaceInvitePresenter(
            room = aSpace(
                helperMembership = {
                    reads++
                    if (helperMembership == RoomMembershipState.INVITE && reads > 4) helperMembership = RoomMembershipState.JOIN
                    helperMembership
                },
                inviteUserResult = {
                    invited += it
                    helperMembership = RoomMembershipState.INVITE
                    Result.success(Unit)
                },
            ),
            http = http,
        )
        presenter.test {
            val state = awaitUntil { it.mode != SpaceInviteMode.Loading }
            assertThat(state.mode).isEqualTo(SpaceInviteMode.TurnOn(isWorking = false, error = null))
            state.eventSink(SpaceInviteEvent.TurnOn)
            val link = awaitUntil { it.mode is SpaceInviteMode.Link }.mode as SpaceInviteMode.Link
            assertThat(link.url).isEqualTo("https://matrix.example.org/invite/NewLinkA")
            assertThat(invited).containsExactly(HELPER)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an admin is asked when the helper can't be turned on, and the link comes once the helper is in`() = runTest {
        var helperMembership: RoomMembershipState? = null
        var helperMayInvite = false
        val room = aSpace(helperMembership = { helperMembership }, helperMayInvite = { helperMayInvite })
        val presenter = createSpaceInvitePresenter(room = room, http = aServiceHttp())
        presenter.test {
            assertThat(awaitUntil { it.mode != SpaceInviteMode.Loading }.mode).isEqualTo(SpaceInviteMode.AskAdmin)
            // An admin turned links on: the helper joined, with the invite level.
            helperMembership = RoomMembershipState.JOIN
            helperMayInvite = true
            room.baseRoom.givenRoomInfo(aSpaceInfo(joinRule = JoinRule.Invite, canonicalAlias = null).copy(joinedMembersCount = 2))
            val link = awaitUntil { it.mode is SpaceInviteMode.Link }.mode as SpaceInviteMode.Link
            assertThat(link.url).isEqualTo("https://matrix.example.org/invite/NewLinkA")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a helper account that left shows Turn on again`() = runTest {
        val http = aServiceHttp(
            onCreate = { answer(409, """{"errcode": "LATTICE_BOT_NOT_IN_SPACE", "error": "The helper account is not in the space"}""") },
        )
        val presenter = createSpaceInvitePresenter(http = http)
        presenter.test {
            assertThat(awaitUntil { it.mode != SpaceInviteMode.Loading }.mode).isEqualTo(SpaceInviteMode.TurnOn(isWorking = false, error = null))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `an error while getting the link fails with its one-liner`() = runTest {
        val http = FakeInviteHttp { answer(502, """{"errcode": "M_UNKNOWN", "error": "The homeserver can't be reached"}""") }
        val presenter = createSpaceInvitePresenter(http = http)
        presenter.test {
            assertThat(awaitUntil { it.mode != SpaceInviteMode.Loading }.mode).isEqualTo(SpaceInviteMode.Failed(InviteErrorKind.Unreachable))
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun TurbineTestContext<SpaceInviteState>.awaitUntil(predicate: (SpaceInviteState) -> Boolean): SpaceInviteState {
        return consumeItemsUntilPredicate(predicate = predicate).last()
    }

    private fun aServiceHttp(
        links: List<String> = emptyList(),
        onCreate: (RecordedInviteRequest) -> InviteHttpAnswer = {
            answer(201, aLinkJson(code = "NewLinkA", createdBy = A_SESSION_ID.value, createdAt = NOW, expiresAt = "${NOW + 7 * DAY}"))
        },
    ) = FakeInviteHttp { request ->
        when {
            request.path != LINKS_PATH -> error("Unexpected ${request.method} ${request.path}")
            request.method == "GET" -> answer(200, """{"links": [${links.joinToString()}]}""")
            request.method == "POST" -> onCreate(request)
            else -> error("Unexpected ${request.method} ${request.path}")
        }
    }

    private fun aSpaceInfo(joinRule: JoinRule, canonicalAlias: RoomAlias?) = aRoomInfo(
        id = SPACE_ID,
        name = "Harbour Club",
        isSpace = true,
        joinRule = joinRule,
        canonicalAlias = canonicalAlias,
    )

    private fun aSpace(
        joinRule: JoinRule = JoinRule.Invite,
        canonicalAlias: RoomAlias? = null,
        iMayInvite: Boolean = true,
        canSendState: (StateEventType) -> Boolean = { false },
        helperMembership: () -> RoomMembershipState? = { RoomMembershipState.JOIN },
        helperMayInvite: () -> Boolean = { true },
        inviteUserResult: (UserId) -> Result<Unit> = { lambdaError() },
        publishRoomAliasResult: (RoomAlias) -> Result<Boolean> = { lambdaError() },
        updateCanonicalAliasResult: (RoomAlias?, List<RoomAlias>) -> Result<Unit> = { _, _ -> lambdaError() },
    ) = FakeJoinedRoom(
        baseRoom = FakeBaseRoom(
            roomId = SPACE_ID,
            initialRoomInfo = aSpaceInfo(joinRule, canonicalAlias),
            roomPermissions = FakeRoomPermissions(
                canInvite = iMayInvite,
                canSendState = canSendState,
                canUserInvite = { it == HELPER && helperMayInvite() },
            ),
            getUpdatedMemberResult = { userId ->
                helperMembership()?.let { Result.success(aRoomMember(userId = userId, membership = it)) } ?: Result.failure(IllegalStateException("No member"))
            },
        ),
        inviteUserResult = inviteUserResult,
        publishRoomAliasInRoomDirectoryResult = publishRoomAliasResult,
        updateCanonicalAliasResult = updateCanonicalAliasResult,
    )

    private fun createSpaceInvitePresenter(
        room: FakeJoinedRoom = aSpace(),
        http: FakeInviteHttp = aServiceHttp(),
        discovery: FakeInviteServiceDiscovery = FakeInviteServiceDiscovery { InviteServiceHandle(api = InvitesApi(A_BASE_URL, http), info = AN_INFO) },
        settingsStore: FakeInviteLinkSettingsStore = FakeInviteLinkSettingsStore(),
        clipboardHelper: FakeClipboardHelper = FakeClipboardHelper(),
        accessTokens: FakeInviteAccessTokens = FakeInviteAccessTokens(),
    ) = SpaceInvitePresenter(
        room = room,
        client = FakeMatrixClient(userIdServerNameLambda = { "example.org" }),
        discovery = discovery,
        accessTokens = accessTokens,
        settingsStore = settingsStore,
        clipboardHelper = clipboardHelper,
        clock = FakeSystemClock(epochMillisResult = NOW),
    )

    private companion object {
        val SPACE_ID = RoomId(A_SPACE_ID)
        val HELPER = UserId("@lattice-invites:example.org")
        val AN_INFO = InviteServiceInfo(botUserId = HELPER.value, linkBase = "https://matrix.example.org/invite/")
        const val LINKS_PATH = "/v1/spaces/%21harbour%3Aexample.org/links"
        const val HOUR = 3_600_000L
        const val DAY = 24 * HOUR
        const val NOW = 1_800_000_000_000L
    }
}
