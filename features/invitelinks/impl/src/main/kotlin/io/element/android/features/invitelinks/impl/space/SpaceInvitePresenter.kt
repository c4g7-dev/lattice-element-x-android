/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.space

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.invitelinks.impl.helper.HelperAccount
import io.element.android.features.invitelinks.impl.links.InviteLinkSettings
import io.element.android.features.invitelinks.impl.links.InviteLinkSettingsStore
import io.element.android.features.invitelinks.impl.links.addressLink
import io.element.android.features.invitelinks.impl.links.cleanLocalpart
import io.element.android.features.invitelinks.impl.links.localpartFromName
import io.element.android.features.invitelinks.impl.links.pickReusableLink
import io.element.android.features.invitelinks.impl.links.remainingTime
import io.element.android.features.invitelinks.impl.links.settings
import io.element.android.features.invitelinks.impl.service.InviteAccessTokens
import io.element.android.features.invitelinks.impl.service.InviteAction
import io.element.android.features.invitelinks.impl.service.InviteErrorKind
import io.element.android.features.invitelinks.impl.service.InviteLinkObject
import io.element.android.features.invitelinks.impl.service.InviteServiceDiscovery
import io.element.android.features.invitelinks.impl.service.InvitesApi
import io.element.android.features.invitelinks.impl.service.inviteErrorKind
import io.element.android.features.invitelinks.impl.service.isHelperNotInSpace
import io.element.android.features.invitelinks.impl.service.withAccessToken
import io.element.android.libraries.androidutils.clipboard.ClipboardHelper
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.StateEventType
import io.element.android.libraries.matrix.api.room.join.JoinRule
import io.element.android.libraries.matrix.api.room.powerlevels.permissionsAsState
import io.element.android.libraries.matrix.api.room.powerlevels.use
import io.element.android.libraries.matrix.api.roomAliasFromName
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/**
 * Lattice: the "Invite friends to <Space>" screen, as the desktop's `InvitePeopleViewModel`.
 */
