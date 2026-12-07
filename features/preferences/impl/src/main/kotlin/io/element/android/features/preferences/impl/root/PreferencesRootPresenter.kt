/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import dev.zacsweers.metro.Inject
import io.element.android.compound.theme.DarkStyle
import io.element.android.compound.theme.Theme
import io.element.android.compound.theme.mapToDarkStyle
import io.element.android.compound.theme.mapToTheme
import io.element.android.features.intercomupdate.api.InterComUpdateIndicator
import io.element.android.features.location.api.LocationService
import io.element.android.features.preferences.impl.account.PreferencesAccountState
import io.element.android.features.preferences.impl.calls.CallSettingsState
import io.element.android.features.preferences.impl.userstatus.UserStatusState
import io.element.android.features.preferences.impl.utils.ShowDeveloperSettingsProvider
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.featureflag.api.FeatureFlagService
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.user.toMatrixUser
import io.element.android.libraries.matrix.ui.components.switchaccount.OtherAccount
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.HomeLayout
import io.element.android.libraries.preferences.api.store.MessageLayout
import io.element.android.libraries.sessionstorage.api.SessionData
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.services.analytics.api.AnalyticsService
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@Inject
class PreferencesRootPresenter(
    private val matrixClient: MatrixClient,
    private val analyticsService: AnalyticsService,
    private val versionFormatter: VersionFormatter,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val showDeveloperSettingsProvider: ShowDeveloperSettingsProvider,
    private val featureFlagService: FeatureFlagService,
    private val locationService: LocationService,
    private val sessionStore: SessionStore,
    private val matrixClientProvider: MatrixClientProvider,
    private val appPreferencesStore: AppPreferencesStore,
    private val userStatusPresenter: Presenter<UserStatusState>,
    private val callSettingsPresenter: Presenter<CallSettingsState>,
    private val preferencesAccountPresenter: Presenter<PreferencesAccountState>,
    private val interComUpdateIndicator: InterComUpdateIndicator,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
) : Presenter<PreferencesRootState> {
    @Composable
    override fun present(): PreferencesRootState {
        val coroutineScope = rememberCoroutineScope()
        val matrixUser = matrixClient.userProfile.collectAsState()
        LaunchedEffect(Unit) {
            // Force a refresh of the profile
            matrixClient.getUserProfile()
        }
        val preferencesAccountState = preferencesAccountPresenter.present()
        val isMultiAccountEnabled by remember {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.MultiAccount)
        }.collectAsState(initial = false)
        val isOtherAccountsSectionExpanded by remember {
            appPreferencesStore.isOtherAccountsExpandedFlow()
        }.collectAsState(initial = true)
        val isUserStatusSupported by produceState(false) {
            value = matrixClient.isUserStatusSupported().getOrDefault(false)
        }
        val userStatusState = if (isUserStatusSupported) userStatusPresenter.present() else null
        val callSettingsState = callSettingsPresenter.present()
        val isBlackThemeAllowed by remember {
            featureFlagService.isFeatureEnabledFlow(FeatureFlags.AllowBlackTheme)
        }.collectAsState(initial = false)
        val theme = remember(isBlackThemeAllowed) {
            appPreferencesStore.getThemeFlow().mapToTheme(isBlackThemeAllowed)
        }.collectAsState(initial = Theme.System)
        val darkStyle by remember {
            appPreferencesStore.getDarkStyleFlow().mapToDarkStyle()
        }.collectAsState(initial = DarkStyle.Midnight)
        val messageLayout by remember {
            appPreferencesStore.getMessageLayoutFlow()
        }.collectAsState(initial = MessageLayout.Default)
        val homeLayout by remember {
            appPreferencesStore.getHomeLayoutFlow()
        }.collectAsState(initial = HomeLayout.Default)

        val otherSessions by remember {
            sessionStore.sessionsFlow()
                .map { list -> list.filter { it.userId != matrixClient.sessionId.value } }
                .flatMapLatest { sessions ->
                    if (sessions.isEmpty()) {
                        flowOf(persistentListOf())
                    } else {
                        combine(
                            sessions.map { sessionData -> otherAccountFlow(sessionData) }
                        ) { it.toImmutableList() }
                    }
                }
        }.collectAsState(initial = persistentListOf())

        val themeOption by remember {
            derivedStateOf {
                when (theme.value) {
                    Theme.System -> ThemeOption.System
                    Theme.Dark -> ThemeOption.Dark
                    Theme.Black -> ThemeOption.Black
                    Theme.Light -> ThemeOption.Light
                }
            }
        }

        val availableThemeOptions = remember(isBlackThemeAllowed) {
            if (isBlackThemeAllowed) {
                ThemeOption.entries
            } else {
                ThemeOption.entries.filterNot { it == ThemeOption.Black }
            }.toImmutableList()
        }

        val isInterComUpdateAvailable by remember { interComUpdateIndicator.isUpdateAvailable }.collectAsState(initial = false)
        val interComUpdateVersion by remember { interComUpdateIndicator.availableVersion }.collectAsState(initial = null)

        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()
        val hasAnalyticsProviders = remember { analyticsService.getAvailableAnalyticsProviders().isNotEmpty() }

        val showLabsItem = remember { featureFlagService.getAvailableFeatures(isInLabs = true).isNotEmpty() }

        val showDeveloperSettings by showDeveloperSettingsProvider.showDeveloperSettings.collectAsState()

        val isLocationServiceAvailable by remember { locationService.isServiceAvailable() }.collectAsState()

        fun handleEvent(event: PreferencesRootEvent) {
            when (event) {
                is PreferencesRootEvent.OnVersionInfoClick -> {
                    showDeveloperSettingsProvider.unlockDeveloperSettings(coroutineScope)
                }
                PreferencesRootEvent.ToggleOtherAccountsExpanded -> coroutineScope.launch {
                    appPreferencesStore.setOtherAccountsExpanded(!isOtherAccountsSectionExpanded)
                }
                is PreferencesRootEvent.SetTheme -> sessionCoroutineScope.launch {
                    when (event.theme) {
                        ThemeOption.System -> appPreferencesStore.setTheme(Theme.System.name)
                        ThemeOption.Dark -> appPreferencesStore.setTheme(Theme.Dark.name)
                        ThemeOption.Black -> appPreferencesStore.setTheme(Theme.Black.name)
                        ThemeOption.Light -> appPreferencesStore.setTheme(Theme.Light.name)
                    }
                }
                is PreferencesRootEvent.SetDarkStyle -> sessionCoroutineScope.launch {
                    when (event.darkStyle) {
                        DarkStyleOption.Midnight -> appPreferencesStore.setDarkStyle(DarkStyle.Midnight.name)
                        DarkStyleOption.Dark -> appPreferencesStore.setDarkStyle(DarkStyle.Dark.name)
                    }
                }
                is PreferencesRootEvent.SetMessageLayout -> sessionCoroutineScope.launch {
                    appPreferencesStore.setMessageLayout(
                        when (event.messageLayout) {
                            MessageLayoutOption.Lattice -> MessageLayout.Lattice
                            MessageLayoutOption.Bubbles -> MessageLayout.Bubbles
                        }
                    )
                }
                is PreferencesRootEvent.SetHomeLayout -> sessionCoroutineScope.launch {
                    appPreferencesStore.setHomeLayout(
                        when (event.homeLayout) {
                            HomeLayoutOption.Lattice -> HomeLayout.Lattice
                            HomeLayoutOption.Classic -> HomeLayout.Classic
                        }
                    )
                }
            }
        }

        return PreferencesRootState(
            myUser = matrixUser.value,
            userStatusState = userStatusState,
            callSettingsState = callSettingsState,
            preferencesAccountState = preferencesAccountState,
            theme = themeOption,
            darkStyle = when (darkStyle) {
                DarkStyle.Midnight -> DarkStyleOption.Midnight
                DarkStyle.Dark -> DarkStyleOption.Dark
            },
            messageLayout = when (messageLayout) {
                MessageLayout.Lattice -> MessageLayoutOption.Lattice
                MessageLayout.Bubbles -> MessageLayoutOption.Bubbles
            },
            homeLayout = when (homeLayout) {
                HomeLayout.Lattice -> HomeLayoutOption.Lattice
                HomeLayout.Classic -> HomeLayoutOption.Classic
            },
            availableThemeOptions = availableThemeOptions,
            version = remember { versionFormatter.get() },
            isMultiAccountEnabled = isMultiAccountEnabled,
            isOtherAccountsSectionExpanded = isOtherAccountsSectionExpanded,
            otherSessions = otherSessions,
            showAnalyticsSettings = hasAnalyticsProviders,
            showDeveloperSettings = showDeveloperSettings,
            showLabsItem = showLabsItem,
            showLocationSettings = isLocationServiceAvailable,
            isInterComUpdateAvailable = isInterComUpdateAvailable,
            interComUpdateVersion = interComUpdateVersion,
            snackbarMessage = snackbarMessage,
            eventSink = ::handleEvent,
        )
    }

    /**
     * Build the [OtherAccount] data for a session which is not the current one.
     */
    private fun otherAccountFlow(sessionData: SessionData): Flow<OtherAccount> = flow {
        val user = sessionData.toMatrixUser()
        val client = matrixClientProvider.getOrNull(SessionId(sessionData.userId))
        if (client == null) {
            emit(OtherAccount(user = user, unreadCount = 0))
        } else {
            emitAll(
                combine(client.userProfile, client.totalUnreadCountFlow) { profile, unreadCount ->
                    // Don't use userProfile directly so we don't lose avatarThumbnail
                    OtherAccount(
                        user = user.copy(displayedStatus = profile.displayedStatus, rawStatus = profile.rawStatus),
                        unreadCount = unreadCount.toInt(),
                    )
                }
            )
        }
    }
}
