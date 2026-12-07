/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.rail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.HomeLayout
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/**
 * Lattice: the rail of spaces of the Lattice home layout. What is new behind each icon comes from the rooms the session
 * already lists ([io.element.android.libraries.matrix.api.roomlist.RoomListService.allRooms]) and the spaces' descendants
 * ([io.element.android.libraries.matrix.api.spaces.SpaceService.spaceFiltersFlow]), so the rail costs no request and no
 * sync of its own. The selection and the folded categories are kept while the user is in a chat and back.
 */
@Inject
class SpaceRailPresenter(
    private val client: MatrixClient,
    private val appPreferencesStore: AppPreferencesStore,
    private val coroutineDispatchers: CoroutineDispatchers,
) : Presenter<SpaceRailState> {
    @Composable
    override fun present(): SpaceRailState {
        val homeLayout by remember { appPreferencesStore.getHomeLayoutFlow() }.collectAsState(initial = HomeLayout.Default)
        val isEnabled = homeLayout == HomeLayout.Lattice
        // The space's ID, or none for Home.
        var selectedSpaceId by rememberSaveable { mutableStateOf<String?>(null) }
        // "<space ID or home>/<category>" for each folded category.
        var collapsedKeys by rememberSaveable { mutableStateOf(emptyList<String>()) }

        val railData by produceState<RailData?>(initialValue = null, isEnabled) {
            if (!isEnabled) {
                value = null
                return@produceState
            }
            val spaceFilters = client.spaceService.spaceFiltersFlow
            combine(
                spaceFilters
                    // A session without spaces may have no list of them yet: Home is then every room.
                    .onStart { if (spaceFilters.replayCache.isEmpty()) emit(emptyList()) }
                    .map { filters -> filters.filter { it.level == 0 } }
                    .distinctUntilChanged(),
                client.roomListService.allRooms.summaries,
                ::railData,
            )
                .distinctUntilChanged()
                .flowOn(coroutineDispatchers.computation)
                .collect { value = it }
        }

        val selection = selectedSpaceId?.let { RailSelection.Space(RoomId(it)) } ?: RailSelection.Home
        // Right after the layout changes, the rooms of the other layout may still be there for a moment.
        val data = railData.takeIf { isEnabled }
        // A space the user left, or no longer sees, gives way to Home.
        LaunchedEffect(data, selectedSpaceId) {
            val spaceId = selectedSpaceId ?: return@LaunchedEffect
            if (data != null && data.spaces.none { it.roomId.value == spaceId }) {
                selectedSpaceId = null
            }
        }
        val selectionKey = selectedSpaceId ?: HOME_KEY

        fun handleEvent(event: SpaceRailEvent) {
            when (event) {
                is SpaceRailEvent.Select -> selectedSpaceId = when (val newSelection = event.selection) {
                    RailSelection.Home -> null
                    is RailSelection.Space -> newSelection.spaceId.value
                }
                is SpaceRailEvent.ToggleCategory -> {
                    val key = "$selectionKey/${event.category.name}"
                    collapsedKeys = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
                }
            }
        }

        val collapsedCategories = remember(collapsedKeys, selectionKey) {
            ChannelCategory.entries.filter { "$selectionKey/${it.name}" in collapsedKeys }.toImmutableSet()
        }
        return SpaceRailState(
            isEnabled = isEnabled,
            selection = selection,
            home = data?.home ?: RailUnread.None,
            spaces = data?.spaces ?: persistentListOf(),
            selectedRoomIds = when (selection) {
                RailSelection.Home -> data?.homeRoomIds
                is RailSelection.Space -> data?.spaceRoomIds?.get(selection.spaceId)
            },
            collapsedCategories = collapsedCategories,
            eventSink = ::handleEvent,
        )
    }

    private companion object {
        const val HOME_KEY = "home"
    }
}
