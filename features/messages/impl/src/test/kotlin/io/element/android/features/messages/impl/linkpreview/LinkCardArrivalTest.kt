/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.linkpreview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.TimelineView
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineState
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.features.messages.impl.timeline.protection.aTimelineProtectionState
import io.element.android.features.miniplayer.api.VideoEmbed
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EnsureNeverCalledWithTwoParams
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Test

/**
 * Lattice: a message is sent at once, and the card of its link may come in after it, from the homeserver (an
 * unencrypted room). The timeline is laid out from the bottom, so the card pushes what is above it up: what the user
 * looks at stays where it is, and the timeline stays at its end.
 */
class LinkCardArrivalTest : RobolectricTest() {
    @Test
    fun `a card that comes in under the newest message grows the timeline upwards, and it stays at its end`() = runAndroidComposeUiTest {
        val link = "https://news.example.org/spring-fair"
        val title = "Spring fair: stalls and stage times"
        val preview = aLinkPreview(url = link, title = title, image = null)
        val fromHomeserver = CompletableDeferred<LinkPreview?>()
        val linkPreviews = object : TimelineLinkPreviews {
            override val settings: StateFlow<LinkPreviewSettings?> = MutableStateFlow(LinkPreviewSettings())
            override val hiddenEventIds: StateFlow<Set<EventId>> = MutableStateFlow(emptySet())
            override fun cached(link: TimelineItemLinkPreview, settings: LinkPreviewSettings): LinkPreview? = null
            override suspend fun load(link: TimelineItemLinkPreview, settings: LinkPreviewSettings) = fromHomeserver.await()
            override fun hide(eventId: EventId) = Unit
            override fun play(video: VideoEmbed, title: String?, eventId: EventId?, isFullScreen: Boolean) = Unit

            @Composable
            override fun CardPlayer(video: VideoEmbed, title: String?, eventId: EventId?, modifier: Modifier) = Unit
        }
        // A different sender for each message: a message's row is named after its sender, which tells where it is
        val newest = aTimelineItemEvent(
            senderId = UserId("@ada:example.org"),
            senderDisplayName = "Ada Example",
            content = aTimelineItemTextContent(body = "Stalls for the fair $link"),
        ).copy(linkPreviews = persistentListOf(TimelineItemLinkPreview(link, bundled = null)))
        val earlier = (1..20).map {
            aTimelineItemEvent(
                senderId = UserId("@sender$it:example.org"),
                senderDisplayName = "Sender $it",
                content = aTimelineItemTextContent(body = "Earlier message $it"),
            )
        }
        val events = EventsRecorder<TimelineEvent>()
        setSafeContent(clearAndroidUiDispatcher = true) {
            CompositionLocalProvider(LocalTimelineLinkPreviews provides linkPreviews) {
                TimelineView(
                    // The newest item first: the timeline is laid out from the bottom
                    state = aTimelineState(timelineItems = (listOf<TimelineItem>(newest) + earlier).toImmutableList(), eventSink = events),
                    timelineProtectionState = aTimelineProtectionState(),
                    onUserDataClick = EnsureNeverCalledWithParam(),
                    onLinkClick = EnsureNeverCalledWithParam(),
                    onContentClick = EnsureNeverCalledWithParam(),
                    onMessageLongClick = EnsureNeverCalledWithParam(),
                    onSwipeToReply = EnsureNeverCalledWithParam(),
                    onReactionClick = EnsureNeverCalledWithTwoParams(),
                    onReactionLongClick = EnsureNeverCalledWithTwoParams(),
                    onMoreReactionsClick = EnsureNeverCalledWithParam(),
                    onReadReceiptClick = EnsureNeverCalledWithParam(),
                    onGalleryItemClick = EnsureNeverCalledWithTwoParams(),
                    forceJumpToBottomVisibility = false,
                    onJoinCallClick = EnsureNeverCalledWithParam(),
                )
            }
        }
        // A message's row is named after its sender
        val message = onNodeWithContentDescription("Ada Example")
        val above = onNodeWithContentDescription("Sender 1")
        message.assertIsDisplayed()
        onNodeWithText(title, useUnmergedTree = true).assertDoesNotExist()
        val messageBefore = message.getBoundsInRoot()
        val aboveBefore = above.getBoundsInRoot()
        // At the end of the timeline
        events.assertSingle(TimelineEvent.OnScrollFinished(firstIndex = 0))
        events.clear()

        fromHomeserver.complete(preview)
        waitForIdle()

        val card = onNodeWithText(title, useUnmergedTree = true).assertIsDisplayed()
        val messageAfter = message.getBoundsInRoot()
        val heightBefore = messageBefore.bottom - messageBefore.top
        val growth = messageAfter.bottom - messageAfter.top - heightBefore
        assertThat(growth.value).isGreaterThan(20f)
        // The message's row grew upwards: its foot stays at the end of the timeline...
        assertThat(messageAfter.bottom.value).isWithin(0.5f).of(messageBefore.bottom.value)
        // ...and what is above it went up by as much
        val rise = aboveBefore.bottom - above.getBoundsInRoot().bottom
        assertThat(rise.value).isWithin(0.5f).of(growth.value)
        // The card is in the message's row, in full view
        assertThat(card.getBoundsInRoot().top).isAtLeast(messageAfter.top)
        assertThat(card.getBoundsInRoot().bottom).isAtMost(messageAfter.bottom)
        assertThat(messageAfter.bottom).isAtMost(onRoot().getBoundsInRoot().bottom)
        onNodeWithContentDescription(activity!!.getString(CommonStrings.a11y_jump_to_bottom)).assertDoesNotExist()
        // Not scrolled: nothing for the timeline to report
        events.assertEmpty()
    }
}