@Inject
class SpaceInvitePresenter(
    private val room: JoinedRoom,
    private val client: MatrixClient,
    private val discovery: InviteServiceDiscovery,
    private val accessTokens: InviteAccessTokens,
    private val settingsStore: InviteLinkSettingsStore,
    private val clipboardHelper: ClipboardHelper,
    private val clock: SystemClock,
) : Presenter<SpaceInviteState> {
    /** The service and the helper account, once known. */
    private class Service(val api: InvitesApi, val helper: HelperAccount?)

    @Composable
    override fun present(): SpaceInviteState {
        val coroutineScope = rememberCoroutineScope()
        val roomInfo by room.roomInfoFlow.collectAsState()
        val canInviteByName by room.permissionsAsState(false) { it.canOwnUserInvite() }
        var mode: SpaceInviteMode by remember { mutableStateOf(SpaceInviteMode.Loading) }
        var service: Service? by remember { mutableStateOf(null) }
        var loads by remember { mutableIntStateOf(0) }
        var isLinkCopied by remember { mutableStateOf(false) }
        var isAddressCopied by remember { mutableStateOf(false) }
        var linkCopiedJob: Job? by remember { mutableStateOf(null) }
        var addressCopiedJob: Job? by remember { mutableStateOf(null) }

        LaunchedEffect(loads) {
            mode = SpaceInviteMode.Loading
            mode = load(onService = { service = it })
        }

        // While links wait for the helper account, they come on as soon as it is in the space, whoever invited it.
        val isWaitingForHelper = mode == SpaceInviteMode.AskAdmin || (mode as? SpaceInviteMode.TurnOn)?.isWorking == false
        LaunchedEffect(isWaitingForHelper) {
            val helper = service?.helper
            if (!isWaitingForHelper || helper == null) return@LaunchedEffect
            room.roomInfoFlow.drop(1).collect {
                if (helper.isReady()) loads++
            }
        }

        fun handleEvent(event: SpaceInviteEvent) {
            when (event) {
                SpaceInviteEvent.CopyLink -> {
                    val text = when (val current = mode) {
                        is SpaceInviteMode.Link -> current.url
                        is SpaceInviteMode.Address -> current.addressLink
                        else -> null
                    } ?: return
                    clipboardHelper.copyPlainText(text) {}
                    isLinkCopied = true
                    linkCopiedJob?.cancel()
                    linkCopiedJob = coroutineScope.launch {
                        delay(COPIED_DURATION)
                        isLinkCopied = false
                    }
                }
                SpaceInviteEvent.CopyAddress -> {
                    val addressLink = (mode as? SpaceInviteMode.Link)?.addressLink ?: return
                    clipboardHelper.copyPlainText(addressLink) {}
                    isAddressCopied = true
                    addressCopiedJob?.cancel()
                    addressCopiedJob = coroutineScope.launch {
                        delay(COPIED_DURATION)
                        isAddressCopied = false
                    }
                }
                SpaceInviteEvent.OpenEditor -> updateLink(mode) { it.copy(editor = it.settings, error = null) }?.let { mode = it }
                SpaceInviteEvent.CloseEditor -> updateLink(mode) { it.copy(editor = null) }?.let { mode = it }
                is SpaceInviteEvent.SetExpiry -> updateLink(mode) { link ->
                    link.copy(editor = link.editor?.copy(expiresInS = event.expiresInS))
                }?.let { mode = it }
                is SpaceInviteEvent.SetMaxUses -> updateLink(mode) { link ->
                    link.copy(editor = link.editor?.copy(maxUses = event.maxUses))
                }?.let { mode = it }
                SpaceInviteEvent.Generate -> {
                    val current = mode as? SpaceInviteMode.Link ?: return
                    val api = service?.api ?: return
                    if (current.isBusy) return
                    val settings = current.editor ?: current.settings
                    mode = current.copy(isBusy = true, error = null)
                    coroutineScope.launch {
                        mode = generate(api, settings, current) { service?.helper }
                    }
                }
                SpaceInviteEvent.TurnOn -> {
                    val current = mode as? SpaceInviteMode.TurnOn ?: return
                    val loaded = service ?: return
                    val helper = loaded.helper ?: return
                    if (current.isWorking) return
                    mode = SpaceInviteMode.TurnOn(isWorking = true, error = null)
                    coroutineScope.launch {
                        runCatchingExceptions { helper.turnOn() }
                            .onSuccess {
                                mode = SpaceInviteMode.Loading
                                mode = ensureLink(loaded.api, helper, roomInfo.addressLinkIfPublic())
                            }
                            .onFailure { error ->
                                Timber.w("Lattice invites: could not turn on invite links (${error.javaClass.simpleName})")
                                mode = SpaceInviteMode.TurnOn(isWorking = false, error = inviteErrorKind(error, InviteAction.Create))
                            }
                    }
                }
                is SpaceInviteEvent.UpdateLocalpart -> {
                    val current = mode as? SpaceInviteMode.CreateAddress ?: return
                    mode = current.copy(localpart = cleanLocalpart(event.text), error = null)
                }
                SpaceInviteEvent.CreateAddress -> {
                    val current = mode as? SpaceInviteMode.CreateAddress ?: return
                    if (current.isWorking || !current.canCreate) return
                    val alias = client.roomAliasFromName(current.localpart) ?: return
                    mode = current.copy(isWorking = true, error = null)
                    coroutineScope.launch {
                        mode = runCatchingExceptions {
                            // False: the address is someone else's.
                            if (!room.publishRoomAliasInRoomDirectory(alias).getOrThrow()) return@runCatchingExceptions false
                            room.updateCanonicalAlias(alias, room.info().alternativeAliases).getOrThrow()
                            true
                        }.fold(
                            onSuccess = { isCreated ->
                                if (isCreated) {
                                    SpaceInviteMode.Address("https://matrix.to/#/${alias.value}")
                                } else {
                                    current.copy(isWorking = false, error = InviteErrorKind.AddressTaken)
                                }
                            },
                            onFailure = { error -> current.copy(isWorking = false, error = inviteErrorKind(error, InviteAction.Create)) },
                        )
                    }
                }
                SpaceInviteEvent.Retry -> loads++
            }
        }

        return SpaceInviteState(
            spaceName = roomInfo.name,
            canInviteByName = canInviteByName,
            mode = mode,
            isLinkCopied = isLinkCopied,
            isAddressCopied = isAddressCopied,
            eventSink = ::handleEvent,
        )
    }

    private fun updateLink(mode: SpaceInviteMode, update: (SpaceInviteMode.Link) -> SpaceInviteMode.Link): SpaceInviteMode? {
        return (mode as? SpaceInviteMode.Link)?.let(update)
    }

    private suspend fun load(onService: (Service?) -> Unit): SpaceInviteMode {
        val handle = runCatchingExceptions { discovery.find() }.getOrNull()
        val info = room.info()
        val isPublic = info.joinRule == JoinRule.Public
        val addressLink = info.addressLinkIfPublic()
        if (handle == null) {
            onService(null)
            return withoutService(isPublic, addressLink)
        }
        val botUserId = handle.info?.botUserId?.takeIf { MatrixPatterns.isUserId(it) }
        if (botUserId == null) {
            onService(Service(handle.api, helper = null))
            return SpaceInviteMode.Failed(InviteErrorKind.Unreachable)
        }
        val helper = HelperAccount(room, UserId(botUserId))
        onService(Service(handle.api, helper))
        val canInvite = room.roomPermissions().use(false) { it.canOwnUserInvite() }
        return when {
            !canInvite -> if (isPublic) withoutService(isPublic = true, addressLink = addressLink) else SpaceInviteMode.AskAdmin
            !helper.isReady() -> helperMissing(helper)
            else -> ensureLink(handle.api, helper, addressLink)
        }
    }

    /** The space's address, where it is public and has one. */
    private fun RoomInfo.addressLinkIfPublic(): String? {
        return if (joinRule == JoinRule.Public) addressLink() else null
    }

    private suspend fun withoutService(isPublic: Boolean, addressLink: String?): SpaceInviteMode {
        return when {
            !isPublic -> SpaceInviteMode.Private
            addressLink != null -> SpaceInviteMode.Address(addressLink)
            else -> SpaceInviteMode.CreateAddress(
                canCreate = room.roomPermissions().use(false) { it.canOwnUserSendState(StateEventType.RoomCanonicalAlias) },
                localpart = localpartFromName(room.info().name.orEmpty()),
                serverName = client.userIdServerName(),
                isWorking = false,
                error = null,
            )
        }
    }

    private suspend fun helperMissing(helper: HelperAccount): SpaceInviteMode {
        return if (helper.canTurnOn()) SpaceInviteMode.TurnOn(isWorking = false, error = null) else SpaceInviteMode.AskAdmin
    }

    /** The newest link of the user that is still good, else a new one, with the last settings. */
    private suspend fun ensureLink(api: InvitesApi, helper: HelperAccount, addressLink: String?): SpaceInviteMode {
        val settings = settingsStore.load()
        return runCatchingExceptions {
            accessTokens.withAccessToken(api) { auth ->
                val links = api.listLinks(room.roomId.value, auth)
                pickReusableLink(links, client.sessionId.value, settings, clock.epochMillis())
                    ?: api.createLink(room.roomId.value, auth, settings.expiresInS, settings.maxUses)
            }
        }.fold(
            onSuccess = { link -> linkMode(link, addressLink) },
            onFailure = { error ->
                Timber.w("Lattice invites: could not get an invite link (${error.javaClass.simpleName})")
                if (error.isHelperNotInSpace()) helperMissing(helper) else SpaceInviteMode.Failed(inviteErrorKind(error, InviteAction.Create))
            },
        )
    }

    private suspend fun generate(
        api: InvitesApi,
        settings: InviteLinkSettings,
        current: SpaceInviteMode.Link,
        helper: () -> HelperAccount?,
    ): SpaceInviteMode {
        return runCatchingExceptions {
            accessTokens.withAccessToken(api) { auth -> api.createLink(room.roomId.value, auth, settings.expiresInS, settings.maxUses) }
        }.fold(
            onSuccess = { link ->
                settingsStore.save(settings)
                linkMode(link, current.addressLink)
            },
            onFailure = { error ->
                Timber.w("Lattice invites: could not make a new invite link (${error.javaClass.simpleName})")
                val helperAccount = helper()
                if (error.isHelperNotInSpace() && helperAccount != null) {
                    helperMissing(helperAccount)
                } else {
                    current.copy(isBusy = false, error = inviteErrorKind(error, InviteAction.Create))
                }
            },
        )
    }

    private fun linkMode(link: InviteLinkObject, addressLink: String?) = SpaceInviteMode.Link(
        url = link.url,
        remainingTime = remainingTime(link.expiresAt, clock.epochMillis()),
        settings = link.settings(),
        addressLink = addressLink,
        editor = null,
        isBusy = false,
        error = null,
    )

    private companion object {
        val COPIED_DURATION = 2.seconds
    }
}
