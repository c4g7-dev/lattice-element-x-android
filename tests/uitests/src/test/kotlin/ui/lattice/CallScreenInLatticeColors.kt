/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package ui.lattice

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.call.api.ElementCallRoomMember
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.rtc.MatrixRtcConnectionState
import io.element.android.call.api.rtc.MatrixRtcParticipant
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcStreamState
import io.element.android.call.api.rtc.id.UserId
import io.element.android.call.ui.ElementCallScreen
import io.element.android.call.ui.ElementCallScreenState
import io.element.android.call.ui.aCrowdMemberId
import io.element.android.call.ui.aLocalParticipant
import io.element.android.call.ui.aRemoteParticipant
import io.element.android.call.ui.aRemoteSharingParticipant
import io.element.android.call.ui.anElementCallScreenState
import io.element.android.call.ui.theme.ElementCallTheme
import io.element.android.compound.theme.Theme
import io.element.android.features.callnative.impl.rememberElementXCallStyle
import io.element.android.libraries.designsystem.preview.ElementPreview

/**
 * Lattice: the call screen as the app dresses it ([rememberElementXCallStyle]), in Lattice's dark greys: the call on the
 * base, a tile one step up, the control bar's pill the step above. Only `LatticeRenderTest` renders it.
 */
@Preview(widthDp = 412, heightDp = 915, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun CallScreenInLatticeColorsPreview(@PreviewParameter(LatticeCallScreenStatePreviewParam::class) state: ElementCallScreenState) =
    ElementPreview(theme = Theme.Dark) {
        ElementCallTheme(style = rememberElementXCallStyle()) {
            ElementCallScreen(state = state)
        }
    }

@Preview(widthDp = 915, heightDp = 412, device = "spec:width=915dp,height=412dp,orientation=landscape", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun CallScreenInLatticeColorsLandscapePreview(@PreviewParameter(LatticeCallScreenStatePreviewParam::class) state: ElementCallScreenState) =
    ElementPreview(theme = Theme.Dark) {
        ElementCallTheme(style = rememberElementXCallStyle()) {
            ElementCallScreen(state = state)
        }
    }

/** Bob shares his screen with Alice (us), Carol and Dan; then six people in the grid, with no share. */
internal class LatticeCallScreenStatePreviewParam : PreviewParameterProvider<ElementCallScreenState> {
    override val values = sequenceOf(
        aLatticeCallState(people = 4, isSharing = true),
        aLatticeCallState(people = 6),
    )
}

private fun aLatticeCallState(people: Int, isSharing: Boolean = false): ElementCallScreenState {
    val bob = if (isSharing) aRemoteSharingParticipant() else aRemoteParticipant()
    val others = NAMES.drop(2).take(people - 2).mapIndexed { index, name ->
        MatrixRtcParticipant(
            memberId = aCrowdMemberId(index + 1),
            userId = UserId("@${name.lowercase()}:example.org"),
            deviceId = "DEVICE${index + 1}",
            isLocal = false,
            connection = MatrixRtcConnectionState.CONNECTED,
            unableToDecrypt = null,
            streams = listOf(MatrixRtcStreamState(MatrixRtcStreamKind.MICROPHONE, isMuted = index % 2 == 1)),
        )
    }
    return anElementCallScreenState(
        participants = listOf(aLocalParticipant(), bob) + others,
        memberCount = people,
        roomName = "Lounge",
        stageLayout = ElementCallStageLayout.AUTOMATIC,
        roomMembers = NAMES.associate { name ->
            val userId = UserId("@${name.lowercase()}:example.org")
            userId to ElementCallRoomMember(userId = userId, displayName = name, avatarUrl = null)
        },
    )
}

/** Alice is us and Bob is [aRemoteParticipant]; the rest have names of their own. */
private val NAMES = listOf("Alice", "Bob", "Carol", "Dan", "Erin", "Frank")
