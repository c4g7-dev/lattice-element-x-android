/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.notifications

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.components.dialogs.TextFieldDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.pushproviders.api.InvalidPushServerException
import io.element.android.libraries.pushproviders.api.PushServerSource
import io.element.android.libraries.ui.strings.CommonStrings
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Lattice: the settings of the built-in push connection, in the advanced notification settings.
 */
@Composable
fun BuiltInPushSettingsView(
    state: BuiltInPushSettingsState,
    eventSink: (NotificationSettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        ListItem(
            content = {
                Text(text = stringResource(R.string.lattice_screen_notification_settings_builtin_push_server_title))
            },
            supportingContent = {
                val host = state.serverUrl.toHttpUrlOrNull()?.host ?: state.serverUrl
                Text(
                    text = stringResource(
                        when (state.serverSource) {
                            PushServerSource.User -> R.string.lattice_screen_notification_settings_builtin_push_server_source_user
                            PushServerSource.Homeserver -> R.string.lattice_screen_notification_settings_builtin_push_server_source_homeserver
                            PushServerSource.Default -> R.string.lattice_screen_notification_settings_builtin_push_server_source_default
                        },
                        host,
                    )
                )
            },
            trailingContent = if (state.changeServerAction is AsyncAction.Loading) {
                ListItemContent.Custom {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .progressSemantics()
                            .size(20.dp),
                        strokeWidth = 2.dp
                    )
                }
            } else {
                null
            },
            onClick = {
                if (state.changeServerAction !is AsyncAction.Loading) {
                    eventSink(NotificationSettingsEvent.ChangeBuiltInPushServer)
                }
            },
        )
        if (!state.isIgnoringBatteryOptimizations) {
            ListItem(
                content = {
                    Text(text = stringResource(R.string.lattice_screen_notification_settings_builtin_push_background_title))
                },
                supportingContent = {
                    Text(text = stringResource(R.string.lattice_screen_notification_settings_builtin_push_background_subtitle))
                },
                onClick = { eventSink(NotificationSettingsEvent.AllowBuiltInPushInBackground) },
            )
        }
        // Android 8 and later have notification channels, which can be turned off.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ListItem(
                content = {
                    Text(text = stringResource(R.string.lattice_screen_notification_settings_builtin_push_hide_title))
                },
                supportingContent = {
                    Text(text = stringResource(R.string.lattice_screen_notification_settings_builtin_push_hide_subtitle))
                },
                onClick = { eventSink(NotificationSettingsEvent.HideBuiltInPushNotification) },
            )
        }
    }

    if (state.showChangeServerDialog) {
        TextFieldDialog(
            title = stringResource(R.string.lattice_screen_notification_settings_builtin_push_server_title),
            content = stringResource(R.string.lattice_screen_notification_settings_builtin_push_server_dialog_content, state.defaultServerUrl),
            value = if (state.isChosenByUser) state.serverUrl else "",
            placeholder = state.defaultServerUrl,
            validation = { it.isNullOrBlank() || it.none(Char::isWhitespace) },
            onValidationErrorMessage = stringResource(R.string.lattice_screen_notification_settings_builtin_push_server_error_invalid),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            submitText = stringResource(CommonStrings.action_save),
            onSubmit = { eventSink(NotificationSettingsEvent.SetBuiltInPushServer(it.trim().ifEmpty { null })) },
            onDismissRequest = { eventSink(NotificationSettingsEvent.CancelChangeBuiltInPushServer) },
        )
    }

    if (state.changeServerAction is AsyncAction.Failure) {
        val error = state.changeServerAction.error
        ErrorDialog(
            content = stringResource(
                when {
                    error is InvalidPushServerException && error.isInvalidUrl -> R.string.lattice_screen_notification_settings_builtin_push_server_error_invalid
                    error is InvalidPushServerException -> R.string.lattice_screen_notification_settings_builtin_push_server_error_unreachable
                    else -> R.string.lattice_screen_notification_settings_builtin_push_server_error_register
                }
            ),
            onSubmit = { eventSink(NotificationSettingsEvent.ClearBuiltInPushServerError) },
        )
    }
}

@PreviewsDayNight
@Composable
internal fun BuiltInPushSettingsViewPreview() = ElementPreview {
    Column {
        BuiltInPushSettingsView(
            state = aBuiltInPushSettingsState(isIgnoringBatteryOptimizations = false),
            eventSink = {},
        )
        BuiltInPushSettingsView(
            state = aBuiltInPushSettingsState(
                serverUrl = "https://ntfy.example.org",
                serverSource = PushServerSource.Homeserver,
            ),
            eventSink = {},
        )
        BuiltInPushSettingsView(
            state = aBuiltInPushSettingsState(
                serverUrl = "https://push.example.net",
                serverSource = PushServerSource.User,
                changeServerAction = AsyncAction.Loading,
            ),
            eventSink = {},
        )
    }
}
