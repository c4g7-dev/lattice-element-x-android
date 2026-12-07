/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.spacefilters.aSpaceServiceFilter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.preferences.api.store.HomeLayout
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class SpaceRailPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val harbour = RoomId("!harbour:example.org")
    private val bookClub = RoomId("!bookclub:example.org")
    private val workshop = RoomId("!workshop:example.org")
    private val general = RoomId("!general:example.org")
    private val announcements = RoomId("!announcements:example.org")
    private val readingList = RoomId("!reading:example.org")
    private val benches = RoomId("!benches:example.org")
    private val ben = RoomId("!ben:example.org")

    private val harbourFilter = aSpaceServiceFilter(displayName = "Harbour", roomId = harbour, descendants = listOf(general, announcements, benches))
    private val bookClubFilter = aSpaceServiceFilter(displayName = "Book club", roomId = bookClub, descendants = listOf(readingList))

    // A subspace of Harbour: not on the rail, its rooms are Harbour's
    private val workshopFilter = aSpaceServiceFilter(displayName = "Workshop", roomId = workshop, level = 1, descendants = listOf(benches))

    private val rooms = listOf(
        aRoomSummary(roomId = ben, isDirect = true, numUnreadMessages = 1, numUnreadNotifications = 1),
        aRoomSummary(roomId = general, numUnreadMessages = 4, numUnreadNotifications = 4),
        aRoomSummary(roomId = announcements, numUnreadMessages = 1, numUnreadNotifications = 1, numUnreadMentions = 1),
        aRoomSummary(roomId = benches, numUnreadMessages = 2, numUnreadNotifications = 2),
        aRoomSummary(roomId = readingList),
    )

    @Test
    fun `present - the Lattice layout is the default, with Home selected and every room in Home before the spaces come`() = runTest {
        val presenter = createSpaceRailPresenter()
        presenter.test {
            val state = consumeItemsUntilPredicate { it.selectedRoomIds != null }.last()
            assertThat(state.isEnabled).isTrue()
            assertThat(state.selection).isEqualTo(RailSelection.Home)
            assertThat(state.selectedSpace).isNull()
            assertThat(state.spaces).isEmpty()
            assertThat(state.selectedRoomIds).containsExactly(ben, general, announcements, benches, readingList).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the rail has the top-level spaces, and adds up what is new in each`() = runTest {
        val spaceService = FakeSpaceService()
        val presenter = createSpaceRailPresenter(spaceService = spaceService)
        presenter.test {
            consumeItemsUntilPredicate { it.selectedRoomIds != null }
            spaceService.emitSpaceFilters(listOf(harbourFilter, workshopFilter, bookClubFilter))
            val state = consumeItemsUntilPredicate { it.spaces.isNotEmpty() }.last()
            assertThat(state.spaces.map { it.roomId }).containsExactly(harbour, bookClub).inOrder()
            // 4 + 1 + 2, red for the mention in announcements; the subspace's room counts once
            assertThat(state.spaces[0].unread).isEqualTo(RailUnread(isUnread = true, count = 7, isMention = true))
            assertThat(state.spaces[1].unread).isEqualTo(RailUnread.None)
            assertThat(state.home).isEqualTo(RailUnread(isUnread = true, count = 1, isMention = false))
            assertThat(state.selectedRoomIds).containsExactly(ben)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - selecting a space lists its rooms and its subspaces', and Home again the others`() = runTest {
        val spaceService = FakeSpaceService()
        val presenter = createSpaceRailPresenter(spaceService = spaceService)
        presenter.test {
            consumeItemsUntilPredicate { it.selectedRoomIds != null }
            spaceService.emitSpaceFilters(listOf(harbourFilter, workshopFilter, bookClubFilter))
            val withSpaces = consumeItemsUntilPredicate { it.spaces.isNotEmpty() }.last()
            withSpaces.eventSink(SpaceRailEvent.Select(RailSelection.Space(harbour)))
            val inHarbour = consumeItemsUntilPredicate { it.selection == RailSelection.Space(harbour) }.last()
            assertThat(inHarbour.selectedSpace?.name).isEqualTo("Harbour")
            assertThat(inHarbour.selectedRoomIds).containsExactly(general, announcements, benches).inOrder()

            inHarbour.eventSink(SpaceRailEvent.Select(RailSelection.Home))
            val home = consumeItemsUntilPredicate { it.selection == RailSelection.Home }.last()
            assertThat(home.selectedRoomIds).containsExactly(ben)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - when the selected space leaves the rail, Home is selected`() = runTest {
        val spaceService = FakeSpaceService()
        val presenter = createSpaceRailPresenter(spaceService = spaceService)
        presenter.test {
            consumeItemsUntilPredicate { it.selectedRoomIds != null }
            spaceService.emitSpaceFilters(listOf(harbourFilter, bookClubFilter))
            consumeItemsUntilPredicate { it.spaces.isNotEmpty() }.last()
                .eventSink(SpaceRailEvent.Select(RailSelection.Space(bookClub)))
            consumeItemsUntilPredicate { it.selection == RailSelection.Space(bookClub) }
            spaceService.emitSpaceFilters(listOf(harbourFilter))
            val state = consumeItemsUntilPredicate { it.spaces.size == 1 && it.selection == RailSelection.Home }.last()
            assertThat(state.selectedSpace).isNull()
            assertThat(state.selectedRoomIds).containsExactly(ben, readingList).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a category is folded in what is selected only`() = runTest {
        val spaceService = FakeSpaceService()
        val presenter = createSpaceRailPresenter(spaceService = spaceService)
        presenter.test {
            consumeItemsUntilPredicate { it.selectedRoomIds != null }
            spaceService.emitSpaceFilters(listOf(harbourFilter))
            val home = consumeItemsUntilPredicate { it.spaces.isNotEmpty() }.last()
            home.eventSink(SpaceRailEvent.ToggleCategory(ChannelCategory.LowPriority))
            val folded = consumeItemsUntilPredicate { it.collapsedCategories.isNotEmpty() }.last()
            assertThat(folded.collapsedCategories).containsExactly(ChannelCategory.LowPriority)

            folded.eventSink(SpaceRailEvent.Select(RailSelection.Space(harbour)))
            val inHarbour = consumeItemsUntilPredicate { it.selection == RailSelection.Space(harbour) }.last()
            assertThat(inHarbour.collapsedCategories).isEmpty()
            inHarbour.eventSink(SpaceRailEvent.ToggleCategory(ChannelCategory.TextChannels))
            assertThat(consumeItemsUntilPredicate { it.collapsedCategories.isNotEmpty() }.last().collapsedCategories)
                .containsExactly(ChannelCategory.TextChannels)

            inHarbour.eventSink(SpaceRailEvent.Select(RailSelection.Home))
            val backHome = consumeItemsUntilPredicate { it.selection == RailSelection.Home }.last()
            assertThat(backHome.collapsedCategories).containsExactly(ChannelCategory.LowPriority)
            backHome.eventSink(SpaceRailEvent.ToggleCategory(ChannelCategory.LowPriority))
            assertThat(consumeItemsUntilPredicate { it.collapsedCategories.isEmpty() }.last().selection).isEqualTo(RailSelection.Home)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - with the Classic layout, no rail and no narrowing of the list`() = runTest {
        val presenter = createSpaceRailPresenter(appPreferencesStore = InMemoryAppPreferencesStore(homeLayout = HomeLayout.Classic))
        presenter.test {
            val state = consumeItemsUntilPredicate { !it.isEnabled }.last()
            assertThat(state.selectedRoomIds).isNull()
            assertThat(state.spaces).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - choosing the layout in the settings switches the rail on and off`() = runTest {
        val appPreferencesStore = InMemoryAppPreferencesStore(homeLayout = HomeLayout.Lattice)
        val presenter = createSpaceRailPresenter(appPreferencesStore = appPreferencesStore)
        presenter.test {
            assertThat(consumeItemsUntilPredicate { it.selectedRoomIds != null }.last().isEnabled).isTrue()
            appPreferencesStore.setHomeLayout(HomeLayout.Classic)
            val classic = consumeItemsUntilPredicate { !it.isEnabled }.last()
            assertThat(classic.selectedRoomIds).isNull()
            appPreferencesStore.setHomeLayout(HomeLayout.Lattice)
            assertThat(consumeItemsUntilPredicate { it.isEnabled && it.selectedRoomIds != null }.last().selection).isEqualTo(RailSelection.Home)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.createSpaceRailPresenter(
        spaceService: FakeSpaceService = FakeSpaceService(),
        summaries: List<RoomSummary> = rooms,
        appPreferencesStore: InMemoryAppPreferencesStore = InMemoryAppPreferencesStore(),
    ): SpaceRailPresenter {
        val allRooms = FakeDynamicRoomList(summaries = MutableStateFlow(summaries))
        return SpaceRailPresenter(
            client = FakeMatrixClient(
                roomListService = FakeRoomListService(createRoomListLambda = { allRooms }),
                spaceService = spaceService,
            ),
            appPreferencesStore = appPreferencesStore,
            coroutineDispatchers = testCoroutineDispatchers(),
        )
    }
}
