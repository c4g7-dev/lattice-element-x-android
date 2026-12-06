/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl

import android.content.Intent
import android.content.pm.PackageInstaller
import com.google.common.truth.Truth.assertThat
import io.element.android.features.intercomupdate.impl.data.UpdateSettings
import io.element.android.features.intercomupdate.impl.logic.A_SHA256
import io.element.android.features.intercomupdate.impl.logic.ApkInfo
import io.element.android.features.intercomupdate.impl.logic.ApkRejection
import io.element.android.features.intercomupdate.impl.logic.FeedAnswer
import io.element.android.features.intercomupdate.impl.logic.FeedMemory
import io.element.android.features.intercomupdate.impl.logic.PACKAGE
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import io.element.android.features.intercomupdate.impl.logic.ReleaseSelector
import io.element.android.features.intercomupdate.impl.logic.UpdateError
import io.element.android.features.intercomupdate.impl.logic.UpdateState
import io.element.android.features.intercomupdate.impl.logic.aRelease
import io.element.android.features.intercomupdate.impl.logic.anAndroidRelease
import io.element.android.features.intercomupdate.impl.ui.anUpdateCandidate
import io.element.android.libraries.core.meta.BuildType
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultInterComUpdaterTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    // Most tests are about one step at a time: nothing installs itself unless a test turns that on.
    private val store = InMemoryInterComUpdateStore(initialSettings = UpdateSettings(autoInstall = false))
    private var isInCall = false
    private val source = FakeReleaseSource(
        releases = listOf(
            aRelease("v1.12.35-intercom.5"),
            anAndroidRelease(NEW),
            anAndroidRelease("26.11.1-intercom.3"),
        ),
        texts = mutableMapOf(MANIFEST_URL to manifestJson()),
        // Its SHA-256 is A_SHA256.
        apkContent = "abc".toByteArray(),
    )
    private val reader = FakeApkInfoReader(
        installed = ApkInfo(PACKAGE, 2_026_110_123, setOf("release-key")),
        archive = ApkInfo(PACKAGE, 2_026_110_124, setOf("release-key")),
    )
    private val installer = FakeApkInstaller()
    private val notifier = FakeUpdateNotifier()
    private val scheduler = FakeUpdateScheduler()
    private val clock = FakeSystemClock(epochMillisResult = 10_000_000)
    private lateinit var files: FakeUpdateFiles

    private fun TestScope.createUpdater(
        buildType: BuildType = BuildType.RELEASE,
        versionName: String = "26.11.1-intercom.3",
    ): DefaultInterComUpdater {
        files = FakeUpdateFiles(temporaryFolder.root)
        return DefaultInterComUpdater(
            buildMeta = aBuildMeta(buildType = buildType, applicationId = PACKAGE, versionName = versionName, versionCode = 2_026_110_123),
            store = store,
            releaseSource = source,
            apkInfoReader = reader,
            installer = installer,
            files = files,
            notifier = notifier,
            scheduler = scheduler,
            callMonitor = { isInCall },
            deviceInfo = FakeDeviceInfo(),
            clock = clock,
            dispatchers = testCoroutineDispatchers(),
            coroutineScope = backgroundScope,
        )
    }

    @Test
    fun `an automatic check finds the release, remembers it and announces it once`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Background)
        val state = updater.state.value as UpdateState.Available
        assertThat(state.candidate.versionName).isEqualTo(NEW)
        assertThat(state.candidate.versionCode).isEqualTo(2_026_110_124L)
        assertThat(state.candidate.sha256).isEqualTo(A_SHA256)
        assertThat(store.candidate).isEqualTo(state.candidate)
        assertThat(store.lastCheck).isEqualTo(10_000_000)
        assertThat(notifier.events).containsExactly("available $NEW")
        updater.check(CheckTrigger.Background)
        assertThat(updater.state.value).isEqualTo(state)
        assertThat(notifier.events).hasSize(1)
    }

    @Test
    fun `a check with the app on screen shows no notification`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
        updater.check(CheckTrigger.AppOpen)
        assertThat(notifier.events).isEmpty()
    }

    @Test
    fun `opening the app checks, and not again within half an hour`() = runTest {
        val updater = createUpdater()
        updater.onAppOpened()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
        assertThat(store.lastCheckAttempt).isEqualTo(10_000_000)
        source.releases = emptyList()
        clock.epochMillisResult += 29 * 60_000
        updater.onAppOpened()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
        clock.epochMillisResult += 60_000
        updater.onAppOpened()
        assertThat(updater.state.value).isEqualTo(UpdateState.UpToDate)
    }

    @Test
    fun `a check that failed counts for the half hour too, and opening the app does not check with the checks off`() = runTest {
        val updater = createUpdater()
        source.failure = IOException("offline")
        updater.onAppOpened()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Failed::class.java)
        source.failure = null
        clock.epochMillisResult += 60_000
        updater.onAppOpened()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Failed::class.java)

        store.settings.value = UpdateSettings(checkAutomatically = false)
        clock.epochMillisResult += 3_600_000
        updater.onAppOpened()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Failed::class.java)
    }

    @Test
    fun `with automatic installation a found release is downloaded at once, without a notification`() = runTest {
        store.settings.value = UpdateSettings(autoInstall = true)
        val updater = createUpdater()
        updater.check(CheckTrigger.Background)
        assertThat(scheduler.events).containsExactly("update auto")
        assertThat(notifier.events).isEmpty()
    }

    @Test
    fun `without the permission to install, a found release is offered instead, until the permission is there`() = runTest {
        store.settings.value = UpdateSettings(autoInstall = true)
        installer.isAllowed = false
        val updater = createUpdater()
        updater.check(CheckTrigger.Background)
        assertThat(scheduler.events).isEmpty()
        assertThat(notifier.events).containsExactly("available $NEW")
        installer.isAllowed = true
        updater.onAppOpened()
        assertThat(scheduler.events).containsExactly("update auto")
    }

    @Test
    fun `turning automatic installation on installs the release on offer`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        assertThat(scheduler.events).isEmpty()
        store.setSettings { it.copy(autoInstall = true) }
        updater.onSettingsChanged()
        assertThat(scheduler.events).containsExactly("periodic metered=false", "update auto").inOrder()
    }

    @Test
    fun `an automatic update waits for a call to end, one that was asked for does not`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        isInCall = true
        assertThat(updater.downloadAndInstall(userInitiated = false)).isEqualTo(UpdateRun.Postponed)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
        assertThat(source.downloads).isEqualTo(0)
        isInCall = false
        assertThat(updater.downloadAndInstall(userInitiated = false)).isEqualTo(UpdateRun.Done)
        assertThat(installer.installed).hasSize(1)
        updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED, null, null)
        isInCall = true
        assertThat(updater.downloadAndInstall(userInitiated = true)).isEqualTo(UpdateRun.Done)
        assertThat(installer.installed).hasSize(2)
    }

    @Test
    fun `a call that starts during the download postpones the installation and keeps the download`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        source.onDownload = { isInCall = true }
        assertThat(updater.downloadAndInstall(userInitiated = false)).isEqualTo(UpdateRun.Postponed)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
        assertThat(installer.installed).isEmpty()
        isInCall = false
        assertThat(updater.downloadAndInstall(userInitiated = false)).isEqualTo(UpdateRun.Done)
        assertThat(source.downloads).isEqualTo(1)
        assertThat(installer.installed).hasSize(1)
    }

    @Test
    fun `an automatic installation that failed is not tried again unasked, but a broken connection is`() = runTest {
        store.settings.value = UpdateSettings(autoInstall = true)
        val updater = createUpdater()
        updater.check(CheckTrigger.AppOpen)
        source.failure = IOException("connection reset")
        updater.downloadAndInstall(userInitiated = false)
        assertThat(store.autoInstallFailed).isEqualTo(0)
        source.failure = null
        reader.archive = ApkInfo(PACKAGE, 2_026_110_124, setOf("another-key"))
        updater.downloadAndInstall(userInitiated = false)
        assertThat(store.autoInstallFailed).isEqualTo(2_026_110_124L)
        scheduler.events.clear()
        updater.check(CheckTrigger.Background)
        assertThat(scheduler.events).isEmpty()
        assertThat(notifier.events).contains("available $NEW")
    }

    @Test
    fun `later snoozes the release on offer for a day`() = runTest {
        val updater = createUpdater()
        updater.snooze()
        assertThat(store.snooze.value.versionCode).isEqualTo(0)
        updater.check(CheckTrigger.AppOpen)
        updater.snooze()
        assertThat(store.snooze.value.versionCode).isEqualTo(2_026_110_124L)
        assertThat(store.snooze.value.untilMillis).isEqualTo(10_000_000 + 24 * 3_600_000L)
        // The release stays known: the settings keep their dot.
        assertThat(updater.state.value.candidate).isNotNull()
    }

    @Test
    fun `asking for the update schedules it on any connection, unless one is under way`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.requestUpdate()
        runCurrent()
        assertThat(scheduler.events).containsExactly("update asked")
        updater.downloadAndInstall(userInitiated = true)
        updater.requestUpdate()
        runCurrent()
        assertThat(scheduler.events).hasSize(1)
    }

    @Test
    fun `the running version being the newest is up to date`() = runTest {
        reader.installed = ApkInfo(PACKAGE, 2_026_110_124, setOf("release-key"))
        store.candidate = anUpdateCandidate()
        val updater = createUpdater()
        updater.check(CheckTrigger.Background)
        assertThat(updater.state.value).isEqualTo(UpdateState.UpToDate)
        assertThat(store.candidate).isNull()
        assertThat(notifier.events).isEmpty()
    }

    @Test
    fun `a pre-release is offered only when the setting asks for it`() = runTest {
        source.releases = listOf(anAndroidRelease(NEW, prerelease = true))
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        assertThat(updater.state.value).isEqualTo(UpdateState.UpToDate)
        store.setSettings { it.copy(includePrereleases = true) }
        updater.check(CheckTrigger.Manual)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
    }

    @Test
    fun `a check without a network fails, and keeps a release that was found before`() = runTest {
        val updater = createUpdater()
        source.failure = IOException("offline")
        updater.check(CheckTrigger.Manual)
        assertThat(updater.state.value).isEqualTo(UpdateState.Failed(UpdateError.Network("offline")))
        source.failure = null
        updater.check(CheckTrigger.Manual)
        val available = updater.state.value
        source.failure = IOException("offline")
        updater.check(CheckTrigger.Manual)
        assertThat(updater.state.value).isEqualTo(available)
    }

    @Test
    fun `a manifest that contradicts the release is not offered`() = runTest {
        source.texts[MANIFEST_URL] = manifestJson(packageName = "io.element.android.x")
        val updater = createUpdater()
        updater.check(CheckTrigger.Background)
        assertThat((updater.state.value as UpdateState.Failed).error).isInstanceOf(UpdateError.BadRelease::class.java)
        source.texts[MANIFEST_URL] = "not json"
        updater.check(CheckTrigger.Background)
        assertThat((updater.state.value as UpdateState.Failed).error).isInstanceOf(UpdateError.BadRelease::class.java)
        assertThat(store.candidate).isNull()
        assertThat(notifier.events).isEmpty()
    }

    @Test
    fun `the update is downloaded, verified and handed to the installer`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Installing::class.java)
        val (apk, candidate) = installer.installed.single()
        assertThat(apk.readText()).isEqualTo("abc")
        assertThat(candidate.versionName).isEqualTo(NEW)
        assertThat(source.downloads).isEqualTo(1)

        // Android asks, the user says no: the release stays on offer, and the file is not downloaded again.
        updater.onInstallStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null, null)
        assertThat(updater.state.value).isInstanceOf(UpdateState.AwaitingConfirmation::class.java)
        updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED, "INSTALL_FAILED_ABORTED: User rejected permissions", null)
        val failed = updater.state.value as UpdateState.Failed
        assertThat(failed.error).isEqualTo(UpdateError.Install(PackageInstaller.STATUS_FAILURE_ABORTED, "INSTALL_FAILED_ABORTED: User rejected permissions"))
        assertThat(failed.candidate).isEqualTo(candidate)
        assertThat(notifier.events).isEmpty()
        updater.downloadAndInstall(userInitiated = true)
        assertThat(source.downloads).isEqualTo(1)
        assertThat(installer.installed).hasSize(2)
    }

    @Test
    fun `an update started from the notification in a new process takes the release from the store`() = runTest {
        store.candidate = anUpdateCandidate(versionName = NEW, versionCode = 2_026_110_124).copy(sha256 = A_SHA256)
        val updater = createUpdater()
        updater.downloadAndInstall(userInitiated = true)
        assertThat(installer.installed).hasSize(1)
    }

    @Test
    fun `a download with another checksum is deleted and not installed`() = runTest {
        source.apkContent = "something else".toByteArray()
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        val failed = updater.state.value as UpdateState.Failed
        assertThat(failed.error).isEqualTo(UpdateError.ChecksumMismatch)
        assertThat(failed.candidate).isNotNull()
        assertThat(installer.installed).isEmpty()
        assertThat(temporaryFolder.root.listFiles()).isEmpty()
        assertThat(notifier.events).containsExactly("failed")
    }

    @Test
    fun `an APK signed with another key is deleted and not installed`() = runTest {
        reader.archive = ApkInfo(PACKAGE, 2_026_110_124, setOf("another-key"))
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.BadApk(ApkRejection.SignatureMismatch))
        assertThat(installer.installed).isEmpty()
        assertThat(temporaryFolder.root.listFiles()).isEmpty()
    }

    @Test
    fun `an APK that Android cannot read, or of another version, is not installed`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        reader.archive = null
        updater.downloadAndInstall(userInitiated = true)
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.BadApk(ApkRejection.Unreadable))
        reader.archive = ApkInfo(PACKAGE, 2_026_110_129, setOf("release-key"))
        updater.downloadAndInstall(userInitiated = true)
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.BadApk(ApkRejection.WrongVersion))
        assertThat(installer.installed).isEmpty()
    }

    @Test
    fun `nothing is downloaded without the permission to install, or without the space`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        installer.isAllowed = false
        updater.downloadAndInstall(userInitiated = true)
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.InstallNotAllowed)
        installer.isAllowed = true
        files.freeBytes = 5
        updater.downloadAndInstall(userInitiated = true)
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.NoSpace)
        assertThat(source.downloads).isEqualTo(0)
        assertThat(installer.installed).isEmpty()
    }

    @Test
    fun `a download that breaks off fails with the release kept`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        source.failure = IOException("connection reset")
        updater.downloadAndInstall(userInitiated = true)
        val failed = updater.state.value as UpdateState.Failed
        assertThat(failed.error).isEqualTo(UpdateError.Network("connection reset"))
        assertThat(failed.candidate).isNotNull()
    }

    @Test
    fun `the installer's refusal is kept with its status and message`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_STORAGE, "INSTALL_FAILED_INSUFFICIENT_STORAGE", null)
        val failed = updater.state.value as UpdateState.Failed
        assertThat(failed.error).isEqualTo(UpdateError.Install(PackageInstaller.STATUS_FAILURE_STORAGE, "INSTALL_FAILED_INSUFFICIENT_STORAGE"))
        assertThat(notifier.events).containsExactly("failed")
    }

    @Test
    fun `the start offers a remembered release again and schedules the checks`() = runTest {
        val candidate = anUpdateCandidate(versionName = NEW, versionCode = 2_026_110_124)
        store.candidate = candidate
        val updater = createUpdater()
        updater.start()
        assertThat(updater.state.value).isEqualTo(UpdateState.Available(candidate))
        assertThat(scheduler.events).containsExactly("periodic metered=false")
    }

    @Test
    fun `the start forgets a release that is installed by now`() = runTest {
        store.candidate = anUpdateCandidate(versionName = "26.11.1-intercom.3", versionCode = 2_026_110_123)
        File(temporaryFolder.root, "old.apk").writeText("old")
        val updater = createUpdater()
        updater.start()
        assertThat(updater.state.value).isEqualTo(UpdateState.Idle)
        assertThat(store.candidate).isNull()
        assertThat(temporaryFolder.root.listFiles()).isEmpty()
        assertThat(scheduler.events).containsExactly("periodic metered=false")
    }

    @Test
    fun `with the automatic checks off nothing is scheduled but the cancellation`() = runTest {
        store.settings.value = UpdateSettings(checkAutomatically = false)
        val updater = createUpdater()
        updater.start()
        updater.onAppOpened()
        assertThat(scheduler.events).containsExactly("no periodic")
    }

    @Test
    fun `the new version says so after it replaced the old one`() = runTest {
        store.candidate = anUpdateCandidate()
        val updater = createUpdater()
        updater.onAppReplaced()
        runCurrent()
        assertThat(store.candidate).isNull()
        assertThat(notifier.events).containsExactly("updated 26.11.1-intercom.3")
    }

    @Test
    fun `a debug build does not look for updates`() = runTest {
        val updater = createUpdater(buildType = BuildType.DEBUG)
        updater.start()
        updater.onAppOpened()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        updater.requestUpdate()
        runCurrent()
        assertThat(updater.isSupported).isFalse()
        assertThat(updater.state.value).isEqualTo(UpdateState.Idle)
        assertThat(scheduler.events).isEmpty()
        assertThat(source.downloads).isEqualTo(0)
    }

    @Test
    fun `the feed is asked first, and the API only when its Android releases changed`() = runTest {
        source.feedAnswer = FeedAnswer.Changed("etag-1", "26.11.1-intercom.4@t1", 2_026_110_124)
        val updater = createUpdater()
        updater.onAppOpened()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
        assertThat(source.releaseRequests).isEqualTo(1)
        assertThat(store.feedMemory).isEqualTo(FeedMemory("etag-1", "26.11.1-intercom.4@t1", false))

        // Within a minute nothing is asked at all.
        clock.epochMillisResult += 30_000
        updater.onAppOpened()
        assertThat(source.feedRequests).isEqualTo(1)

        // Later the feed is asked with the ETag, and unchanged it costs the API nothing, however often.
        source.feedAnswer = FeedAnswer.NotModified
        repeat(20) {
            clock.epochMillisResult += 5 * 60_000
            updater.onAppOpened()
        }
        assertThat(source.feedRequests).isEqualTo(21)
        assertThat(source.feedEtags.last()).isEqualTo("etag-1")
        assertThat(source.releaseRequests).isEqualTo(1)

        // A desktop release changes the feed's ETag but not its Android releases: still nothing for the API.
        source.feedAnswer = FeedAnswer.Changed("etag-2", "26.11.1-intercom.4@t1", 2_026_110_124)
        clock.epochMillisResult += 5 * 60_000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(1)
        assertThat(store.feedMemory.etag).isEqualTo("etag-2")

        // A new Android release does.
        source.feedAnswer = FeedAnswer.Changed("etag-3", "26.11.1-intercom.5@t2,26.11.1-intercom.4@t1", 2_026_110_125)
        clock.epochMillisResult += 5 * 60_000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(2)
        assertThat(store.feedMemory.fingerprint).startsWith("26.11.1-intercom.5")
    }

    @Test
    fun `an unchanged feed still asks the API every six hours`() = runTest {
        source.feedAnswer = FeedAnswer.Changed("etag-1", "26.11.1-intercom.4@t1", 2_026_110_124)
        val updater = createUpdater()
        updater.onAppOpened()
        source.feedAnswer = FeedAnswer.NotModified
        clock.epochMillisResult += 6 * 3_600_000 - 1000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(1)
        clock.epochMillisResult += 61_000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(2)
    }

    @Test
    fun `a release in the feed that the API does not have yet is asked for once more, and then let be`() = runTest {
        source.releases = listOf(anAndroidRelease("26.11.1-intercom.3"))
        source.feedAnswer = FeedAnswer.Changed("etag-1", "26.11.1-intercom.4@t1", 2_026_110_124)
        val updater = createUpdater()
        updater.onAppOpened()
        assertThat(updater.state.value).isEqualTo(UpdateState.UpToDate)
        assertThat(store.feedMemory.retryPending).isTrue()

        source.feedAnswer = FeedAnswer.NotModified
        clock.epochMillisResult += 61_000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(1)
        clock.epochMillisResult += 61_000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(2)
        assertThat(store.feedMemory.retryPending).isFalse()
        repeat(5) {
            clock.epochMillisResult += 5 * 60_000
            updater.onAppOpened()
        }
        assertThat(source.releaseRequests).isEqualTo(2)
    }

    @Test
    fun `a failed request leaves the feed to be dealt with again`() = runTest {
        source.feedAnswer = FeedAnswer.Changed("etag-1", "26.11.1-intercom.4@t1", 2_026_110_124)
        source.failure = IOException("HTTP 403")
        val updater = createUpdater()
        updater.onAppOpened()
        assertThat(store.feedMemory).isEqualTo(FeedMemory())
        source.failure = null
        clock.epochMillisResult += 5 * 60_000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(1)
        clock.epochMillisResult += 10 * 60_000
        updater.onAppOpened()
        assertThat(source.releaseRequests).isEqualTo(2)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)
    }

    @Test
    fun `a found release carries the notes of the releases it skips`() = runTest {
        reader.installed = ApkInfo(PACKAGE, 2_026_110_122, setOf("release-key"))
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        val candidate = updater.state.value.candidate!!
        assertThat(candidate.notesHistory.map { it.versionName }).containsExactly(NEW, "26.11.1-intercom.3").inOrder()
        assertThat(candidate.notes).isEqualTo("Notes")
    }

    @Test
    fun `after an update the notes of the installed release are kept to be shown once`() = runTest {
        // The release that was on offer now runs.
        reader.installed = ApkInfo(PACKAGE, 2_026_110_124, setOf("release-key"))
        store.lastRunVersionCode = 2_026_110_123
        store.candidate = anUpdateCandidate(
            versionName = NEW,
            versionCode = 2_026_110_124,
            notesHistory = listOf(ReleaseNote(NEW, 2_026_110_124, "four"), ReleaseNote("26.11.1-intercom.2", 2_026_110_122, "two")),
        )
        val updater = createUpdater()
        updater.onAppReplaced()
        runCurrent()
        updater.start()
        val whatsNew = store.whatsNew.value!!
        assertThat(whatsNew.versionCode).isEqualTo(2_026_110_124L)
        assertThat(whatsNew.notes).containsExactly(ReleaseNote(NEW, 2_026_110_124, "four"))
        assertThat(store.candidate).isNull()
        assertThat(store.lastRunVersionCode).isEqualTo(2_026_110_124L)

        updater.dismissWhatsNew()
        assertThat(store.whatsNew.value).isNull()
        // The next start is an ordinary one.
        updater.start()
        assertThat(store.whatsNew.value).isNull()
    }

    @Test
    fun `an update from a version that did not record what ran shows the stored release's notes`() = runTest {
        reader.installed = ApkInfo(PACKAGE, 2_026_110_124, setOf("release-key"))
        store.candidate = anUpdateCandidate(versionName = NEW, versionCode = 2_026_110_124, notes = "Plain notes")
        val updater = createUpdater()
        updater.start()
        assertThat(store.whatsNew.value!!.notes).containsExactly(ReleaseNote(NEW, 2_026_110_124, "Plain notes"))
    }

    @Test
    fun `after an update through a bridge the notes shown are the release's own, from the next check`() = runTest {
        // 26.11.1-intercom.3 took the bridge 26.11.1-intercom.4, the APK of 26.11.1-lattice.4, which now runs.
        reader.installed = ApkInfo(PACKAGE, 2_026_110_124, setOf("release-key"))
        store.lastRunVersionCode = 2_026_110_123
        store.candidate = anUpdateCandidate(
            versionName = "26.11.1-intercom.4",
            versionCode = 2_026_110_124,
            notesHistory = listOf(ReleaseNote("26.11.1-intercom.4", 2_026_110_124, "This is Lattice 26.11.1-lattice.4 under a tag …")),
        )
        source.releases = listOf(
            anAndroidRelease("26.11.1-intercom.4").copy(body = "This is Lattice 26.11.1-lattice.4 under a tag …"),
            anAndroidRelease("26.11.1-lattice.4").copy(body = "four"),
            anAndroidRelease("26.11.1-intercom.3").copy(body = "three"),
        )
        val updater = createUpdater(versionName = "26.11.1-lattice.4")
        updater.start()
        assertThat(store.whatsNew.value).isNull()
        assertThat(store.whatsNewSince).isEqualTo(2_026_110_123L)
        updater.check(CheckTrigger.Manual)
        val whatsNew = store.whatsNew.value!!
        assertThat(whatsNew.versionName).isEqualTo("26.11.1-lattice.4")
        assertThat(whatsNew.notes.map { it.versionName to it.notes }).containsExactly("26.11.1-lattice.4" to "four")
        // Neither the release nor its bridge is an update for it.
        assertThat(updater.state.value.candidate).isNull()
    }

    @Test
    fun `a first installation shows nothing, and an update installed by hand takes its notes from the next check`() = runTest {
        val updater = createUpdater()
        updater.start()
        assertThat(store.whatsNew.value).isNull()
        assertThat(store.lastRunVersionCode).isEqualTo(2_026_110_123L)

        // Installed by hand: nothing was on offer.
        reader.installed = ApkInfo(PACKAGE, 2_026_110_124, setOf("release-key"))
        updater.start()
        assertThat(store.whatsNew.value).isNull()
        assertThat(store.whatsNewSince).isEqualTo(2_026_110_123L)
        updater.check(CheckTrigger.Manual)
        assertThat(store.whatsNew.value!!.notes.map { it.versionName }).containsExactly(NEW)
        assertThat(store.whatsNewSince).isEqualTo(0)
    }

    @Test
    fun `coming back from a confirmation that was never given fails the update and keeps the release`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.onConfirmationAbandoned()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Available::class.java)

        updater.downloadAndInstall(userInitiated = true)
        updater.onInstallStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null, null)
        assertThat(updater.state.value).isInstanceOf(UpdateState.AwaitingConfirmation::class.java)
        updater.onConfirmationAbandoned()
        val failed = updater.state.value as UpdateState.Failed
        assertThat(failed.error).isEqualTo(UpdateError.NotConfirmed)
        assertThat(failed.candidate!!.versionName).isEqualTo(NEW)
        // It can be asked for again.
        updater.requestUpdate()
        runCurrent()
        assertThat(scheduler.events).contains("update asked")
    }

    @Test
    fun `the answer of a session that was abandoned for a new one does not fail the new one`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        val first = FakeApkInstaller.FIRST_SESSION
        // Android asks, the user comes back without an answer, and the update is asked for anew from a failure
        // that is not "not confirmed": that makes a second session, which abandons the first.
        updater.onInstallStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null, null, first)
        updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_STORAGE, "no space", null, first)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Failed::class.java)
        // The first session's "aborted" arrives while the second is being made, and again once it is committed.
        installer.whileInstalling = { updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED, "Session was abandoned", null, first) }
        updater.downloadAndInstall(userInitiated = true)
        assertThat(installer.installed).hasSize(2)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Installing::class.java)
        updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED, "Session was abandoned", null, first)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Installing::class.java)
        // The second session's own answer counts.
        updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED, "User rejected permissions", null, first + 1)
        val failed = updater.state.value as UpdateState.Failed
        assertThat(failed.error).isEqualTo(UpdateError.Install(PackageInstaller.STATUS_FAILURE_ABORTED, "User rejected permissions"))
    }

    @Test
    fun `Android's question about the new session counts also when it arrives before the installer has returned`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        // A first session, abandoned by the second one; its "aborted" arrives while the second is made.
        updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_STORAGE, "no space", null, FakeApkInstaller.FIRST_SESSION)
        installer.whileInstalling = {
            updater.onInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED, "Session was abandoned", null, FakeApkInstaller.FIRST_SESSION)
        }
        // The system asks about the second session at once, before install() is back.
        installer.afterCommit = { id -> updater.onInstallStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null, Intent(), id) }
        updater.downloadAndInstall(userInitiated = true)
        assertThat(installer.installed).hasSize(2)
        assertThat(updater.state.value).isInstanceOf(UpdateState.AwaitingConfirmation::class.java)
        assertThat(notifier.events.last()).isEqualTo("confirm")
    }

    @Test
    fun `asking again after a confirmation that was not given shows Android's question again, without a new session`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        val id = FakeApkInstaller.FIRST_SESSION
        updater.onInstallStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null, Intent(), id)
        assertThat(notifier.events).containsExactly("confirm")
        updater.onConfirmationAbandoned()
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.NotConfirmed)

        updater.requestUpdate()
        runCurrent()
        assertThat(updater.state.value).isInstanceOf(UpdateState.AwaitingConfirmation::class.java)
        assertThat(notifier.events).containsExactly("confirm", "confirm").inOrder()
        assertThat(installer.installed).hasSize(1)
        assertThat(scheduler.events).doesNotContain("update asked")

        // Once the system no longer has the session, asking again is a new update.
        updater.onConfirmationAbandoned()
        installer.sessions.clear()
        updater.requestUpdate()
        runCurrent()
        assertThat(scheduler.events).contains("update asked")
    }

    @Test
    fun `an update that Android is installing is not taken for one that was not confirmed`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.downloadAndInstall(userInitiated = true)
        val id = FakeApkInstaller.FIRST_SESSION
        updater.onInstallStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null, Intent(), id)
        // Confirmed: the session moves on, for longer than the dialog waits.
        installer.sessions[id] = 0.9f
        updater.onConfirmationAbandoned()
        assertThat(updater.state.value).isInstanceOf(UpdateState.AwaitingConfirmation::class.java)
        // Not confirmed: it is where the commit left it.
        installer.sessions[id] = FakeApkInstaller.COMMITTED
        updater.onConfirmationAbandoned()
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.NotConfirmed)
    }

    @Test
    fun `tapping update twice asks for one update, which is under way at once`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.requestUpdate()
        // Before the work has begun, the state already says so: to the dialog, and to the second tap.
        assertThat(updater.state.value).isEqualTo(UpdateState.Downloading((updater.state.value as UpdateState.Downloading).candidate, null))
        updater.requestUpdate()
        updater.requestUpdate()
        runCurrent()
        assertThat(scheduler.events.count { it == "update asked" }).isEqualTo(1)

        // The work that was enqueued runs it, from the state the request left.
        updater.downloadAndInstall(userInitiated = true)
        assertThat(updater.state.value).isInstanceOf(UpdateState.Installing::class.java)
        assertThat(installer.installed).hasSize(1)
    }

    @Test
    fun `an update asked for while the app looks for releases waits for the look and then runs`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        val gate = CompletableDeferred<Unit>()
        source.beforeReleases = { gate.await() }
        val check = launch { updater.check(CheckTrigger.AppOpen) }
        runCurrent()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Checking::class.java)

        val run = launch { updater.downloadAndInstall(userInitiated = true) }
        runCurrent()
        assertThat(installer.installed).isEmpty()
        gate.complete(Unit)
        check.join()
        run.join()
        assertThat(updater.state.value).isInstanceOf(UpdateState.Installing::class.java)
        assertThat(installer.installed).hasSize(1)
    }

    @Test
    fun `a requested update that cannot run leaves the release on offer`() = runTest {
        val updater = createUpdater()
        updater.check(CheckTrigger.Manual)
        updater.requestUpdate()
        runCurrent()
        installer.isAllowed = false
        updater.downloadAndInstall(userInitiated = true)
        assertThat((updater.state.value as UpdateState.Failed).error).isEqualTo(UpdateError.InstallNotAllowed)
        // And it can be asked for again.
        installer.isAllowed = true
        updater.requestUpdate()
        runCurrent()
        assertThat(scheduler.events.count { it == "update asked" }).isEqualTo(2)
    }

    private fun manifestJson(packageName: String = PACKAGE) = """
        {
          "schema": 1,
          "package": "$packageName",
          "versionCode": 2026110124,
          "versionName": "$NEW",
          "abi": "arm64-v8a",
          "minSdk": 24,
          "apk": "InterCom-Android-$NEW-arm64-v8a.apk",
          "size": 3,
          "sha256": "$A_SHA256",
          "notes": "Notes",
          "a field of a later version": true
        }
    """.trimIndent()

    private companion object {
        const val NEW = "26.11.1-intercom.4"
        val MANIFEST_URL = "${ReleaseSelector.DOWNLOAD_PREFIXES.first()}android-v$NEW/android-update.json"
    }
}
