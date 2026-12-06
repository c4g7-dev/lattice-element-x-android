/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The subscription of one session to a topic of an ntfy server.
 *
 * @property clientSecret the session's push client secret, which pushes carry and which identifies the session.
 * @property serverUrl the ntfy server of the topic.
 * @property topic the ntfy topic.
 * @property endpoint the push key of the pusher, once the homeserver accepted it.
 * @property gateway the push gateway of the pusher, once the homeserver accepted it.
 * @property createdAtSeconds when the topic was made, so the first subscription gets what was published since.
 */
@Serializable
data class BuiltInPushRegistration(
    val clientSecret: String,
    val serverUrl: String,
    val topic: String,
    val endpoint: String? = null,
    val gateway: String? = null,
    val createdAtSeconds: Long = 0,
)

interface BuiltInPushStore {
    /** The subscriptions to keep, which the connection follows. */
    val registrationsFlow: StateFlow<List<BuiltInPushRegistration>>

    /** The server new topics are made on. */
    fun getServerUrl(): String

    /** Sets the server new topics are made on; null for the default one. */
    fun setServerUrl(serverUrl: String?)

    fun getRegistration(clientSecret: String): BuiltInPushRegistration?
    fun getRegistrationForTopic(serverUrl: String, topic: String): BuiltInPushRegistration?
    fun saveRegistration(registration: BuiltInPushRegistration)
    fun removeRegistration(clientSecret: String)

    fun getDistributorValue(userId: UserId): String?
    fun setDistributorValue(userId: UserId, value: String?)

    /** The id of the newest message received from the server, from which a new subscription resumes. */
    fun getLastMessageId(serverUrl: String): String?
    fun setLastMessageId(serverUrl: String, messageId: String)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class SharedPreferencesBuiltInPushStore(
    @ApplicationContext context: Context,
) : BuiltInPushStore {
    private val sharedPreferences: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private val registrations: MutableStateFlow<List<BuiltInPushRegistration>> by lazy {
        MutableStateFlow(readRegistrations())
    }
    override val registrationsFlow: StateFlow<List<BuiltInPushRegistration>>
        get() = registrations.asStateFlow()

    override fun getServerUrl(): String {
        return sharedPreferences.getString(KEY_SERVER_URL, null) ?: BuiltInPushConfig.DEFAULT_SERVER_URL
    }

    override fun setServerUrl(serverUrl: String?) {
        sharedPreferences.edit {
            if (serverUrl == null || serverUrl == BuiltInPushConfig.DEFAULT_SERVER_URL) remove(KEY_SERVER_URL) else putString(KEY_SERVER_URL, serverUrl)
        }
    }

    override fun getRegistration(clientSecret: String): BuiltInPushRegistration? {
        return registrations.value.find { it.clientSecret == clientSecret }
    }

    override fun getRegistrationForTopic(serverUrl: String, topic: String): BuiltInPushRegistration? {
        return registrations.value.find { it.serverUrl == serverUrl && it.topic == topic }
    }

    override fun saveRegistration(registration: BuiltInPushRegistration) {
        updateRegistrations { list -> list.filterNot { it.clientSecret == registration.clientSecret } + registration }
    }

    override fun removeRegistration(clientSecret: String) {
        updateRegistrations { list -> list.filterNot { it.clientSecret == clientSecret } }
    }

    override fun getDistributorValue(userId: UserId): String? {
        return sharedPreferences.getString(KEY_DISTRIBUTOR + userId.value, null)
    }

    override fun setDistributorValue(userId: UserId, value: String?) {
        sharedPreferences.edit { putString(KEY_DISTRIBUTOR + userId.value, value) }
    }

    override fun getLastMessageId(serverUrl: String): String? {
        return sharedPreferences.getString(KEY_LAST_MESSAGE_ID + serverUrl, null)
    }

    override fun setLastMessageId(serverUrl: String, messageId: String) {
        sharedPreferences.edit { putString(KEY_LAST_MESSAGE_ID + serverUrl, messageId) }
    }

    private fun updateRegistrations(update: (List<BuiltInPushRegistration>) -> List<BuiltInPushRegistration>) {
        synchronized(lock) {
            val newList = update(registrations.value)
            sharedPreferences.edit { putString(KEY_REGISTRATIONS, json.encodeToString(newList)) }
            registrations.value = newList
        }
    }

    private fun readRegistrations(): List<BuiltInPushRegistration> {
        val stored = sharedPreferences.getString(KEY_REGISTRATIONS, null) ?: return emptyList()
        return runCatchingExceptions { json.decodeFromString<List<BuiltInPushRegistration>>(stored) }.getOrDefault(emptyList())
    }

    private companion object {
        const val PREFS_NAME = "lattice_builtin_push"
        const val KEY_SERVER_URL = "server_url"
        const val KEY_REGISTRATIONS = "registrations"
        const val KEY_DISTRIBUTOR = "distributor_"
        const val KEY_LAST_MESSAGE_ID = "last_message_id_"
    }
}
