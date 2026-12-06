/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.space

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.invitelinks.impl.links.InviteLinkSettings
import io.element.android.features.invitelinks.impl.links.InviteRemainingTime
import io.element.android.features.invitelinks.impl.links.InviteTimeUnit
import io.element.android.features.invitelinks.impl.service.InviteErrorKind

class SpaceInviteStatePreviewParam : PreviewParameterProvider<SpaceInviteState> {
    override val values: Sequence<SpaceInviteState>
        get() = sequenceOf(
            aSpaceInviteState(mode = SpaceInviteMode.Loading),
            aSpaceInviteState(),
            aSpaceInviteState(
                mode = aLinkMode(
                    remainingTime = InviteRemainingTime(InviteTimeUnit.Hours, 3),
                    settings = InviteLinkSettings(expiresInS = 21_600L, maxUses = 10L),
                    addressLink = "https://matrix.to/#/#harbour:example.org",
                ),
                isLinkCopied = true,
                isAddressCopied = true,
            ),
            aSpaceInviteState(
                mode = aLinkMode(
                    remainingTime = null,
                    settings = InviteLinkSettings(expiresInS = null, maxUses = null),
                    editor = InviteLinkSettings(expiresInS = 86_400L, maxUses = 25L),
                    error = InviteErrorKind.RateLimited,
                ),
            ),
            aSpaceInviteState(mode = aLinkMode(remainingTime = null, settings = InviteLinkSettings(expiresInS = null, maxUses = 1L))),
            aSpaceInviteState(mode = SpaceInviteMode.TurnOn(isWorking = false, error = null)),
            aSpaceInviteState(mode = SpaceInviteMode.TurnOn(isWorking = true, error = null)),
            aSpaceInviteState(mode = SpaceInviteMode.TurnOn(isWorking = false, error = InviteErrorKind.HelperTimeout)),
            aSpaceInviteState(mode = SpaceInviteMode.AskAdmin, canInviteByName = false),
            aSpaceInviteState(mode = SpaceInviteMode.Address("https://matrix.to/#/#harbour:example.org"), isLinkCopied = true),
            aSpaceInviteState(
                mode = SpaceInviteMode.CreateAddress(
                    canCreate = true,
                    localpart = "harbour-club",
                    serverName = "example.org",
                    isWorking = false,
                    error = InviteErrorKind.AddressTaken,
                ),
            ),
            aSpaceInviteState(
                mode = SpaceInviteMode.CreateAddress(canCreate = false, localpart = "", serverName = "example.org", isWorking = false, error = null),
                canInviteByName = false,
            ),
            aSpaceInviteState(mode = SpaceInviteMode.Private),
            aSpaceInviteState(mode = SpaceInviteMode.Failed(InviteErrorKind.Unreachable), spaceName = null),
        )
}

internal fun aLinkMode(
    remainingTime: InviteRemainingTime? = InviteRemainingTime(InviteTimeUnit.Days, 7),
    settings: InviteLinkSettings = InviteLinkSettings.DEFAULT,
    addressLink: String? = null,
    editor: InviteLinkSettings? = null,
    isBusy: Boolean = false,
    error: InviteErrorKind? = null,
) = SpaceInviteMode.Link(
    url = "https://matrix.example.org/invite/Ab3dE9xY",
    remainingTime = remainingTime,
    settings = settings,
    addressLink = addressLink,
    editor = editor,
    isBusy = isBusy,
    error = error,
)

internal fun aSpaceInviteState(
    mode: SpaceInviteMode = aLinkMode(),
    spaceName: String? = "Harbour Club",
    canInviteByName: Boolean = true,
    isLinkCopied: Boolean = false,
    isAddressCopied: Boolean = false,
    eventSink: (SpaceInviteEvent) -> Unit = {},
) = SpaceInviteState(
    spaceName = spaceName,
    canInviteByName = canInviteByName,
    mode = mode,
    isLinkCopied = isLinkCopied,
    isAddressCopied = isAddressCopied,
    eventSink = eventSink,
)
