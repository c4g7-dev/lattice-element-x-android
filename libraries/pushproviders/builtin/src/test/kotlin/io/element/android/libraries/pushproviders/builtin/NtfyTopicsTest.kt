/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NtfyTopicsTest {
    @Test
    fun `new topics are UnifiedPush topics for ntfy, random and different`() {
        val topics = (1..100).map { NtfyTopics.newTopic() }
        topics.forEach { topic ->
            // ntfy's isUnifiedPushTopic: "up" and 12 more characters
            assertThat(topic).hasLength(14)
            assertThat(topic).startsWith("up")
            assertThat(topic).matches("[A-Za-z0-9]+")
            assertThat(NtfyTopics.isValidTopic(topic)).isTrue()
        }
        assertThat(topics.toSet()).hasSize(100)
    }

    @Test
    fun `isValidTopic rejects other topics`() {
        assertThat(NtfyTopics.isValidTopic("mytopic")).isFalse()
        assertThat(NtfyTopics.isValidTopic("upAbCdEf12345")).isFalse()
        assertThat(NtfyTopics.isValidTopic("upAbCdEf1234567")).isFalse()
        assertThat(NtfyTopics.isValidTopic("upAbCdEf12345_")).isFalse()
        assertThat(NtfyTopics.isValidTopic("xxAbCdEf123456")).isFalse()
    }

    @Test
    fun `endpoint asks ntfy for UnifiedPush handling`() {
        assertThat(NtfyTopics.endpoint("https://ntfy.sh", "upAbCdEf123456")).isEqualTo("https://ntfy.sh/upAbCdEf123456?up=1")
    }

    @Test
    fun `normalizeServerUrl keeps the address in one form`() {
        assertThat(NtfyTopics.normalizeServerUrl("https://ntfy.sh")).isEqualTo("https://ntfy.sh")
        assertThat(NtfyTopics.normalizeServerUrl(" https://ntfy.sh/ ")).isEqualTo("https://ntfy.sh")
        assertThat(NtfyTopics.normalizeServerUrl("ntfy.example.org")).isEqualTo("https://ntfy.example.org")
        assertThat(NtfyTopics.normalizeServerUrl("HTTPS://Ntfy.Example.org:443/")).isEqualTo("https://ntfy.example.org")
        assertThat(NtfyTopics.normalizeServerUrl("http://192.168.1.10:8080")).isEqualTo("http://192.168.1.10:8080")
        assertThat(NtfyTopics.normalizeServerUrl("https://example.org/ntfy/")).isEqualTo("https://example.org/ntfy")
    }

    @Test
    fun `normalizeServerUrl rejects what is not a server address`() {
        assertThat(NtfyTopics.normalizeServerUrl("")).isNull()
        assertThat(NtfyTopics.normalizeServerUrl("not a url")).isNull()
        assertThat(NtfyTopics.normalizeServerUrl("ftp://example.org")).isNull()
        assertThat(NtfyTopics.normalizeServerUrl("https://user:secret@example.org")).isNull()
        assertThat(NtfyTopics.normalizeServerUrl("https://example.org/?x=1")).isNull()
        assertThat(NtfyTopics.normalizeServerUrl("https://example.org/#x")).isNull()
    }
}
