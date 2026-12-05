/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import android.content.pm.PackageInstaller
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import app.cash.turbine.Event
import app.cash.turbine.ReceiveTurbine
import com.google.common.truth.Truth.assertThat
import io.element.android.features.intercomupdate.impl.FakeApkInstaller
import io.element.android.features.intercomupdate.impl.FakeDeviceInfo
import io.element.android.features.intercomupdate.impl.FakeInterComUpdater
import io.element.android.features.intercomupdate.impl.InMemoryInterComUpdateStore
import io.element.android.features.intercomupdate.impl.data.UpdateSettings
import io.element.android.features.intercomupdate.impl.data.WhatsNewPictureSource
import io.element.android.features.intercomupdate.impl.install.InstallHint
import io.element.android.features.intercomupdate.impl.logic.NotesSpan
import io.element.android.features.intercomupdate.impl.logic.ReleaseDates
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import io.element.android.features.intercomupdate.impl.logic.UpdateError
import io.element.android.features.intercomupdate.impl.logic.UpdateState
import io.element.android.features.intercomupdate.impl.logic.WhatsNew
import io.element.android.features.intercomupdate.impl.prompt.InterComUpdatePromptState.Mode
import io.element.android.features.intercomupdate.impl.ui.anUpdateCandidate
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InterComUpdatePromptPresenterTest {
    private val store = InMemoryInterComUpdateStore(initialSettings = UpdateSettings(autoInstall = false))
    private val notes = listOf(
        ReleaseNote("26.11.1-intercom.5", 2_026_110_125, "- five"),
        ReleaseNote("26.11.1-intercom.4", 2_026_110_124, "- four"),
    )

    /** The picture the app was built with: that of 26.11.1-intercom.5, the version that runs in these tests. */
    private val bundledPicture = WhatsNewPicture(alt = "The member list with roles", painter = ColorPainter(Color.Red))
    private val pictureRequests = mutableListOf<String>()
    private val pictureSource = WhatsNewPictureSource { versionName ->
        pictureRequests += versionName
        bundledPicture.takeIf { versionName == "26.11.1-intercom.5" }
    }

    private fun TestScope.createInterComUpdatePromptPresenter(
        updater: FakeInterComUpdater,
        manufacturer: String = "Google",
    ) = InterComUpdatePromptPresenter(
        updater = updater,
        store = store,
        installer = FakeApkInstaller(),
        networkMeter = { false },
        clock = FakeSystemClock(),
        deviceInfo = FakeDeviceInfo(manufacturer = manufacturer),
        pictureSource = pictureSource,
        appCoroutineScope = backgroundScope,
    )

    private suspend fun ReceiveTurbine<InterComUpdatePromptState>.awaitMode(predicate: (Mode) -> Boolean): InterComUpdatePromptState {
        while (true) {
            val item = awaitItem()
            if (predicate(item.mode)) return item
        }
    }

    @Test
    fun `an update on offer comes with what is new in it and in the releases it skips`() = runTest {
        val updater = FakeInterComUpdater(UpdateState.Available(anUpdateCandidate(notesHistory = notes)))
        createInterComUpdatePromptPresenter(updater).test {
            val offer = awaitMode { it is Mode.Offer }.mode as Mode.Offer
            assertThat(offer.notes).containsExactlyElementsIn(notes).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `what's new is shown after an update until it is closed, and not with the setting off`() = runTest {
        store.whatsNew.value = WhatsNew("26.11.1-intercom.5", 2_026_110_125, notes)
        val updater = FakeInterComUpdater(UpdateState.UpToDate)
        createInterComUpdatePromptPresenter(updater).test {
            val state = awaitMode { it is Mode.WhatsNew }
            assertThat((state.mode as Mode.WhatsNew).content.versionName).isEqualTo("26.11.1-intercom.5")
            state.eventSink(InterComUpdatePromptEvent.DismissWhatsNew)
            runCurrent()
            assertThat(updater.calls).containsExactly("dismissWhatsNew")
            store.setSettings { it.copy(showWhatsNew = false) }
            awaitMode { it == Mode.Hidden }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `what's new after an update shows the installed release with its picture and day, and the skipped ones as rows`() = runTest {
        val newest = ReleaseNote(
            versionName = "26.11.1-intercom.5",
            versionCode = 2_026_110_125,
            notes = """
                ### Highlights
                - Fixed · **A gap under the composer.** It no longer jumps.
                - New · **Roles with colours.** Names take the colour of a role.
            """.trimIndent(),
            publishedAt = "2026-12-05T12:00:00Z",
            releaseUrl = "https://github.com/c4g7-dev/InterCom/releases/tag/android-v26.11.1-intercom.5",
        )
        val skipped = ReleaseNote("26.11.1-intercom.4", 2_026_110_124, "- **Deafen** in calls. Nobody is heard.")
        store.whatsNew.value = WhatsNew("26.11.1-intercom.5", 2_026_110_125, listOf(newest, skipped))
        val updater = FakeInterComUpdater(UpdateState.UpToDate)
        createInterComUpdatePromptPresenter(updater).test {
            val state = awaitMode { it is Mode.WhatsNew }
            val content = (state.mode as Mode.WhatsNew).content
            assertThat(content.versionName).isEqualTo("26.11.1-intercom.5")
            assertThat(content.date).isEqualTo(ReleaseDates.format("2026-12-05T12:00:00Z"))
            assertThat(content.picture).isEqualTo(bundledPicture)
            assertThat(content.releaseUrl).isEqualTo(newest.releaseUrl)
            // New before Fixed, whatever the order of the notes.
            assertThat(content.sections.map { it.category }).containsExactly(WhatsNewCategory.New, WhatsNewCategory.Fixed).inOrder()
            assertThat(content.sections.first().items).containsExactly(
                WhatsNewItem("Roles with colours", persistentListOf(NotesSpan("Names take the colour of a role."))),
            )
            // The release it skipped: a row, closed, with the lead and first sentence of each bullet of its notes.
            val row = content.earlier.single()
            assertThat(row.versionName).isEqualTo("26.11.1-intercom.4")
            assertThat(row.isExpanded).isFalse()
            assertThat(row.sections.single().category).isEqualTo(WhatsNewCategory.Changes)
            assertThat(row.sections.single().items).containsExactly(WhatsNewItem("Deafen", persistentListOf(NotesSpan("In calls."))))

            state.eventSink(InterComUpdatePromptEvent.ToggleEarlier("26.11.1-intercom.4"))
            val opened = awaitMode { (it as? Mode.WhatsNew)?.content?.earlier?.single()?.isExpanded == true }
            opened.eventSink(InterComUpdatePromptEvent.ToggleEarlier("26.11.1-intercom.4"))
            awaitMode { (it as? Mode.WhatsNew)?.content?.earlier?.single()?.isExpanded == false }
            assertThat(updater.calls).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `what's new waits for the picture, and shows the band where there is none`() = runTest {
        store.whatsNew.value = WhatsNew("26.11.1-intercom.6", 2_026_110_126, listOf(ReleaseNote("26.11.1-intercom.6", 2_026_110_126, "- six")))
        createInterComUpdatePromptPresenter(FakeInterComUpdater(UpdateState.UpToDate)).test {
            val content = (awaitMode { it is Mode.WhatsNew }.mode as Mode.WhatsNew).content
            assertThat(content.picture).isNull()
            assertThat(content.date).isNull()
            // Without a page of its own, the release's tag.
            assertThat(content.releaseUrl).isEqualTo("https://github.com/c4g7-dev/InterCom/releases/tag/android-v26.11.1-intercom.6")
            assertThat(pictureRequests).containsExactly("26.11.1-intercom.6")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `what's new of an offer opens over the offer, without a picture, and closing it brings the offer back`() = runTest {
        store.whatsNew.value = WhatsNew("26.11.1-intercom.5", 2_026_110_125, notes)
        val skipped = notes.map { it.copy(versionName = it.versionName.replace("intercom.", "intercom.1"), versionCode = it.versionCode + 10) }
        val updater = FakeInterComUpdater(
            UpdateState.Available(anUpdateCandidate(versionName = "26.11.1-intercom.15", versionCode = 2_026_110_135, notesHistory = skipped))
        )
        createInterComUpdatePromptPresenter(updater).test {
            val offer = awaitMode { it is Mode.Offer }
            offer.eventSink(InterComUpdatePromptEvent.ShowWhatsNew)
            val shown = awaitMode { it is Mode.WhatsNew }
            val content = (shown.mode as Mode.WhatsNew).content
            assertThat(content.versionName).isEqualTo("26.11.1-intercom.15")
            assertThat(content.earlier.map { it.versionName }).containsExactly("26.11.1-intercom.14")
            // Not installed yet: the app has no picture of it.
            assertThat(content.picture).isNull()
            shown.eventSink(InterComUpdatePromptEvent.DismissWhatsNew)
            awaitMode { it is Mode.Offer }
            runCurrent()
            // What was new after the last update is kept for later.
            assertThat(updater.calls).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the offer's summary is the first highlights of the newest release where it has them`() {
        val newest = ReleaseNote(
            "26.11.1-intercom.20",
            2_026_110_140,
            """
            ### Highlights
            - New · **Roles with colours.** Names take the colour of a member's highest role.
            - Fixed · **Only a title!**
            ### Details
            - **Roles.** The long notes.
            """.trimIndent(),
        )
        assertThat(whatsNewSummary(listOf(newest))).containsExactly(
            "Roles with colours. Names take the colour of a member's highest role.",
            // A title alone, as it is.
            "Only a title!",
        ).inOrder()
    }

    @Test
    fun `an update on offer comes before what's new`() = runTest {
        store.whatsNew.value = WhatsNew("26.11.1-intercom.5", 2_026_110_125, notes)
        val updater = FakeInterComUpdater(UpdateState.Available(anUpdateCandidate(versionName = "26.11.1-intercom.6", versionCode = 2_026_110_126)))
        createInterComUpdatePromptPresenter(updater).test {
            awaitMode { it is Mode.Offer }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `on a Samsung phone an installation that Android refused is brought up with the Auto Blocker hint`() = runTest {
        val failed = UpdateState.Failed(UpdateError.Install(PackageInstaller.STATUS_FAILURE_BLOCKED, null), anUpdateCandidate())
        val updater = FakeInterComUpdater(failed)
        createInterComUpdatePromptPresenter(updater, manufacturer = "samsung").test {
            val state = awaitMode { it is Mode.Failed }
            assertThat((state.mode as Mode.Failed).hint).isEqualTo(InstallHint.SamsungAutoBlocker)
            // Closed, it is not brought up again.
            state.eventSink(InterComUpdatePromptEvent.Hide)
            awaitMode { it == Mode.Hidden }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `on another phone a refused automatic installation stays out of the way`() = runTest {
        val failed = UpdateState.Failed(UpdateError.Install(PackageInstaller.STATUS_FAILURE_BLOCKED, null), anUpdateCandidate())
        createInterComUpdatePromptPresenter(FakeInterComUpdater(failed)).test {
            assertThat(awaitItem().mode).isEqualTo(Mode.Hidden)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the offer's summary is the first three points of the newest release, without their markup`() {
        val newest = ReleaseNote(
            "26.11.1-intercom.6",
            2_026_110_126,
            """
            `android-v26.11.1-intercom.6`, based on Element X.

            - **One.** The first, with a [link](https://example.org).
              - a point below it
            - Two
            - Three
            - Four
            """.trimIndent(),
        )
        assertThat(whatsNewSummary(listOf(newest) + notes)).containsExactly("One. The first, with a link.", "Two", "Three").inOrder()
        // Notes without a list: their first paragraphs. No notes: nothing.
        assertThat(whatsNewSummary(listOf(ReleaseNote("x", 1, "Only a sentence.")))).containsExactly("Only a sentence.")
        assertThat(whatsNewSummary(emptyList())).isEmpty()
    }

    @Test
    fun `closing the dialog while the update downloads neither stops it nor asks for anything else`() = runTest {
        val candidate = anUpdateCandidate()
        val updater = FakeInterComUpdater(UpdateState.Available(candidate))
        createInterComUpdatePromptPresenter(updater).test {
            val offer = awaitMode { it is Mode.Offer }
            offer.eventSink(InterComUpdatePromptEvent.UpdateNow)
            updater.state.value = UpdateState.Downloading(candidate, 0.4f)
            val progress = awaitMode { it is Mode.Progress }
            progress.eventSink(InterComUpdatePromptEvent.Hide)
            awaitMode { it == Mode.Hidden }
            // The updater goes on by itself; the dialog stays away, and nothing was asked of the updater but the update.
            updater.state.value = UpdateState.Verifying(candidate)
            updater.state.value = UpdateState.Installing(candidate)
            runCurrent()
            val modes = cancelAndConsumeRemainingEvents().filterIsInstance<Event.Item<InterComUpdatePromptState>>().map { it.value.mode }
            assertThat(modes.all { it == Mode.Hidden }).isTrue()
            assertThat(updater.calls).containsExactly("requestUpdate")
        }
    }

    @Test
    fun `the offer stays while the app looks for releases again`() = runTest {
        val candidate = anUpdateCandidate()
        val updater = FakeInterComUpdater(UpdateState.Available(candidate))
        createInterComUpdatePromptPresenter(updater).test {
            awaitMode { it is Mode.Offer }
            updater.state.value = UpdateState.Checking(candidate)
            runCurrent()
            val modes = cancelAndConsumeRemainingEvents().filterIsInstance<Event.Item<InterComUpdatePromptState>>().map { it.value.mode }
            assertThat(modes.all { it is Mode.Offer }).isTrue()
        }
    }

    @Test
    fun `back in the app ten seconds after Android asked to confirm, the update counts as not installed`() = runTest {
        val updater = FakeInterComUpdater(UpdateState.AwaitingConfirmation(anUpdateCandidate()))
        createInterComUpdatePromptPresenter(updater, manufacturer = "samsung").test {
            val state = awaitItem()
            state.eventSink(InterComUpdatePromptEvent.Resumed)
            advanceTimeBy(9_000)
            assertThat(updater.calls).isEmpty()
            advanceTimeBy(2_000)
            val failed = awaitMode { it is Mode.Failed }.mode as Mode.Failed
            assertThat(updater.calls).containsExactly("onConfirmationAbandoned")
            assertThat(failed.error).isEqualTo(UpdateError.NotConfirmed)
            assertThat(failed.hint).isEqualTo(InstallHint.SamsungAutoBlocker)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
