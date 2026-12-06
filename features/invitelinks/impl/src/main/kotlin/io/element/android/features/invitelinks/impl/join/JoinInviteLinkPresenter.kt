/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import im.vector.app.features.analytics.plan.JoinedRoom
import io.element.android.features.invitelinks.api.InviteLinks
import io.element.android.features.invitelinks.api.ParsedInviteLink
import io.element.android.features.invitelinks.impl.service.InviteAction
import io.element.android.features.invitelinks.impl.service.InviteErrorKind
import io.element.android.features.invitelinks.impl.service.InviteHttp
import io.element.android.features.invitelinks.impl.service.InviteOpenIdTokens
import io.element.android.features.invitelinks.impl.service.InvitePreview
import io.element.android.features.invitelinks.impl.service.InviteServiceException
import io.element.android.features.invitelinks.impl.service.InvitesApi
import io.element.android.features.invitelinks.impl.service.inviteErrorKind
import io.element.android.features.invitelinks.impl.service.withOpenId
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.api.permalink.PermalinkData
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.join.JoinRoom
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import java.net.URI
import java.net.URISyntaxException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Lattice: "Join with an invite link", as the desktop's `JoinInviteViewModel`: the preview of the link's space, then
 * Join, which redeems the link and joins the space. The preview is not authenticated: the link's service, which may be
 * on any server, is given an OpenID token of its own only once the user pressed Join.
 */
@AssistedInject
class JoinInviteLinkPresenter(
    @Assisted private val initialLink: String?,
    @Assisted private val navigator: JoinInviteLinkNavigator,
    private val client: MatrixClient,
    private val http: InviteHttp,
    private val tokens: InviteOpenIdTokens,
    private val joinRoom: JoinRoom,
    private val permalinkParser: PermalinkParser,
) : Presenter<JoinInviteLinkState> {
    @AssistedFactory
    fun interface Factory {
        fun create(initialLink: String?, navigator: JoinInviteLinkNavigator): JoinInviteLinkPresenter
    }

    /** What the field holds: an invite link, or an address. */
    private sealed interface Target {
        data class Link(val link: ParsedInviteLink) : Target
        data class Address(val roomLink: PermalinkData.RoomLink) : Target
    }

    @Composable
    override fun present(): JoinInviteLinkState {
        val coroutineScope = rememberCoroutineScope()
        var text by remember { mutableStateOf(initialLink.orEmpty()) }
        // The link given at the start is read at once; typing waits a moment, so a link is looked up once it is whole.
        var readDelay by remember { mutableStateOf(Duration.ZERO) }
        var status by remember { mutableStateOf(JoinInviteLinkStatus.Empty) }
        var target: Target? by remember { mutableStateOf(null) }
        var preview: InvitePreview? by remember { mutableStateOf(null) }
        var error: InviteErrorKind? by remember { mutableStateOf(null) }

        // A new text cancels the read of the last one.
        LaunchedEffect(text) {
            target = null
            preview = null
            error = null
            val value = text.trim()
            val link = InviteLinks.parse(value)
            when {
                value.isEmpty() -> status = JoinInviteLinkStatus.Empty
                link != null -> {
                    target = Target.Link(link)
                    status = JoinInviteLinkStatus.Loading
                    delay(readDelay)
                    runCatchingExceptions { InvitesApi(link.baseUrl, http).preview(link.code) }
                        .onSuccess {
                            preview = it
                            status = JoinInviteLinkStatus.Ready
                        }
                        .onFailure {
                            Timber.w("Lattice invites: no preview of the invite link (${it.javaClass.simpleName})")
                            status = JoinInviteLinkStatus.Failed
                            error = inviteErrorKind(it, InviteAction.Preview)
                        }
                }
                else -> {
                    val roomLink = roomLinkOf(value)
                    target = roomLink?.let { Target.Address(it) }
                    status = if (roomLink != null) JoinInviteLinkStatus.Ready else JoinInviteLinkStatus.NotALink
                }
            }
        }

        fun handleEvent(event: JoinInviteLinkEvent) {
            when (event) {
                is JoinInviteLinkEvent.UpdateText -> {
                    readDelay = TYPING_DELAY
                    text = event.text
                }
                JoinInviteLinkEvent.Join -> {
                    if (status == JoinInviteLinkStatus.Joining || status == JoinInviteLinkStatus.Loading) return
                    when (val current = target) {
                        is Target.Address -> navigator.onAddress(current.roomLink.roomIdOrAlias, current.roomLink.viaParameters)
                        is Target.Link -> {
                            val spacePreview = preview ?: return
                            status = JoinInviteLinkStatus.Joining
                            error = null
                            coroutineScope.launch {
                                join(current.link)
                                    .onSuccess { spaceId -> navigator.onSpaceJoined(spaceId) }
                                    .onFailure {
                                        Timber.w("Lattice invites: could not join with the invite link (${it.javaClass.simpleName})")
                                        val isBanned = isBanned(spacePreview.spaceId)
                                        status = JoinInviteLinkStatus.Failed
                                        error = inviteErrorKind(it, InviteAction.Redeem) { isBanned }
                                    }
                            }
                        }
                        null -> Unit
                    }
                }
            }
        }

        return JoinInviteLinkState(
            text = text,
            status = status,
            preview = preview,
            isAddress = target is Target.Address,
            foreignHost = (target as? Target.Link)?.let { foreignHostOf(it.link) },
            error = error,
            eventSink = ::handleEvent,
        )
    }

    /** The service invites the user; then they join, through the servers the service names. */
    private suspend fun join(link: ParsedInviteLink): Result<RoomId> = runCatchingExceptions {
        val api = InvitesApi(link.baseUrl, http)
        val redeemed = tokens.withOpenId(api) { auth -> api.redeem(link.code, auth) }
        if (!MatrixPatterns.isRoomId(redeemed.spaceId)) {
            throw InviteServiceException(status = HTTP_BAD_GATEWAY, errcode = InviteServiceException.NOT_A_SERVICE)
        }
        val spaceId = RoomId(redeemed.spaceId)
        joinRoom(spaceId.toRoomIdOrAlias(), redeemed.via, JoinedRoom.Trigger.Invite).getOrThrow()
        spaceId
    }

    private suspend fun isBanned(spaceId: String): Boolean {
        if (!MatrixPatterns.isRoomId(spaceId)) return false
        val info = client.getRoomInfo(RoomId(spaceId)).getOrNull()
        return info?.currentUserMembership == CurrentUserMembership.BANNED
    }

    /** The host of the link, when it is not the user's homeserver, nor the server of their user ID. */
    private fun foreignHostOf(link: ParsedInviteLink): String? {
        val host = hostOf(link.url) ?: return null
        val ownHosts = setOfNotNull(hostOf(client.homeserverUrl), client.sessionId.domainName?.let { hostOf("https://$it") })
        return host.takeIf { it !in ownHosts }
    }

    private fun hostOf(url: String): String? = try {
        URI(url).host?.lowercase()
    } catch (e: URISyntaxException) {
        null
    }

    /** A space's or a room's `matrix.to` address, which goes through the app's own join. */
    private fun roomLinkOf(value: String): PermalinkData.RoomLink? {
        if (!value.startsWith(MATRIX_TO_PREFIX)) return null
        return permalinkParser.parse(value) as? PermalinkData.RoomLink
    }

    private companion object {
        val TYPING_DELAY = 300.milliseconds
        const val MATRIX_TO_PREFIX = "https://matrix.to/#/"
        const val HTTP_BAD_GATEWAY = 502
    }
}
