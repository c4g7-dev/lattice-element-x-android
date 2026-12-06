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

/**
 * The ntfy server the homeserver of a session advertises in its client well-known.
 *
 * @property serverUrl the address of the server, as [NtfyTopics.normalizeServerUrl] stores it.
 * @property lastFailureMillis when the server was last tried and could not be used, if it was. The default server is used
 * instead, and this one is tried again a day later at the earliest, at once if the homeserver advertises another one or the
 * user asks for the automatic choice again.
 */
@Serializable
data class AdvertisedPushServer(
    val serverUrl: String,
    val lastFailureMillis: Long? = null,
) {
    /** Whether the server could not be used when it was last tried. */
    val isUnusable: Boolean get() = lastFailureMillis != null
}

/**
 * What the built-in push connection keeps.
 *
 * The push server of a session is, in this order: the one the user picked in the settings ([getChosenServerUrl]), which is
 * the same for every session; the one the session's homeserver advertises ([getAdvertisedServer]); the default one. The
 * connection holds a subscription to each server in use, so sessions on different homeservers each use their own.
 */
interface BuiltInPushStore {
    /** The subscriptions to keep, which the connection follows. */
    val registrationsFlow: StateFlow<List<BuiltInPushRegistration>>

    /** The server the user picked in the settings, for every session; null if none was picked. */
    fun getChosenServerUrl(): String?

    /** Sets the server the user picked in the settings; null to pick none. */
    fun setChosenServerUrl(serverUrl: String?)

    /** What the homeserver of the session with [clientSecret] advertised when it was last asked; null if nothing. */
    fun getAdvertisedServer(clientSecret: String): AdvertisedPushServer?

    /** Sets what the homeserver of the session with [clientSecret] advertises; null if nothing. */
    fun setAdvertisedServer(clientSecret: String, advertisedServer: AdvertisedPushServer?)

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
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also { migrate(it) }
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private val registrations: MutableStateFlow<List<BuiltInPushRegistration>> by lazy {
        MutableStateFlow(readRegistrations())
    }
    override val registrationsFlow: StateFlow<List<BuiltInPushRegistration>>
        get() = registrations.asStateFlow()

    override fun getChosenServerUrl(): String? {
        return sharedPreferences.getString(KEY_CHOSEN_SERVER_URL, null)
    }

    override fun setChosenServerUrl(serverUrl: String?) {
        sharedPreferences.edit {
            if (serverUrl == null) remove(KEY_CHOSEN_SERVER_URL) else putString(KEY_CHOSEN_SERVER_URL, serverUrl)
        }
    }

    override fun getAdvertisedServer(clientSecret: String): AdvertisedPushServer? {
        val stored = sharedPreferences.getString(KEY_ADVERTISED_SERVER + clientSecret, null) ?: return null
        return runCatchingExceptions { json.decodeFromString<AdvertisedPushServer>(stored) }.getOrNull()
    }

    override fun setAdvertisedServer(clientSecret: String, advertisedServer: AdvertisedPushServer?) {
        sharedPreferences.edit {
            if (advertisedServer == null) {
                remove(KEY_ADVERTISED_SERVER + clientSecret)
            } else {
                putString(KEY_ADVERTISED_SERVER + clientSecret, json.encodeToString(advertisedServer))
            }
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

    /**
     * Version 1 kept a single server, [KEY_LEGACY_SERVER_URL], which only the user could set, and
     * only to a server other than the default one: it is the server the user picked.
     */
    private fun migrate(sharedPreferences: SharedPreferences) {
        if (sharedPreferences.getInt(KEY_VERSION, 1) >= VERSION) return
        sharedPreferences.edit {
            sharedPreferences.getString(KEY_LEGACY_SERVER_URL, null)?.let { putString(KEY_CHOSEN_SERVER_URL, it) }
            remove(KEY_LEGACY_SERVER_URL)
            putInt(KEY_VERSION, VERSION)
        }
    }

    private companion object {
        const val PREFS_NAME = "lattice_builtin_push"
        const val VERSION = 2
        const val KEY_VERSION = "version"
        const val KEY_LEGACY_SERVER_URL = "server_url"
        const val KEY_CHOSEN_SERVER_URL = "chosen_server_url"
        const val KEY_ADVERTISED_SERVER = "advertised_server_"
        const val KEY_REGISTRATIONS = "registrations"
        const val KEY_DISTRIBUTOR = "distributor_"
        const val KEY_LAST_MESSAGE_ID = "last_message_id_"
    }
}
