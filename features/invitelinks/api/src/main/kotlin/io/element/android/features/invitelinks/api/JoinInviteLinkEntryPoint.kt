/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.api

import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import io.element.android.libraries.architecture.FeatureEntryPoint
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias

/**
 * Lattice: the "Join with an invite link" screen: a field for the link, the space's preview, then Join.
 */
interface JoinInviteLinkEntryPoint : FeatureEntryPoint {
    fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        params: Params,
        callback: Callback,
    ): Node

    /**
     * @property initialLink the link to fill in, from a message or a `lattice://` link, or null for an empty field.
     */
    data class Params(val initialLink: String?) : NodeInputs

    interface Callback : Plugin {
        /** The user joined the space of the invite link: open it. */
        fun onSpaceJoined(spaceId: RoomId)

        /** The user pasted a space's `matrix.to` address: open it, to join it there. */
        fun navigateToAddress(roomIdOrAlias: RoomIdOrAlias, viaParameters: List<String>)

        /** Closes the screen. */
        fun onDone()
    }
}
