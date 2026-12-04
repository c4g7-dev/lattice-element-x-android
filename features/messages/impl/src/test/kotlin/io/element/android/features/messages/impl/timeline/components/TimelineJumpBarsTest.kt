/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.libraries.matrix.api.core.UniqueId
import org.junit.Test

class TimelineJumpBarsTest {
    @Test
    fun `the first unread message is the one just after the read marker`() {
        // Newest first: the read marker at 2, the first unread message just before it in the list.
        val items = listOf(
            aTimelineItemEvent().copy(sentTime = "14:40"),
            aTimelineItemEvent().copy(sentTime = "14:32"),
            TimelineItem.Virtual(id = UniqueId("marker"), model = TimelineItemReadMarkerModel),
            aTimelineItemEvent().copy(sentTime = "13:05"),
        )
        assertThat(items.firstUnreadSentTime(markerIndex = 2)).isEqualTo("14:32")
    }

    @Test
    fun `a read marker past the loaded items leads to the oldest one loaded`() {
        val items = listOf(
            aTimelineItemEvent().copy(sentTime = "14:40"),
            aTimelineItemEvent().copy(sentTime = "14:32"),
        )
        assertThat(items.firstUnreadSentTime(markerIndex = items.size)).isEqualTo("14:32")
    }

    @Test
    fun `without a message after the read marker there is no time`() {
        assertThat(emptyList<TimelineItem>().firstUnreadSentTime(markerIndex = 0)).isNull()
        assertThat(listOf(aTimelineItemEvent().copy(sentTime = "")).firstUnreadSentTime(markerIndex = 1)).isNull()
    }

    @Test
    fun `far back is more than one and a half screens from the newest message`() {
        assertThat(isFarFromPresent(firstVisibleItemIndex = 0, visibleItemCount = 10)).isFalse()
        assertThat(isFarFromPresent(firstVisibleItemIndex = 15, visibleItemCount = 10)).isFalse()
        assertThat(isFarFromPresent(firstVisibleItemIndex = 16, visibleItemCount = 10)).isTrue()
        // Nothing laid out yet.
        assertThat(isFarFromPresent(firstVisibleItemIndex = 40, visibleItemCount = 0)).isFalse()
    }
}
