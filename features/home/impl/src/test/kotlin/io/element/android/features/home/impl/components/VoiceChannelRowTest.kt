/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.home.impl.components

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.libraries.matrix.ui.components.channels.aVoiceChannelParticipant
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

class VoiceChannelRowTest : RobolectricTest() {
    private val lounge = aRoomListRoomSummary(id = "!lounge:example.org", name = "Lounge", isVoiceChannel = true)

    @Test
    fun `a tap joins the voice channel, a long press opens its menu`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<RoomListEvent>()
        setSafeContent {
            VoiceChannelRow(
                room = lounge,
                participants = persistentListOf(),
                isConnected = false,
                showUnreadCount = false,
                showAllActivity = false,
                eventSink = eventsRecorder,
            )
        }
        onNodeWithText("Join voice").assertIsDisplayed()
        onNodeWithText("Lounge").performClick()
        onNodeWithText("Lounge").performTouchInput { longClick() }
        eventsRecorder.assertList(
            listOf(
                RoomListEvent.JoinVoiceChannel(lounge.roomId),
                RoomListEvent.ShowContextMenu(lounge, isVoiceChannel = true),
            )
        )
    }

    @Test
    fun `who is in it is listed under it, and connected while the user is`() = runAndroidComposeUiTest {
        setSafeContent {
            VoiceChannelRow(
                room = lounge,
                participants = persistentListOf(
                    aVoiceChannelParticipant("@alice:example.org", "Alice"),
                    aVoiceChannelParticipant("@bob:example.org", "Bob", isSharingScreen = true),
                ),
                isConnected = true,
                showUnreadCount = false,
                showAllActivity = false,
                eventSink = EventsRecorder(expectEvents = false),
            )
        }
        onNodeWithText("Connected").assertIsDisplayed()
        // Each person is read out as one: their name, then what they do.
        onNodeWithContentDescription("Alice").assertIsDisplayed()
        onNodeWithContentDescription("Bob, sharing their screen").assertIsDisplayed()
    }
}
