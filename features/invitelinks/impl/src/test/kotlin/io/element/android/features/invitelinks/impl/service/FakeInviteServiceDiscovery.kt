/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.service

class FakeInviteServiceDiscovery(
    private val result: () -> InviteServiceHandle? = { null },
) : InviteServiceDiscovery {
    override suspend fun find(): InviteServiceHandle? = result()
}
