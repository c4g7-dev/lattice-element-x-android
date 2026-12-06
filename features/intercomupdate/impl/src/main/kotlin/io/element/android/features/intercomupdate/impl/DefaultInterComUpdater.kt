/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl

import android.content.Intent
import android.content.pm.PackageInstaller
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.intercomupdate.impl.data.CallMonitor
import io.element.android.features.intercomupdate.impl.data.DeviceInfo
import io.element.android.features.intercomupdate.impl.data.InterComUpdateStore
import io.element.android.features.intercomupdate.impl.data.ReleaseSource
import io.element.android.features.intercomupdate.impl.data.UpdateFiles
import io.element.android.features.intercomupdate.impl.install.ApkInstaller
import io.element.android.features.intercomupdate.impl.install.InstallFailure
import io.element.android.features.intercomupdate.impl.logic.ApkInfoReader
import io.element.android.features.intercomupdate.impl.logic.ApkVerifier
import io.element.android.features.intercomupdate.impl.logic.FeedAnswer
import io.element.android.features.intercomupdate.impl.logic.GitHubRelease
import io.element.android.features.intercomupdate.impl.logic.InterComVersion
import io.element.android.features.intercomupdate.impl.logic.OnFound
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import io.element.android.features.intercomupdate.impl.logic.ReleaseSelector
import io.element.android.features.intercomupdate.impl.logic.Sha256
import io.element.android.features.intercomupdate.impl.logic.UpdateCandidate
import io.element.android.features.intercomupdate.impl.logic.UpdateError
import io.element.android.features.intercomupdate.impl.logic.UpdateEvent
import io.element.android.features.intercomupdate.impl.logic.UpdateManifest
import io.element.android.features.intercomupdate.impl.logic.UpdatePolicy
import io.element.android.features.intercomupdate.impl.logic.UpdateState
import io.element.android.features.intercomupdate.impl.logic.WhatsNew
import io.element.android.features.intercomupdate.impl.logic.reduce
import io.element.android.features.intercomupdate.impl.notifications.UpdateNotifier
import io.element.android.features.intercomupdate.impl.work.UpdateScheduler
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.core.meta.BuildType
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class DefaultInterComUpdater(
    private val buildMeta: BuildMeta,
    private val store: InterComUpdateStore,
    private val releaseSource: ReleaseSource,
    private val apkInfoReader: ApkInfoReader,
    private val installer: ApkInstaller,
    private val files: UpdateFiles,
    private val notifier: UpdateNotifier,
    private val scheduler: UpdateScheduler,
    private val callMonitor: CallMonitor,
    private val deviceInfo: DeviceInfo,
    private val clock: SystemClock,
    private val dispatchers: CoroutineDispatchers,
    @AppCoroutineScope private val coroutineScope: CoroutineScope,
) : InterComUpdater {
    private val json = Json { ignoreUnknownKeys = true }
    private val checkMutex = Mutex()
    private val updateMutex = Mutex()
    private val lookMutex = Mutex()
    private val versionMutex = Mutex()
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)

    // True when nothing is known, after a restart: then nothing is concluded about automatic installations.
    @Volatile private var lastRunWasUserInitiated = true

    /** The user asked for the update and its run has not begun: a second tap is not a second update. */
    private val isRequested = AtomicBoolean(false)

    /** The install session that was last handed to the system, whose answers are the ones that count. */
    @Volatile private var session: InstallSession? = null

    private class InstallSession(
        val id: Int,
        /** Android's question for this session, to be shown again; null until it asks. */
        val confirmation: Intent? = null,
        /** How far the session was when Android asked: further than that, it is being installed. */
        val progressWhenAsked: Float? = null,
    )
    override val state: StateFlow<UpdateState> = _state.asStateFlow()

    override val isSupported: Boolean = buildMeta.buildType == BuildType.RELEASE

    private fun dispatch(event: UpdateEvent): UpdateState = _state.updateAndGet { it.reduce(event) }

    /** The version code Android has for the running app, which is what it compares an update against. */
    private fun currentVersionCode(): Long = apkInfoReader.installed()?.versionCode ?: buildMeta.versionCode

    override suspend fun start() {
        if (!isSupported) return
        noteRunningVersion()
        val settings = store.settings.first()
        val known = store.candidate()
        if (known != null) {
            if (known.versionCode > currentVersionCode()) {
                _state.update { if (it is UpdateState.Idle) UpdateState.Available(known) else it }
            } else {
                forget()
            }
        }
        scheduler.schedulePeriodicCheck(settings)
    }

    override suspend fun onAppOpened() {
        if (!isSupported) return
        lookMutex.withLock { look() }
    }

    /**
     * The frequent, cheap look: the releases feed with the ETag of its last answer, which costs the API nothing.
     * The releases themselves are asked for only when the feed's Android releases changed, see
     * [UpdatePolicy.shouldAskApi].
     */
    private suspend fun look() {
        val settings = store.settings.first()
        val now = clock.epochMillis()
        if (!UpdatePolicy.shouldLookAtFeed(settings, now, store.lastFeedLook())) {
            // The permission to install may have been given, or a call may have ended, since the release was found.
            installAutomaticallyIfWanted()
            return
        }
        store.setLastFeedLook(now)
        val memory = store.feedMemory()
        val answer = try {
            releaseSource.feed(memory.etag)
        } catch (e: IOException) {
            Timber.tag(TAG).w("The releases feed did not answer: ${e.message}")
            FeedAnswer.Failed
        }
        val asks = UpdatePolicy.shouldAskApi(answer, memory, settings, now, store.lastCheck(), store.lastCheckAttempt())
        Timber.tag(TAG).i("Releases feed: ${answer.describe()}, asking the API: $asks")
        if (!asks) {
            // A feed that changed for the desktop's releases only is not downloaded again.
            if (answer is FeedAnswer.Changed && answer.fingerprint == memory.fingerprint) store.setFeedMemory(memory.copy(etag = answer.etag))
            installAutomaticallyIfWanted()
            return
        }
        val result = runCheck(CheckTrigger.AppOpen)
        // A check that failed leaves the feed as it was remembered, so that the next look asks again.
        if (result == CheckResult.Found || result == CheckResult.NothingNewer) {
            store.setFeedMemory(UpdatePolicy.feedMemoryAfterCheck(answer, memory, result == CheckResult.Found, currentVersionCode()))
        }
    }

    private fun FeedAnswer.describe(): String = when (this) {
        FeedAnswer.NotModified -> "not modified"
        FeedAnswer.Failed -> "failed"
        is FeedAnswer.Changed -> "changed, Android releases: ${fingerprint.ifEmpty { "none" }}"
    }

    /**
     * Tells an update from a first installation and from an ordinary start, and after an update keeps what is new
     * for [InterComUpdateStore.whatsNew]: the notes of the release that was on offer, or when it was installed by
     * other means, a note to collect them at the next check.
     */
    private suspend fun noteRunningVersion() = versionMutex.withLock {
        val current = currentVersionCode()
        val last = store.lastRunVersionCode()
        if (last == current) return@withLock
        val known = store.candidate()
        // Versions before this one did not record what ran: a release they stored and that now runs is the update.
        val isUpdate = last in 1 until current || last == 0L && known != null && known.versionCode <= current
        if (isUpdate) {
            val history = known?.history().orEmpty()
            // Updated through a bridge: the notes kept are the bridge's, written for the versions it was made for, so
            // this release's own are taken from the list of releases.
            val notes = if (isBridge(history, current)) emptyList() else history.filter { it.versionCode in last + 1..current }
            when {
                notes.isNotEmpty() -> store.setWhatsNew(WhatsNew(buildMeta.versionName, current, notes))
                last > 0 -> store.setWhatsNewSince(last)
            }
        }
        store.setLastRunVersionCode(current)
    }

    /**
     * Whether [notes] have the running release's version code under the other label: those of a bridge, which an
     * install up to 26.11.1-intercom.20 found (`26.11.1-intercom.21`) and which installed this release
     * (`26.11.1-lattice.21`).
     */
    private fun isBridge(notes: List<ReleaseNote>, current: Long): Boolean {
        val running = InterComVersion.parse(buildMeta.versionName)?.label ?: return false
        return notes.any { note ->
            note.versionCode == current && InterComVersion.parse(note.versionName)?.label.let { it != null && it != running }
        }
    }

    /** After an update that this app did not make itself, its notes come from the list of releases. */
    private suspend fun collectWhatsNew(releases: List<GitHubRelease>, currentVersionCode: Long) {
        val since = store.whatsNewSince()
        if (since <= 0) return
        store.setWhatsNewSince(0)
        if (since >= currentVersionCode) return
        val notes = ReleaseSelector.notes(releases, since, currentVersionCode, includePrereleases = true)
        if (notes.isNotEmpty()) store.setWhatsNew(WhatsNew(buildMeta.versionName, currentVersionCode, notes))
    }

    override suspend fun dismissWhatsNew() {
        store.setWhatsNew(null)
    }

    override suspend fun onSettingsChanged() {
        if (!isSupported) return
        scheduler.schedulePeriodicCheck(store.settings.first())
        installAutomaticallyIfWanted()
    }

    /** Starts the automatic installation of the release on offer, and says whether it did. */
    private suspend fun installAutomaticallyIfWanted(): Boolean {
        val candidate = (_state.value as? UpdateState.Available)?.candidate ?: return false
        val settings = store.settings.first()
        val decision = UpdatePolicy.onFound(settings, candidate.versionCode, installer.isAllowedToInstall(), store.autoInstallFailedVersionCode())
        if (decision != OnFound.AutoInstall) return false
        scheduler.enqueueUpdate(settings, userInitiated = false)
        return true
    }

    override suspend fun snooze() {
        val candidate = _state.value.candidate ?: return
        store.setSnooze(UpdatePolicy.snoozeFor(candidate.versionCode, clock.epochMillis()))
    }

    override suspend fun check(trigger: CheckTrigger) {
        runCheck(trigger)
    }

    private enum class CheckResult { Found, NothingNewer, Failed, Skipped }

    private suspend fun runCheck(trigger: CheckTrigger): CheckResult {
        if (!isSupported) return CheckResult.Skipped
        checkMutex.withLock {
            if (dispatch(UpdateEvent.CheckStarted) !is UpdateState.Checking) return CheckResult.Skipped
            store.setLastCheckAttempt(clock.epochMillis())
            try {
                val settings = store.settings.first()
                val currentVersionCode = currentVersionCode()
                val releases = releaseSource.releases()
                collectWhatsNew(releases, currentVersionCode)
                val selected = ReleaseSelector.select(releases, currentVersionCode, settings.includePrereleases)
                if (selected == null) {
                    store.setLastCheck(clock.epochMillis())
                    forget()
                    dispatch(UpdateEvent.NothingNewer)
                    return CheckResult.NothingNewer
                }
                val manifest = selected.manifest?.let { json.decodeFromString<UpdateManifest>(releaseSource.text(it.downloadUrl)) }
                val sums = if (manifest == null) selected.sha256Sums?.let { releaseSource.text(it.downloadUrl) } else null
                val newest = ReleaseSelector.toCandidate(selected, manifest, sums, buildMeta.applicationId, currentVersionCode)
                // The notes of the releases in between, as their GitHub releases have them; the newest one's too.
                val history = ReleaseSelector.notes(releases, currentVersionCode, selected.version.versionCode(), settings.includePrereleases)
                val candidate = newest.copy(notesHistory = history)
                store.setLastCheck(clock.epochMillis())
                store.setCandidate(candidate)
                Timber.tag(TAG).i("Found ${candidate.versionName} (${candidate.versionCode})")
                dispatch(UpdateEvent.Found(candidate))
                val installsItself = installAutomaticallyIfWanted()
                // With the app on screen the dialog offers the release; the notification is for when it is not.
                if (!installsItself && trigger == CheckTrigger.Background && store.notifiedVersionCode() < candidate.versionCode) {
                    notifier.showAvailable(candidate)
                    store.setNotifiedVersionCode(candidate.versionCode)
                }
                return CheckResult.Found
            } catch (e: CancellationException) {
                dispatch(UpdateEvent.CheckFailed(UpdateError.Network(null)))
                throw e
            } catch (e: IOException) {
                Timber.tag(TAG).w(e, "Update check failed")
                dispatch(UpdateEvent.CheckFailed(UpdateError.Network(e.message)))
            } catch (e: SerializationException) {
                Timber.tag(TAG).w(e, "Update check: unreadable release")
                dispatch(UpdateEvent.CheckFailed(UpdateError.BadRelease(e.message)))
            } catch (e: IllegalArgumentException) {
                Timber.tag(TAG).w(e, "Update check: inconsistent release")
                dispatch(UpdateEvent.CheckFailed(UpdateError.BadRelease(e.message)))
            }
            return CheckResult.Failed
        }
    }

    override fun requestUpdate() {
        if (!isSupported) return
        // An update that is under way is the one that was asked for; replacing its work would only stop it.
        if (_state.value.isBusy) return
        if (askAgainToConfirm()) return
        // Neither is one that was asked for a moment ago and has not begun: a second tap would replace its work,
        // which stops it if it has started meanwhile.
        if (!isRequested.compareAndSet(false, true)) return
        // Under way from now on, for whoever shows the state and for the next tap. Without a release in memory, in
        // a process started from the notification, the run itself finds it in the store.
        _state.update { current ->
            val candidate = current.candidate
            if (candidate != null && !current.isBusy) UpdateState.Downloading(candidate, null) else current
        }
        coroutineScope.launch { scheduler.enqueueUpdate(store.settings.first(), userInitiated = true) }
    }

    /**
     * Android asked to confirm, the user came back without an answer, and asks for the update again: the question
     * is shown again for the session that still waits. A new session would abandon that one.
     */
    private fun askAgainToConfirm(): Boolean {
        val failed = _state.value as? UpdateState.Failed ?: return false
        val candidate = failed.candidate ?: return false
        val waiting = session ?: return false
        val confirmation = waiting.confirmation ?: return false
        if (failed.error != UpdateError.NotConfirmed || installer.sessionProgress(waiting.id) == null) return false
        Timber.tag(TAG).i("Install session ${waiting.id} still waits to be confirmed: asking again")
        _state.value = UpdateState.AwaitingConfirmation(candidate)
        notifier.askForConfirmation(confirmation, candidate)
        return true
    }

    override suspend fun downloadAndInstall(userInitiated: Boolean): UpdateRun {
        if (!isSupported) return UpdateRun.Done
        // Taken by this run, whether or not it gets anywhere: a request must not outlive the work it enqueued.
        val wasRequested = userInitiated && isRequested.getAndSet(false)
        if (!updateMutex.tryLock()) return UpdateRun.Done
        try {
            if (_state.value.candidate == null) {
                // Started from the notification in a new process: the candidate is in the store only.
                val known = store.candidate() ?: return UpdateRun.Done
                _state.update { if (it is UpdateState.Idle || it is UpdateState.UpToDate) UpdateState.Available(known) else it }
            }
            if (!userInitiated && callMonitor.isInCall()) return UpdateRun.Postponed
            // A check that is running, as one does when the app is opened, is waited for: started during it, the
            // download would not start at all, and the dialog that asked for it would wait for nothing.
            if (_state.value is UpdateState.Checking) withTimeoutOrNull(CHECK_PATIENCE) { _state.first { it !is UpdateState.Checking } }
            val requested = (_state.value as? UpdateState.Downloading)?.takeIf { wasRequested }
            val started = requested ?: dispatch(UpdateEvent.DownloadStarted) as? UpdateState.Downloading
            if (started == null) {
                Timber.tag(TAG).w("The update did not start from ${_state.value::class.simpleName}")
                return UpdateRun.Done
            }
            val candidate = started.candidate
            lastRunWasUserInitiated = userInitiated
            val outcome = run(candidate, userInitiated)
            if (outcome.postponed) {
                dispatch(UpdateEvent.Postponed)
                notifier.cancel()
                return UpdateRun.Postponed
            }
            val error = outcome.error
            if (error != null) {
                fail(error)
                // What trying again would not change is not tried again unasked; the release stays on offer.
                if (!userInitiated && error !is UpdateError.Network) store.setAutoInstallFailedVersionCode(candidate.versionCode)
            }
            return UpdateRun.Done
        } finally {
            if (wasRequested) releaseRequest()
            updateMutex.unlock()
        }
    }

    /** A requested run that ended before it handed anything over leaves nothing "downloading". */
    private fun releaseRequest() {
        _state.update { if (it is UpdateState.Downloading && it.progress == null) UpdateState.Available(it.candidate) else it }
    }

    /** How a run ended: with [error], [postponed], or with neither once the system's installer has the APK. */
    private class Outcome(val error: UpdateError? = null, val postponed: Boolean = false)

    private suspend fun run(candidate: UpdateCandidate, userInitiated: Boolean): Outcome {
        try {
            if (!installer.isAllowedToInstall()) return Outcome(UpdateError.InstallNotAllowed)
            if (candidate.versionCode <= currentVersionCode()) {
                forget()
                _state.value = UpdateState.UpToDate
                return Outcome()
            }
            val apk = files.apkFile(candidate)
            val alreadyThere = withContext(dispatchers.io) { apk.isFile && Sha256.matches(apk, candidate.sha256) }
            if (!alreadyThere) {
                withContext(dispatchers.io) { files.clear() }
                // The download, the copy the installer makes of it, and the installed app.
                if (files.freeBytes() < candidate.apkSize * FREE_SPACE_FACTOR) return Outcome(UpdateError.NoSpace)
                notifier.showProgress(candidate, 0f)
                releaseSource.download(candidate.apkUrl, apk, candidate.apkSize) { progress ->
                    dispatch(UpdateEvent.DownloadProgress(progress))
                    notifier.showProgress(candidate, progress)
                }
            }
            dispatch(UpdateEvent.Downloaded)
            notifier.showProgress(candidate, null)
            val problem = withContext(dispatchers.io) {
                if (!Sha256.matches(apk, candidate.sha256)) {
                    UpdateError.ChecksumMismatch
                } else {
                    ApkVerifier.check(apkInfoReader.archive(apk.path), apkInfoReader.installed(), candidate.versionCode)
                        ?.let { UpdateError.BadApk(it) }
                }
            }
            if (problem != null) {
                withContext(dispatchers.io) { files.clear() }
                return Outcome(problem)
            }
            // The installation closes the app. Nobody asked for this one, so it does not end a call.
            if (!userInitiated && callMonitor.isInCall()) return Outcome(postponed = true)
            dispatch(UpdateEvent.Verified)
            // While the new session is being made, the answers of the ones it replaces are already not this update's;
            // and its own id is known before it is committed, since the system may answer before install() returns.
            session = InstallSession(SESSION_BEING_MADE)
            installer.install(apk, candidate) { id -> session = InstallSession(id) }
            return Outcome()
        } catch (e: CancellationException) {
            fail(UpdateError.Network(null), notify = false)
            throw e
        } catch (e: IOException) {
            Timber.tag(TAG).w(e, "Update failed")
            return Outcome(UpdateError.Network(e.message))
        } catch (e: SecurityException) {
            Timber.tag(TAG).w(e, "Update refused")
            return Outcome(UpdateError.Install(PackageInstaller.STATUS_FAILURE_BLOCKED, e.message))
        }
    }

    private fun fail(error: UpdateError, notify: Boolean = true) {
        Timber.tag(TAG).w("Update failed: $error")
        val state = dispatch(UpdateEvent.UpdateFailed(error))
        if (notify) notifier.showFailed(error, state.candidate) else notifier.cancel()
    }

    override fun onInstallStatus(status: Int, message: String?, confirmation: Intent?, sessionId: Int) {
        val current = session
        if (sessionId != InterComUpdater.NO_SESSION && current != null && sessionId != current.id) {
            // An earlier attempt's session, abandoned when this one was made: its "aborted" says nothing about
            // the update that is under way, and taking it for that would offer to try again, which abandons this one.
            Timber.tag(TAG).i("Ignoring status $status (${InstallFailure.of(status)}) of install session $sessionId: the current one is ${current.id}")
            return
        }
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val state = dispatch(UpdateEvent.ConfirmationRequested)
                // After a restart nothing is in memory: the session is the one the system names.
                val id = sessionId.takeIf { it != InterComUpdater.NO_SESSION } ?: current?.id
                if (id != null) session = InstallSession(id, confirmation, installer.sessionProgress(id))
                if (confirmation != null) notifier.askForConfirmation(confirmation, state.candidate)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                // Seldom seen: Android stops the app to replace it, and the new version starts in onAppReplaced.
                _state.value = UpdateState.UpToDate
                coroutineScope.launch { forget() }
            }
            else -> {
                Timber.tag(TAG).w(
                    "PackageInstaller refused the update: session=$sessionId status=$status (${InstallFailure.of(status)}) message=$message " +
                        "device=${deviceInfo.manufacturer} sdk=${deviceInfo.sdkInt}"
                )
                val error = UpdateError.Install(status, message)
                // Saying no to the system's question needs no notification saying so.
                fail(error, notify = InstallFailure.of(status) != InstallFailure.Aborted)
                coroutineScope.launch {
                    if (_state.value.candidate == null) restoreCandidate(error)
                    // An installation nobody asked for is not started again unasked after the system refused it.
                    val candidate = _state.value.candidate
                    if (!lastRunWasUserInitiated && candidate != null) store.setAutoInstallFailedVersionCode(candidate.versionCode)
                }
            }
        }
    }

    /** After a restart between handing over the APK and the installer's answer, the failure has lost its release. */
    private suspend fun restoreCandidate(error: UpdateError) {
        val known = store.candidate() ?: return
        _state.update { if (it is UpdateState.Failed && it.candidate == null) UpdateState.Failed(error, known) else it }
    }

    override fun onConfirmationAbandoned() {
        if (_state.value !is UpdateState.AwaitingConfirmation) return
        val waiting = session
        val progress = waiting?.let { installer.sessionProgress(it.id) }
        val asked = waiting?.progressWhenAsked
        if (progress != null && asked != null && progress > asked) {
            // Confirmed, and being installed: that takes its time for an APK of this size, and ends with the app
            // being replaced or with the installer's own answer.
            Timber.tag(TAG).i("Install session ${waiting.id} is being installed ($asked -> $progress): waiting for it")
            return
        }
        Timber.tag(TAG).w(
            "The update was not installed after Android asked to confirm it: session=${waiting?.id} progress=$progress " +
                "device=${deviceInfo.manufacturer} sdk=${deviceInfo.sdkInt}"
        )
        // The release stays on offer, and the session stays too: asking again shows Android's question again.
        _state.update { if (it is UpdateState.AwaitingConfirmation) UpdateState.Failed(UpdateError.NotConfirmed, it.candidate) else it }
        notifier.cancel()
    }

    override fun onAppReplaced() {
        coroutineScope.launch {
            // Before the release is forgotten: its notes are what is new.
            if (isSupported) noteRunningVersion()
            forget()
            if (!isSupported) return@launch
            notifier.showUpdated(buildMeta.versionName)
            scheduler.schedulePeriodicCheck(store.settings.first())
        }
    }

    private suspend fun forget() {
        store.setCandidate(null)
        withContext(dispatchers.io) { files.clear() }
    }

    private companion object {
        const val TAG = "InterComUpdate"
        const val FREE_SPACE_FACTOR = 3

        /** No session has this id: stands for the one that is being created. */
        const val SESSION_BEING_MADE = -2

        /** How long a requested update waits for a running check, which itself gives up on the network sooner. */
        val CHECK_PATIENCE = 30.seconds
    }
}
