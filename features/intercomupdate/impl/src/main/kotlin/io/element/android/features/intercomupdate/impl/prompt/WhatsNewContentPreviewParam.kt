/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import java.time.ZoneOffset
import java.util.Locale

open class WhatsNewContentPreviewParam : PreviewParameterProvider<WhatsNewContent> {
    override val values: Sequence<WhatsNewContent>
        get() = sequenceOf(
            // After an update: the release's picture, its highlights, and the release it skipped.
            aWhatsNewContent(listOf(aHighlightsNote(), anOlderNote()), picture = aWhatsNewPicture()),
            // A release without a picture of its own: an update on offer, a skipped release, a build without one.
            aWhatsNewContent(listOf(aHighlightsNote(), anOlderNote())),
            // The skipped release opened: older notes without highlights, a lead and a sentence of each bullet.
            aWhatsNewContent(listOf(aHighlightsNote(), anOlderNote()), expanded = setOf(OLDER)),
            // Notes without highlights, and nothing known of the day.
            aWhatsNewContent(listOf(anOlderNote().copy(publishedAt = null))),
        )
}

private const val NEWEST = "26.11.1-intercom.20"
private const val OLDER = "26.11.1-intercom.19"

fun aWhatsNewContent(
    notes: List<ReleaseNote> = listOf(aHighlightsNote()),
    picture: WhatsNewPicture? = null,
    expanded: Set<String> = emptySet(),
): WhatsNewContent = requireNotNull(whatsNewContent(notes, picture, expanded, Locale.UK, ZoneOffset.UTC))

fun aHighlightsNote() = ReleaseNote(
    versionName = NEWEST,
    versionCode = 2_026_110_140,
    publishedAt = "2026-12-05T18:04:11Z",
    notes = """
        ![The member list with roles](https://example.org/docs/images/roles.png)

        <sub>Made-up people of example.org.</sub>

        ### Highlights

        - New · **Roles with colours.** Names take the colour of a member's highest role.
        - New · **Roles in the member list.** Admins and moderators get groups of their own.
        - Improved · **What's new looks new.** A picture, short highlights, and the long notes one tap away.
        - Fixed · **A gap under the composer.** It no longer jumps by a pixel when a reply opens.

        ### Details

        - **Roles with colours**, as on the desktop. The long notes go on here.
    """.trimIndent(),
)

fun anOlderNote() = ReleaseNote(
    versionName = OLDER,
    versionCode = 2_026_110_139,
    publishedAt = "2026-11-28T10:00:00Z",
    notes = """
        `android-v26.11.1-intercom.19`, based on Element X Android 26.11.1.

        - **The server's budget for calls**, as on the desktop. Lattice Server publishes in its
          `.well-known/matrix/client` how much it can send to calls. The call reads it once.
        - **Who is in a space's voice channels:** the people of each channel under its name, with who
          speaks, who shares their screen and who is muted. Joined from the space's screen too.
        - The attachment tray's tests run on a phone of the test bench.
    """.trimIndent(),
)

/** A made-up picture, drawn rather than loaded: a member list with names in the colours of their roles. */
fun aWhatsNewPicture() = WhatsNewPicture(alt = "The member list: Admin, Moderator and People, each name in its role's colour", painter = PreviewPicturePainter)

private object PreviewPicturePainter : Painter() {
    override val intrinsicSize = Size(562f, 360f)

    private val background = Color(0xFF101013)
    private val panel = Color(0xFF151518)
    private val line = Color(0xFF27272D)
    private val muted = Color(0xFF8D8D97)
    private val roles = listOf(Color(0xFFE5484D), Color(0xFF30A46C), Color(0xFF30A46C), Color(0xFF6875F5), Color(0xFFF0F0F3))

    override fun DrawScope.onDraw() {
        val unit = size.width / intrinsicSize.width
        drawRect(background)
        drawRoundRect(panel, topLeft = Offset(24f * unit, 24f * unit), size = Size(514f * unit, 312f * unit), cornerRadius = CornerRadius(16f * unit))
        // A title, then groups of people: a heading of each role, and rows of an avatar and a name.
        drawRoundRect(Color(0xFFF0F0F3), topLeft = Offset(48f * unit, 48f * unit), size = Size(120f * unit, 14f * unit), cornerRadius = CornerRadius(7f * unit))
        var y = 88f
        roles.forEachIndexed { index, colour ->
            if (index == 0 || index == 1 || index == 3) {
                drawRoundRect(muted, topLeft = Offset(48f * unit, y * unit), size = Size(80f * unit, 8f * unit), cornerRadius = CornerRadius(4f * unit))
                y += 20f
            }
            drawCircle(colour.copy(alpha = 0.35f), radius = 13f * unit, center = Offset(61f * unit, (y + 13f) * unit))
            val width = 140f + 24f * index
            drawRoundRect(colour, topLeft = Offset(86f * unit, (y + 8f) * unit), size = Size(width * unit, 10f * unit), cornerRadius = CornerRadius(5f * unit))
            drawRect(line, topLeft = Offset(86f * unit, (y + 33f) * unit), size = Size(428f * unit, 1f * unit))
            y += 38f
        }
    }
}
