/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class InMemoryBuiltInPushStore(
    private var chosenServerUrl: String? = null,
    advertisedServers: Map<String, AdvertisedPushServer> = emptyMap(),
    registrations: List<BuiltInPushRegistration> = emptyList(),
) : BuiltInPushStore {
    private val registrations = MutableStateFlow(registrations)
    private val advertisedServers = advertisedServers.toMutableMap()
    private val distributorValues = mutableMapOf<UserId, String?>()
    private val lastMessageIds = mutableMapOf<String, String>()

    override val registrationsFlow: StateFlow<List<BuiltInPushRegistration>> = this.registrations

    override fun getChosenServerUrl(): String? = chosenServerUrl

    override fun setChosenServerUrl(serverUrl: String?) {
        chosenServerUrl = serverUrl
    }

    override fun getAdvertisedServer(clientSecret: String): AdvertisedPushServer? = advertisedServers[clientSecret]

    override fun setAdvertisedServer(clientSecret: String, advertisedServer: AdvertisedPushServer?) {
        if (advertisedServer == null) advertisedServers.remove(clientSecret) else advertisedServers[clientSecret] = advertisedServer
    }

    override fun getRegistration(clientSecret: String) = registrations.value.find { it.clientSecret == clientSecret }

    override fun getRegistrationForTopic(serverUrl: String, topic: String) = registrations.value.find { it.serverUrl == serverUrl && it.topic == topic }

    override fun saveRegistration(registration: BuiltInPushRegistration) {
        registrations.value = registrations.value.filterNot { it.clientSecret == registration.clientSecret } + registration
    }

    override fun removeRegistration(clientSecret: String) {
        registrations.value = registrations.value.filterNot { it.clientSecret == clientSecret }
    }

    override fun getDistributorValue(userId: UserId): String? = distributorValues[userId]

    override fun setDistributorValue(userId: UserId, value: String?) {
        distributorValues[userId] = value
    }

    override fun getLastMessageId(serverUrl: String): String? = lastMessageIds[serverUrl]

    override fun setLastMessageId(serverUrl: String, messageId: String) {
        lastMessageIds[serverUrl] = messageId
    }
}
