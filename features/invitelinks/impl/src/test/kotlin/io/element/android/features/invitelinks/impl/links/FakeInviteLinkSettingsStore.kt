/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.links

class FakeInviteLinkSettingsStore(
    var settings: InviteLinkSettings = InviteLinkSettings.DEFAULT,
) : InviteLinkSettingsStore {
    override suspend fun load(): InviteLinkSettings = settings

    override suspend fun save(settings: InviteLinkSettings) {
        this.settings = settings
    }
}
