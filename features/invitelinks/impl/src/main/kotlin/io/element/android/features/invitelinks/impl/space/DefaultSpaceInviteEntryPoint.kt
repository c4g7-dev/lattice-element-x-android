/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.space

import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.invitelinks.api.SpaceInviteEntryPoint
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.di.RoomScope

@ContributesBinding(RoomScope::class)
class DefaultSpaceInviteEntryPoint : SpaceInviteEntryPoint {
    override fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: SpaceInviteEntryPoint.Callback,
    ): Node {
        return parentNode.createNode<SpaceInviteNode>(buildContext, listOf(callback))
    }
}
