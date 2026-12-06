/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.space.impl.welcome

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.ui.components.channels.ChannelKind
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

open class SpaceWelcomeStatePreviewParam : PreviewParameterProvider<SpaceWelcomeState> {
    override val values: Sequence<SpaceWelcomeState>
        get() = sequenceOf(
            // A description, and a channel with an emoji, a text channel without and a voice channel.
            aSpaceWelcomeState(),
            // Channels without a description.
            aSpaceWelcomeState(welcome = aSpaceWelcome(description = null)),
            // A row being joined.
            aSpaceWelcomeState(welcome = aSpaceWelcome(joinActions = mapOf(HELLO to AsyncAction.Loading))),
            // A row that could not be joined.
            aSpaceWelcomeState(welcome = aSpaceWelcome(joinActions = mapOf(HELLO to AsyncAction.Failure(Exception("Not reachable"))))),
        )
}

private val RULES = RoomId("!rules:example.org")
private val HELLO = RoomId("!hello:example.org")
private val LOUNGE = RoomId("!lounge:example.org")

fun aSpaceWelcomeState(
    welcome: SpaceWelcome? = aSpaceWelcome(),
    isShown: Boolean = welcome != null,
    channelToOpen: SpaceWelcomeChannel? = null,
    eventSink: (SpaceWelcomeEvent) -> Unit = {},
) = SpaceWelcomeState(
    welcome = welcome,
    isShown = isShown,
    channelToOpen = channelToOpen,
    eventSink = eventSink,
)

fun aSpaceWelcome(
    description: String? = "A harbour for people who build weather stations. Say hi, then show us yours.\n\nNew here? Start with the rules.",
    joinActions: Map<RoomId, AsyncAction<Unit>> = emptyMap(),
) = SpaceWelcome(
    description = description,
    channels = listOf(
        aSpaceWelcomeChannel(roomId = RULES, title = "Read the rules", emoji = "📜", name = "rules"),
        aSpaceWelcomeChannel(roomId = HELLO, title = "Say hello", name = "hello"),
        aSpaceWelcomeChannel(roomId = LOUNGE, title = "Hang out on a call", name = "Lounge", kind = ChannelKind.Voice),
    ).map { channel -> joinActions[channel.roomId]?.let { channel.copy(joinAction = it) } ?: channel }.toImmutableList(),
)

fun aSpaceWelcomeChannel(
    roomId: RoomId = HELLO,
    title: String = "Say hello",
    emoji: String? = null,
    name: String? = "hello",
    kind: ChannelKind = ChannelKind.Text,
    joinAction: AsyncAction<Unit> = AsyncAction.Uninitialized,
) = SpaceWelcomeChannel(
    roomId = roomId,
    title = title,
    emoji = emoji,
    via = persistentListOf("example.org"),
    name = name,
    kind = kind,
    joinAction = joinAction,
)
