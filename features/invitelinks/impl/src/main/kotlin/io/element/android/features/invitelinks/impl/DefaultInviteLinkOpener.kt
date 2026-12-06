/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.invitelinks.api.InviteLinkOpener
import io.element.android.libraries.di.SessionScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultInviteLinkOpener : InviteLinkOpener {
    // The last link waits for the session's navigation, which collects them.
    private val channel = Channel<String>(Channel.CONFLATED)

    override val links: Flow<String> = channel.receiveAsFlow()

    override fun open(link: String) {
        channel.trySend(link)
    }
}
