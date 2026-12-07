/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.members

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf

class AddRoleMembersStatePreviewParam : PreviewParameterProvider<AddRoleMembersState> {
    override val values: Sequence<AddRoleMembersState>
        get() = sequenceOf(
            anAddRoleMembersState(),
            anAddRoleMembersState(query = "zz", candidates = AsyncData.Success(persistentListOf())),
            anAddRoleMembersState(candidates = AsyncData.Success(persistentListOf()), hasCandidates = false),
        )
}

/** The members of a made-up space on example.org who are not moderators yet; Chiara is chosen. */
internal fun anAddRoleMembersState(
    query: String = "",
    candidates: AsyncData<ImmutableList<MatrixUser>> = AsyncData.Success(
        persistentListOf(
            MatrixUser(UserId("@chiara:example.org"), "Chiara"),
            MatrixUser(UserId("@dmitri:example.org"), "Dmitri"),
            MatrixUser(UserId("@elif:example.org"), "Elif"),
            MatrixUser(UserId("@fiona:example.org")),
        )
    ),
    hasCandidates: Boolean = true,
) = AddRoleMembersState(
    searchQuery = TextFieldState(query),
    candidates = candidates,
    hasCandidates = hasCandidates,
    selected = persistentSetOf(UserId("@chiara:example.org")),
    canAdd = true,
    addAction = AsyncAction.Uninitialized,
    isDone = false,
    eventSink = {},
)
