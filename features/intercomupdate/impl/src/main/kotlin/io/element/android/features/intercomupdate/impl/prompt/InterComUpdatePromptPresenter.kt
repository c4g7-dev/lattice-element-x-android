/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.intercomupdate.impl.prompt

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.intercomupdate.impl.InterComUpdater
import io.element.android.features.intercomupdate.impl.data.DeviceInfo
import io.element.android.features.intercomupdate.impl.data.InterComUpdateStore
import io.element.android.features.intercomupdate.impl.data.NetworkMeter
import io.element.android.features.intercomupdate.impl.data.Snooze
import io.element.android.features.intercomupdate.impl.data.UpdateSettings
import io.element.android.features.intercomupdate.impl.data.WhatsNewPictureSource
import io.element.android.features.intercomupdate.impl.install.ApkInstaller
import io.element.android.features.intercomupdate.impl.install.InstallHint
import io.element.android.features.intercomupdate.impl.logic.ReleaseNote
import io.element.android.features.intercomupdate.impl.logic.UpdatePolicy
import io.element.android.features.intercomupdate.impl.logic.UpdateState
import io.element.android.features.intercomupdate.impl.prompt.InterComUpdatePromptState.Mode
import io.element.android.features.intercomupdate.impl.prompt.InterComUpdatePromptState.Phase
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

