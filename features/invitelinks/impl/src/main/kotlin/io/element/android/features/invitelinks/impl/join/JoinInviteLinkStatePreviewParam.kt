/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.invitelinks.impl.join

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.invitelinks.impl.service.InviteErrorKind
import io.element.android.features.invitelinks.impl.service.InvitePreview

class JoinInviteLinkStatePreviewParam : PreviewParameterProvider<JoinInviteLinkState> {
    override val values: Sequence<JoinInviteLinkState>
        get() = sequenceOf(
            aJoinInviteLinkState(text = "", status = JoinInviteLinkStatus.Empty, preview = null),
            aJoinInviteLinkState(text = "Ab3dE9xY", status = JoinInviteLinkStatus.NotALink, preview = null),
            aJoinInviteLinkState(status = JoinInviteLinkStatus.Loading, preview = null),
            aJoinInviteLinkState(),
            aJoinInviteLinkState(preview = anInvitePreview(name = null, topic = null, memberCount = null)),
            aJoinInviteLinkState(status = JoinInviteLinkStatus.Joining),
            aJoinInviteLinkState(status = JoinInviteLinkStatus.Failed, preview = null, error = InviteErrorKind.Invalid),
            aJoinInviteLinkState(status = JoinInviteLinkStatus.Failed, error = InviteErrorKind.Banned),
            aJoinInviteLinkState(
                text = "https://matrix.to/#/#harbour:example.org",
                status = JoinInviteLinkStatus.Ready,
                preview = null,
                isAddress = true,
            ),
            aJoinInviteLinkState(text = "https://invites.elsewhere.net/invite/Ab3dE9xY", foreignHost = "invites.elsewhere.net"),
        )
}

internal fun anInvitePreview(
    name: String? = "Harbour Club",
    topic: String? = "Boats, tides and the odd sea shanty.",
    memberCount: Long? = 42,
) = InvitePreview(
    code = "Ab3dE9xY",
    spaceId = "!harbour:example.org",
    name = name,
    topic = topic,
    memberCount = memberCount,
    expiresAt = null,
)

internal fun aJoinInviteLinkState(
    text: String = "https://matrix.example.org/invite/Ab3dE9xY",
    status: JoinInviteLinkStatus = JoinInviteLinkStatus.Ready,
    preview: InvitePreview? = anInvitePreview(),
    isAddress: Boolean = false,
    foreignHost: String? = null,
    error: InviteErrorKind? = null,
    eventSink: (JoinInviteLinkEvent) -> Unit = {},
) = JoinInviteLinkState(
    text = text,
    status = status,
    preview = preview,
    isAddress = isAddress,
    foreignHost = foreignHost,
    error = error,
    eventSink = eventSink,
)
