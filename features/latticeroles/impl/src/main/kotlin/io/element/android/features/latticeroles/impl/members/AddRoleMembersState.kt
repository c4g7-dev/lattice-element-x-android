/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.members

import androidx.compose.foundation.text.input.TextFieldState
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet

/**
 * Members to give a role, as on the desktop: the joined members of the space (or room) who do not have it yet.
 *
 * @property searchQuery what the members are narrowed to: a part of their name or of their user id.
 * @property candidates the members who can be given the role, by name; those matching [searchQuery].
 * @property hasCandidates whether anybody at all, whatever [searchQuery], can be given the role.
 * @property selected the members chosen.
 * @property canAdd whether [selected] can be given the role now.
 * @property addAction the role being given: loading, or a failure where some could not be given it (they stay chosen).
 * @property isDone whether every member chosen has the role now.
 * @property eventSink where the screen sends what the user does.
 */
data class AddRoleMembersState(
    val searchQuery: TextFieldState,
    val candidates: AsyncData<ImmutableList<MatrixUser>>,
    val hasCandidates: Boolean,
    val selected: ImmutableSet<UserId>,
    val canAdd: Boolean,
    val addAction: AsyncAction<Unit>,
    val isDone: Boolean,
    val eventSink: (AddRoleMembersEvent) -> Unit,
)
