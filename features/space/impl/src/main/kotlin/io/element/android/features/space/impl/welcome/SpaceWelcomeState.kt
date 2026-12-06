/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.welcome

import androidx.compose.runtime.Immutable
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import kotlinx.collections.immutable.ImmutableList

/**
 * Lattice: a space's welcome screen, as on the desktop.
 *
 * @property welcome what the welcome screen shows, or null where the space has none to show: then neither the sheet nor
 * the menu's "Welcome screen".
 * @property isShown whether the sheet is open.
 * @property channelToOpen a channel the user is in now, to open: whoever shows the sheet opens it, closes the sheet and
 * says so with [SpaceWelcomeEvent.ChannelOpened].
 * @property eventSink what the sheet and the space's menu do.
 */
data class SpaceWelcomeState(
    val welcome: SpaceWelcome?,
    val isShown: Boolean,
    val channelToOpen: SpaceWelcomeChannel?,
    val eventSink: (SpaceWelcomeEvent) -> Unit,
)

/**
 * What a space's welcome screen shows.
 *
 * @property description plain text, with its line breaks; null for none.
 * @property channels the channels to get started in, in order, only those whose room is a child of the space.
 */
@Immutable
data class SpaceWelcome(
    val description: String?,
    val channels: ImmutableList<SpaceWelcomeChannel>,
)

/**
 * A row of a space's welcome screen.
 *
 * @property roomId the channel's room.
 * @property title what the row says in bold.
 * @property emoji drawn as text in the row's square; without it, the [kind]'s `#` or speaker.
 * @property via the servers to join the room through, from the space's link to it.
 * @property name the room's name, under the title, where it is known: the space's list of its children has it.
 * @property kind a text channel, or a voice channel (a room that is its call, with the voice channels of Labs on): its
 * row joins its call.
 * @property joinAction joining the room from the row: [AsyncAction.Loading] with a spinner, [AsyncAction.Failure] with
 * the error under the row.
 */
@Immutable
data class SpaceWelcomeChannel(
    val roomId: RoomId,
    val title: String,
    val emoji: String?,
    val via: ImmutableList<String>,
    val name: String?,
    val kind: ChannelKind,
    val joinAction: AsyncAction<Unit>,
)
