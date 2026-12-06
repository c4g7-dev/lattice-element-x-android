/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias

class FakeJoinInviteLinkNavigator : JoinInviteLinkNavigator {
    val joinedSpaces = mutableListOf<RoomId>()
    val addresses = mutableListOf<Pair<RoomIdOrAlias, List<String>>>()

    override fun onSpaceJoined(spaceId: RoomId) {
        joinedSpaces += spaceId
    }

    override fun onAddress(roomIdOrAlias: RoomIdOrAlias, viaParameters: List<String>) {
        addresses += roomIdOrAlias to viaParameters
    }
}
