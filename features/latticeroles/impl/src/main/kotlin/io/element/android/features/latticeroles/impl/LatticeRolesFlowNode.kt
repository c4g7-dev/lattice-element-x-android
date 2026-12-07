/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.latticeroles.impl

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.operation.push
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.latticeroles.impl.editor.RoleEditorNode
import io.element.android.features.latticeroles.impl.list.RolesListNode
import io.element.android.features.latticeroles.impl.members.AddRoleMembersNode
import io.element.android.libraries.architecture.BackstackView
import io.element.android.libraries.architecture.BaseFlowNode
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.di.RoomScope
import kotlinx.parcelize.Parcelize

/** Lattice: the Roles settings of the room in scope: the list of its roles, a role's editor, and members to give it. */
@ContributesNode(RoomScope::class)
@AssistedInject
class LatticeRolesFlowNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
) : BaseFlowNode<LatticeRolesFlowNode.NavTarget>(
    backstack = BackStack(
        initialElement = NavTarget.Root,
        savedStateMap = buildContext.savedStateMap,
    ),
    buildContext = buildContext,
    plugins = plugins,
) {
    sealed interface NavTarget : Parcelable {
        @Parcelize
        data object Root : NavTarget

        /** The editor of the role [roleId], or of a new role for null. */
        @Parcelize
        data class Editor(val roleId: String?) : NavTarget

        @Parcelize
        data class AddMembers(val roleId: String) : NavTarget
    }

    override fun resolve(navTarget: NavTarget, buildContext: BuildContext): Node {
        return when (navTarget) {
            NavTarget.Root -> {
                val callback = object : RolesListNode.Callback {
                    override fun navigateToNewRole() {
                        backstack.push(NavTarget.Editor(roleId = null))
                    }

                    override fun navigateToRole(roleId: String) {
                        backstack.push(NavTarget.Editor(roleId = roleId))
                    }
                }
                createNode<RolesListNode>(buildContext, listOf(callback))
            }
            is NavTarget.Editor -> {
                val callback = object : RoleEditorNode.Callback {
                    override fun navigateToAddMembers(roleId: String) {
                        backstack.push(NavTarget.AddMembers(roleId))
                    }
                }
                createNode<RoleEditorNode>(buildContext, listOf(RoleEditorNode.Inputs(navTarget.roleId), callback))
            }
            is NavTarget.AddMembers -> createNode<AddRoleMembersNode>(buildContext, listOf(AddRoleMembersNode.Inputs(navTarget.roleId)))
        }
    }

    @Composable
    override fun View(modifier: Modifier) {
        BackstackView(modifier)
    }
}
