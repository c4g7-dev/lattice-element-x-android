/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl.editor

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.RoomScope

@ContributesNode(RoomScope::class)
@AssistedInject
class RoleEditorNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    presenterFactory: RoleEditorPresenter.Factory,
) : Node(buildContext, plugins = plugins) {
    /** The role to edit, or null for a new one. */
    data class Inputs(val roleId: String?) : NodeInputs

    interface Callback : Plugin {
        fun navigateToAddMembers(roleId: String)
    }

    private val inputs: Inputs = inputs()
    private val callback: Callback = callback()
    private val presenter = presenterFactory.create(inputs.roleId)

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        RoleEditorView(
            state = state,
            onBackClick = ::navigateUp,
            onAddMembersClick = callback::navigateToAddMembers,
            onDone = ::navigateUp,
            modifier = modifier,
        )
    }
}
