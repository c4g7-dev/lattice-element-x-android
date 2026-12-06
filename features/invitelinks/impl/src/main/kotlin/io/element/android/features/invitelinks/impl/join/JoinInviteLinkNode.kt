/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.invitelinks.api.JoinInviteLinkEntryPoint
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias

@ContributesNode(SessionScope::class)
@AssistedInject
class JoinInviteLinkNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    presenterFactory: JoinInviteLinkPresenter.Factory,
) : Node(buildContext, plugins = plugins), JoinInviteLinkNavigator {
    private val callback: JoinInviteLinkEntryPoint.Callback = callback()
    private val params: JoinInviteLinkEntryPoint.Params = inputs()
    private val presenter = presenterFactory.create(params.initialLink, this)

    override fun onSpaceJoined(spaceId: RoomId) {
        callback.onSpaceJoined(spaceId)
    }

    override fun onAddress(roomIdOrAlias: RoomIdOrAlias, viaParameters: List<String>) {
        callback.navigateToAddress(roomIdOrAlias, viaParameters)
    }

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        JoinInviteLinkView(
            state = state,
            onBackClick = callback::onDone,
            modifier = modifier,
        )
    }
}
