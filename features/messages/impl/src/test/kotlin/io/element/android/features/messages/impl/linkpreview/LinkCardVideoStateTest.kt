/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import com.google.common.truth.Truth.assertThat
import io.element.android.features.miniplayer.api.MiniPlayerPlace
import io.element.android.features.miniplayer.api.MiniPlayerSource
import io.element.android.features.miniplayer.api.MiniPlayerState
import io.element.android.features.miniplayer.api.MiniPlayerVideo
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.features.miniplayer.api.VideoPosition
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import org.junit.Test

class LinkCardVideoStateTest {
    private val embed = VideoEmbed.YouTube("aBc_12-xYz9", 0)
    private val video = MiniPlayerVideo(MiniPlayerSource.Embed(embed), "Bread", A_ROOM_ID, AN_EVENT_ID)
    private val key = MiniPlayerVideo.keyOf(AN_EVENT_ID, embed)

    @Test
    fun `a card shows its video in the card, in the mini player, or stopped where it was left`() {
        val inCard = MiniPlayerState.Playing(video, isFullScreen = false, place = MiniPlayerPlace.Card)
        assertThat(linkCardVideoState(key, inCard, emptyMap())).isEqualTo(LinkCardVideoState.InCard)
        assertThat(linkCardVideoState(key, inCard.copy(place = MiniPlayerPlace.Window), emptyMap()))
            .isEqualTo(LinkCardVideoState.InMiniPlayer)
        // Over the whole screen, it is in the mini player too
        assertThat(linkCardVideoState(key, inCard.copy(place = MiniPlayerPlace.Window, isFullScreen = true), emptyMap()))
            .isEqualTo(LinkCardVideoState.InMiniPlayer)
        val left = VideoPosition(83.0, 300.0)
        assertThat(linkCardVideoState(key, MiniPlayerState.Closed, mapOf(key to left))).isEqualTo(LinkCardVideoState.Idle(left))
        assertThat(linkCardVideoState(key, MiniPlayerState.Closed, emptyMap())).isEqualTo(LinkCardVideoState.Idle(null))
        // The same video in another message is another card's
        val other = video.copy(eventId = AN_EVENT_ID_2)
        assertThat(linkCardVideoState(key, inCard.copy(video = other), mapOf(key to left))).isEqualTo(LinkCardVideoState.Idle(left))
    }

    @Test
    fun `times as players write them`() {
        assertThat(formatVideoTime(0.0)).isEqualTo("0:00")
        assertThat(formatVideoTime(9.9)).isEqualTo("0:09")
        assertThat(formatVideoTime(83.4)).isEqualTo("1:23")
        assertThat(formatVideoTime(600.0)).isEqualTo("10:00")
        assertThat(formatVideoTime(3723.0)).isEqualTo("1:02:03")
        assertThat(formatVideoTime(-5.0)).isEqualTo("0:00")
    }
}