@Inject
class InterComUpdatePromptPresenter(
    private val updater: InterComUpdater,
    private val store: InterComUpdateStore,
    private val installer: ApkInstaller,
    private val networkMeter: NetworkMeter,
    private val clock: SystemClock,
    private val deviceInfo: DeviceInfo,
    private val pictureSource: WhatsNewPictureSource,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : Presenter<InterComUpdatePromptState> {
    @Composable
    override fun present(): InterComUpdatePromptState {
        val updateState by updater.state.collectAsState()
        val settings by remember { store.settings }.collectAsState(initial = UpdateSettings())
        // Nothing is offered before the stored snooze is known.
        val snooze by remember { store.snooze }.collectAsState(initial = null)
        var now by remember { mutableLongStateOf(clock.epochMillis()) }
        var isAllowedToInstall by remember { mutableStateOf(installer.isAllowedToInstall()) }
        var isMetered by remember { mutableStateOf(networkMeter.isMetered()) }
        // The user said "Update now": from then on the dialog shows how that goes, until it is hidden.
        var isFollowingUpdate by remember { mutableStateOf(false) }
        // The failure whose dialog was closed: it is not brought up again.
        var hiddenFailure by remember { mutableStateOf<UpdateState?>(null) }
        val autoInstallFailedVersionCode by produceState(0L, updateState) { value = store.autoInstallFailedVersionCode() }
        val whatsNew by remember { store.whatsNew }.collectAsState(initial = null)
        val awaitsConfirmation = updateState is UpdateState.AwaitingConfirmation
        // Counts the returns to the app since Android asked, so that each one starts the wait below anew, and a
        // question that is asked again starts without any.
        var resumes by remember(awaitsConfirmation) { mutableIntStateOf(0) }

        // Android asked to confirm, and the user is back in the app with nothing installed: after a moment the
        // updater is asked what became of it. Unless the system is installing it, which can take longer than the
        // moment, it counts as not confirmed. On a Samsung phone that is what Auto Blocker looks like from here.
        LaunchedEffect(awaitsConfirmation, resumes) {
            if (awaitsConfirmation && resumes > 0) {
                delay(CONFIRMATION_PATIENCE)
                isFollowingUpdate = true
                updater.onConfirmationAbandoned()
            }
        }

        val updateMode = mode(
            updateState = updateState,
            settings = settings,
            snooze = snooze,
            now = now,
            isAllowedToInstall = isAllowedToInstall,
            isMetered = isMetered,
            isFollowingUpdate = isFollowingUpdate,
            isFailureHidden = hiddenFailure == updateState,
            autoInstallFailedVersionCode = autoInstallFailedVersionCode,
        )
        // "What's new ›" of the release on offer: its notes, until they are closed or the offer is gone.
        var offerNotesVersion by remember { mutableStateOf<String?>(null) }
        val offeredVersion = (updateMode as? Mode.Offer)?.versionName
        LaunchedEffect(offeredVersion) {
            if (offeredVersion != offerNotesVersion) offerNotesVersion = null
        }
        val showsOfferNotes = offeredVersion != null && offeredVersion == offerNotesVersion
        // What "What's new" shows: the notes of the release on offer, or once after an update those it brought.
        val shownNotes: List<ReleaseNote>? = when {
            showsOfferNotes -> (updateMode as Mode.Offer).notes
            updateMode == Mode.Hidden -> whatsNew?.takeIf { settings.showWhatsNew }?.notes
            else -> null
        }?.takeIf { it.isNotEmpty() }
        // The rows of the releases before the newest that are open.
        var expanded by remember { mutableStateOf(persistentSetOf<String>()) }
        // The picture is looked for before the dialog opens, so that it does not jump when it comes.
        val newestShown = shownNotes?.first()?.versionName
        var picture by remember { mutableStateOf<PictureLookup?>(null) }
        LaunchedEffect(newestShown) {
            if (newestShown != null && picture?.versionName != newestShown) {
                picture = PictureLookup(newestShown, pictureSource.pictureFor(newestShown))
            }
        }

        fun handleEvent(event: InterComUpdatePromptEvent) {
            when (event) {
                InterComUpdatePromptEvent.UpdateNow -> {
                    isAllowedToInstall = installer.isAllowedToInstall()
                    if (isAllowedToInstall) {
                        hiddenFailure = null
                        isFollowingUpdate = true
                        updater.requestUpdate()
                    }
                }
                InterComUpdatePromptEvent.Later -> appCoroutineScope.launch { updater.snooze() }
                InterComUpdatePromptEvent.Hide -> {
                    isFollowingUpdate = false
                    hiddenFailure = updateState as? UpdateState.Failed
                }
                InterComUpdatePromptEvent.ShowWhatsNew -> offerNotesVersion = offeredVersion
                is InterComUpdatePromptEvent.ToggleEarlier -> expanded = if (event.versionName in expanded) {
                    expanded.remove(event.versionName)
                } else {
                    expanded.add(event.versionName)
                }
                InterComUpdatePromptEvent.DismissWhatsNew -> {
                    expanded = persistentSetOf()
                    // The notes of an offer give way to the offer again; what was new after an update is not shown again.
                    if (showsOfferNotes) {
                        offerNotesVersion = null
                    } else {
                        appCoroutineScope.launch { updater.dismissWhatsNew() }
                    }
                }
                InterComUpdatePromptEvent.Resumed -> {
                    if (awaitsConfirmation) resumes++
                    now = clock.epochMillis()
                    isAllowedToInstall = installer.isAllowedToInstall()
                    isMetered = networkMeter.isMetered()
                }
            }
        }

        val lookedUp = picture?.takeIf { it.versionName == newestShown }
        val mode = if (shownNotes != null && lookedUp != null) {
            val content = remember(shownNotes, lookedUp, expanded) { whatsNewContent(shownNotes, lookedUp.picture, expanded) }
            content?.let { Mode.WhatsNew(it) } ?: updateMode
        } else {
            updateMode
        }
        return InterComUpdatePromptState(
            mode = if (updater.isSupported) mode else Mode.Hidden,
            eventSink = ::handleEvent,
        )
    }

    private fun mode(
        updateState: UpdateState,
        settings: UpdateSettings,
        snooze: Snooze?,
        now: Long,
        isAllowedToInstall: Boolean,
        isMetered: Boolean,
        isFollowingUpdate: Boolean,
        isFailureHidden: Boolean,
        autoInstallFailedVersionCode: Long,
    ): Mode {
        val candidate = updateState.candidate
        if (updateState is UpdateState.Failed && candidate != null && !isFailureHidden) {
            // An installation nobody watched that Android refused is brought up too when there is something the
            // user can do about it, as with Samsung's Auto Blocker; otherwise the release is offered again later.
            val hint = InstallHint.of(updateState.error, deviceInfo.manufacturer)
            if (isFollowingUpdate || hint != null) return Mode.Failed(updateState.error, hint)
        }
        if (isFollowingUpdate && candidate != null) {
            val phase = when (updateState) {
                is UpdateState.Downloading -> Phase.Downloading(updateState.progress)
                is UpdateState.Verifying, is UpdateState.Installing -> Phase.Installing
                is UpdateState.AwaitingConfirmation -> Phase.AwaitingConfirmation
                is UpdateState.Failed -> return Mode.Hidden
                else -> Phase.Starting
            }
            return Mode.Progress(candidate.versionName, phase)
        }
        val offers = snooze != null && candidate != null && UpdatePolicy.shouldPrompt(
            state = updateState,
            settings = settings,
            snooze = snooze,
            nowMillis = now,
            isAllowedToInstall = isAllowedToInstall,
            isMetered = isMetered,
            autoInstallFailedVersionCode = autoInstallFailedVersionCode,
        )
        return if (offers) {
            Mode.Offer(
                versionName = candidate.versionName,
                releaseUrl = candidate.releaseUrl ?: RELEASES_URL,
                needsInstallPermission = !isAllowedToInstall,
                isMetered = isMetered,
                notes = candidate.history().toImmutableList(),
            )
        } else {
            Mode.Hidden
        }
    }

    /** The picture looked for over the notes of [versionName], and what was found: null for none. */
    private data class PictureLookup(val versionName: String, val picture: WhatsNewPicture?)

    private companion object {
        val CONFIRMATION_PATIENCE = 10.seconds
        const val RELEASES_URL = "https://github.com/c4g7-dev/InterCom/releases"
    }
}
