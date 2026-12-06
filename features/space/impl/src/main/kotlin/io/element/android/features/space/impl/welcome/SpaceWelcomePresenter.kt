/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.welcome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import im.vector.app.features.analytics.plan.JoinedRoom.Trigger
import io.element.android.features.call.api.CallData
import io.element.android.features.call.api.ElementCallEntryPoint
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.isVoiceChannel
import io.element.android.libraries.matrix.api.room.join.JoinRoom
import io.element.android.libraries.matrix.api.spaces.SpaceRoom
import io.element.android.libraries.matrix.api.spaces.SpaceRoomList
import io.element.android.libraries.matrix.api.welcome.LatticeWelcome
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import io.element.android.libraries.matrix.ui.welcome.LatticeWelcomeSeen
import io.element.android.libraries.matrix.ui.welcome.LatticeWelcomeSource
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Lattice: a space's welcome screen. It is read from the homeserver each time the space's screen opens. It opens by
 * itself the first time the space is opened after the user joined it (see [LatticeWelcomeSeen]), unless a call is ringing
 * or a dialog is open ([SpaceWelcomeInterruptions]): then the next time. "Welcome screen" in the space's menu opens it
 * whenever there is one.
 *
 * A row opens its channel: a room the user is not in is joined first, through the `via` of the space's link to it, with a
 * spinner in the row; a failed join leaves the error under the row and the sheet open. With the voice channels of Labs
 * on, a voice channel's row joins its call, as a tap on a voice channel does in the space and the room list; with them
 * off, a call room is a room like any other, and its row opens its chat.
 */
@Inject
class SpaceWelcomePresenter(
    private val spaceRoomList: SpaceRoomList,
    private val client: MatrixClient,
    private val welcomeSource: LatticeWelcomeSource,
    private val welcomeSeen: LatticeWelcomeSeen,
    private val interruptions: SpaceWelcomeInterruptions,
    private val joinRoom: JoinRoom,
    private val featureFlagService: FeatureFlagService,
    private val elementCallEntryPoint: ElementCallEntryPoint,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : Presenter<SpaceWelcomeState> {
    @Composable
    override fun present(): SpaceWelcomeState {
        val spaceId = spaceRoomList.spaceId
        var welcome by remember { mutableStateOf<LatticeWelcome?>(null) }
        var isShown by remember { mutableStateOf(false) }
        var joinActions by remember { mutableStateOf(emptyMap<RoomId, AsyncAction<Unit>>()) }
        var channelToOpen by remember { mutableStateOf<RoomId?>(null) }
        // The rooms' names and types, from the space's list of its children.
        val children by remember { spaceRoomList.spaceRoomsFlow }.collectAsState(emptyList())
        val voiceChannelsEnabled by remember {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.VoiceChannels)
        }.collectAsState(false)

        LaunchedEffect(Unit) {
            val loaded = welcomeSource.welcome(spaceId)
                .onFailure { Timber.w(it, "Welcome: could not read the welcome screen of $spaceId") }
                .getOrNull()
                ?: return@LaunchedEffect
            welcome = loaded
            if (welcomeSeen.shouldShow(spaceId) && !interruptions.isInterrupted()) {
                isShown = true
                // Seen once shown: in the session's scope, so that leaving the space at once does not undo it.
                sessionCoroutineScope.launch { welcomeSeen.markSeen(spaceId) }
            }
        }

        val spaceWelcome = remember(welcome, children, joinActions, voiceChannelsEnabled) {
            welcome?.toSpaceWelcome(children, joinActions, voiceChannelsEnabled)
        }

        fun close() {
            isShown = false
            // The errors go with the sheet; a join on its way goes on.
            joinActions = joinActions.filterValues { it == AsyncAction.Loading }
        }

        // A voice channel joins its call, and the sheet closes, the space's screen staying; any other channel opens.
        fun open(channel: SpaceWelcomeChannel) {
            if (channel.kind == ChannelKind.Voice) {
                elementCallEntryPoint.startCall(
                    CallData(
                        sessionId = client.sessionId,
                        roomId = channel.roomId,
                        isAudioCall = true,
                        isVoiceChannel = true,
                    )
                )
                close()
            } else {
                channelToOpen = channel.roomId
            }
        }

        fun openChannel(roomId: RoomId) {
            val channel = spaceWelcome?.channels?.firstOrNull { it.roomId == roomId } ?: return
            if (joinActions[roomId] == AsyncAction.Loading) return
            sessionCoroutineScope.launch {
                if (client.getRoomInfo(roomId).getOrNull()?.currentUserMembership == CurrentUserMembership.JOINED) {
                    open(channel)
                    return@launch
                }
                joinActions = joinActions + (roomId to AsyncAction.Loading)
                joinRoom(roomIdOrAlias = roomId.toRoomIdOrAlias(), serverNames = channel.via, trigger = Trigger.SpaceHierarchy)
                    .onSuccess {
                        joinActions = joinActions - roomId
                        // Not where the sheet was closed meanwhile.
                        if (isShown) open(channel)
                    }
                    .onFailure {
                        Timber.w(it, "Welcome: could not join $roomId")
                        joinActions = joinActions + (roomId to AsyncAction.Failure(it))
                    }
            }
        }

        fun handleEvent(event: SpaceWelcomeEvent) {
            when (event) {
                SpaceWelcomeEvent.Show -> if (welcome != null) isShown = true
                is SpaceWelcomeEvent.OpenChannel -> openChannel(event.roomId)
                SpaceWelcomeEvent.ChannelOpened -> {
                    channelToOpen = null
                    close()
                }
                SpaceWelcomeEvent.Dismiss -> close()
            }
        }

        return SpaceWelcomeState(
            welcome = spaceWelcome,
            isShown = isShown && spaceWelcome != null,
            channelToOpen = channelToOpen?.let { roomId -> spaceWelcome?.channels?.firstOrNull { it.roomId == roomId } },
            eventSink = ::handleEvent,
        )
    }
}

private fun LatticeWelcome.toSpaceWelcome(
    children: List<SpaceRoom>,
    joinActions: Map<RoomId, AsyncAction<Unit>>,
    voiceChannelsEnabled: Boolean,
): SpaceWelcome {
    val childrenById = children.associateBy { it.roomId }
    return SpaceWelcome(
        description = description,
        channels = channels.map { channel ->
            val room = childrenById[channel.roomId]
            SpaceWelcomeChannel(
                roomId = channel.roomId,
                title = channel.title,
                emoji = channel.emoji,
                via = channel.via.toImmutableList(),
                name = room?.displayName?.takeIf { it.isNotBlank() },
                // As in the space's list: a call room is a voice channel only with the voice channels of Labs on.
                kind = if (voiceChannelsEnabled && room?.roomType?.isVoiceChannel == true) ChannelKind.Voice else ChannelKind.Text,
                joinAction = joinActions[channel.roomId] ?: AsyncAction.Uninitialized,
            )
        }.toImmutableList(),
    )
}
