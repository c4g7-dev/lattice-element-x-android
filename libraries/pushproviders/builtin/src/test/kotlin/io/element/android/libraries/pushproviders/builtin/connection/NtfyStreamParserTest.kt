/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin.connection

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class NtfyStreamParserTest {
    private val parser = NtfyStreamParser()

    @Test
    fun `open event of one topic`() {
        // As in ntfy's documentation, https://docs.ntfy.sh/subscribe/api/#json-message-format
        val event = parser.parse("""{"id":"SLiKI64DOt","time":1635528757,"event":"open","topic":"mytopic"}""")
        assertThat(event).isEqualTo(NtfyEvent.Open(listOf("mytopic")))
    }

    @Test
    fun `open event of several topics`() {
        // ntfy sends back the topics of the request, comma-separated (model.NewOpenMessage(topicsStr)).
        val event = parser.parse("""{"id":"hQx5xxZ4oT8B","time":1765000000,"expires":1765043200,"event":"open","topic":"upAbCdEf123456,upGhIjKl789012"}""")
        assertThat(event).isEqualTo(NtfyEvent.Open(listOf("upAbCdEf123456", "upGhIjKl789012")))
    }

    @Test
    fun `keepalive event`() {
        val event = parser.parse("""{"id":"DGUDShMCsc","time":1635528787,"event":"keepalive","topic":"mytopic"}""")
        assertThat(event).isEqualTo(NtfyEvent.Keepalive)
    }

    @Test
    fun `message event with text`() {
        val event = parser.parse("""{"id":"hwQ2YpKdmg","time":1635528741,"event":"message","topic":"mytopic","message":"Disk full"}""")
        assertThat(event).isInstanceOf(NtfyEvent.Message::class.java)
        event as NtfyEvent.Message
        assertThat(event.id).isEqualTo("hwQ2YpKdmg")
        assertThat(event.time).isEqualTo(1_635_528_741)
        assertThat(event.topic).isEqualTo("mytopic")
        assertThat(event.body.decodeToString()).isEqualTo("Disk full")
    }

    @Test
    fun `message event with a Matrix push, as ntfy's Matrix gateway publishes it`() {
        val line = """{"id":"r7EdWBg4pXDk","time":1765000123,"expires":1765043323,"event":"message","topic":"upAbCdEf123456",""" +
            """"message":"{\"notification\":{\"event_id\":\"$AN_EVENT_ID\",\"room_id\":\"!aRoomId:example.org\",""" +
            """\"counts\":{\"unread\":2},\"prio\":\"high\",\"devices\":[{\"app_id\":\"io.element.android\",""" +
            """\"pushkey\":\"https://ntfy.sh/upAbCdEf123456?up=1\",\"pushkey_ts\":1765000000,""" +
            """\"data\":{\"cs\":\"aClientSecret\",\"format\":\"event_id_only\"},\"tweaks\":{}}]}}"}"""
        val event = parser.parse(line) as NtfyEvent.Message
        assertThat(event.topic).isEqualTo("upAbCdEf123456")
        assertThat(event.body.decodeToString()).startsWith("""{"notification":{"event_id":"$AN_EVENT_ID","room_id":"!aRoomId:example.org",""")
        assertThat(event.body.decodeToString()).endsWith("""{"cs":"aClientSecret","format":"event_id_only"},"tweaks":{}}]}}""")
    }

    @Test
    fun `message event in base64, as ntfy sends a body which is not valid UTF-8`() {
        val event = parser.parse(
            """{"id":"p1aWfEmkpd7J","time":1765000200,"event":"message","topic":"upAbCdEf123456","message":"AP8BAg==","encoding":"base64"}"""
        ) as NtfyEvent.Message
        assertThat(event.body.toList()).containsExactly(0x00.toByte(), 0xFF.toByte(), 0x01.toByte(), 0x02.toByte()).inOrder()
    }

    @Test
    fun `message event with an unknown encoding or broken base64 is invalid`() {
        assertThat(
            parser.parse("""{"id":"p1aWfEmkpd7J","time":1765000200,"event":"message","topic":"upAbCdEf123456","message":"x","encoding":"gzip"}""")
        ).isEqualTo(NtfyEvent.Invalid)
        assertThat(
            parser.parse("""{"id":"p1aWfEmkpd7J","time":1765000200,"event":"message","topic":"upAbCdEf123456","message":"%%%","encoding":"base64"}""")
        ).isEqualTo(NtfyEvent.Invalid)
    }

    @Test
    fun `message event without id or topic is invalid`() {
        assertThat(parser.parse("""{"time":1765000200,"event":"message","topic":"upAbCdEf123456","message":"x"}""")).isEqualTo(NtfyEvent.Invalid)
        assertThat(parser.parse("""{"id":"p1aWfEmkpd7J","time":1765000200,"event":"message","message":"x"}""")).isEqualTo(NtfyEvent.Invalid)
    }

    @Test
    fun `other events are recognised and ignored`() {
        assertThat(parser.parse("""{"id":"a1b2c3d4e5f6","time":1765000300,"event":"poll_request","topic":"upAbCdEf123456","message":"New message"}"""))
            .isEqualTo(NtfyEvent.Other("poll_request"))
        assertThat(parser.parse("""{"id":"a1b2c3d4e5f6","time":1765000300,"event":"message_delete","topic":"upAbCdEf123456"}"""))
            .isEqualTo(NtfyEvent.Other("message_delete"))
    }

    @Test
    fun `a line which is not an event is invalid`() {
        assertThat(parser.parse("not json")).isEqualTo(NtfyEvent.Invalid)
        assertThat(parser.parse("""{"code":42901,"http":429,"error":"limit reached: too many requests"}""")).isEqualTo(NtfyEvent.Invalid)
        assertThat(parser.parse("[]")).isEqualTo(NtfyEvent.Invalid)
    }

    private companion object {
        const val AN_EVENT_ID = "\$anEventId"
    }
}
