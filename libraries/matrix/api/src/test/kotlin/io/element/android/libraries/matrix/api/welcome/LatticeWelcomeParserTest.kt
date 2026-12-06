/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.welcome

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.state.RawStateEvent
import io.element.android.libraries.matrix.api.welcome.LatticeWelcomeParser.SPACE_CHILD_EVENT_TYPE
import org.junit.Test

class LatticeWelcomeParserTest {
    private val rules = RoomId("!rules:example.org")
    private val hello = RoomId("!hello:example.org")
    private val builds = RoomId("!builds:example.org")

    private fun channelsOf(vararg entries: String) =
        LatticeWelcomeParser.parse("""{"enabled": true, "channels": [${entries.joinToString(",")}]}""")!!.channels

    private fun descriptionOf(description: String) =
        LatticeWelcomeParser.parse("""{"enabled": true, "description": ${quoted(description)}}""")!!.description

    private fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

    @Test
    fun `the example of the spec is read in order`() {
        val welcome = LatticeWelcomeParser.parse(
            """
            {
              "enabled": true,
              "description": "A harbour for people who build weather stations. Say hi, then show us yours.",
              "channels": [
                { "room_id": "!rules:example.org", "title": "Read the rules", "emoji": "📜" },
                { "room_id": "!hello:example.org", "title": "Say hello", "emoji": "👋" },
                { "room_id": "!builds:example.org", "title": "Show your station" }
              ]
            }
            """.trimIndent()
        )
        assertThat(welcome).isEqualTo(
            LatticeWelcome(
                description = "A harbour for people who build weather stations. Say hi, then show us yours.",
                channels = listOf(
                    LatticeWelcomeChannel(roomId = rules, title = "Read the rules", emoji = "📜"),
                    LatticeWelcomeChannel(roomId = hello, title = "Say hello", emoji = "👋"),
                    LatticeWelcomeChannel(roomId = builds, title = "Show your station", emoji = null),
                ),
            )
        )
    }

    @Test
    fun `enabled must be true`() {
        listOf(
            null,
            "",
            "not json",
            "[]",
            "{}",
            """{"description": "Hi"}""",
            """{"enabled": false, "description": "Hi"}""",
            """{"enabled": "true", "description": "Hi"}""",
            """{"enabled": 1, "description": "Hi"}""",
            """{"enabled": null, "description": "Hi"}""",
            """{"enabled": [true], "description": "Hi"}""",
            """{"enabled": {}, "description": "Hi"}""",
        ).forEach { content ->
            assertThat(LatticeWelcomeParser.parse(content)).isNull()
        }
        assertThat(LatticeWelcomeParser.parse("""{"enabled": true, "description": "Hi"}""")?.description).isEqualTo("Hi")
    }

    @Test
    fun `turned off, the rest is there but nothing is shown`() {
        val content = """{"enabled": false, "description": "Hi", "channels": [{"room_id": "!hello:example.org", "title": "Say hello"}]}"""
        assertThat(LatticeWelcomeParser.parse(content)).isNull()
    }

    @Test
    fun `enabled with nothing in it has nothing to show`() {
        val welcome = LatticeWelcomeParser.parse("""{"enabled": true}""")!!
        assertThat(welcome.description).isNull()
        assertThat(welcome.channels).isEmpty()
        assertThat(welcome.hasSomethingToShow).isFalse()
        assertThat(LatticeWelcomeParser.parse("""{"enabled": true, "description": "  \n ", "channels": [{"title": "No room"}]}""")!!.hasSomethingToShow)
            .isFalse()
    }

    @Test
    fun `the description is trimmed and keeps its line breaks`() {
        assertThat(descriptionOf("  Welcome!\n\nSay hi.  \n")).isEqualTo("Welcome!\n\nSay hi.")
        assertThat(descriptionOf("   ")).isNull()
        assertThat(descriptionOf("")).isNull()
        assertThat(descriptionOf("<b>Not</b> **markdown**")).isEqualTo("<b>Not</b> **markdown**")
    }

    @Test
    fun `a description that is not a string is none`() {
        listOf("42", "true", "null", "[\"Hi\"]", "{\"text\": \"Hi\"}").forEach { value ->
            val welcome = LatticeWelcomeParser.parse("""{"enabled": true, "description": $value}""")!!
            assertThat(welcome.description).isNull()
        }
    }

    @Test
    fun `the description is cut at 300 characters with an ellipsis`() {
        val exactly = "a".repeat(300)
        assertThat(descriptionOf(exactly)).isEqualTo(exactly)
        assertThat(descriptionOf("  $exactly  ")).isEqualTo(exactly)
        val longer = "b".repeat(299) + "cd"
        assertThat(descriptionOf(longer)).isEqualTo("b".repeat(299) + "c…")
        assertThat(descriptionOf("x".repeat(1000))).hasLength(301)
    }

    @Test
    fun `the description is not cut in the middle of a character`() {
        // 299 letters, then an emoji of two UTF-16 units across the 300th and the 301st.
        val description = "a".repeat(299) + "😀" + "after"
        assertThat(descriptionOf(description)).isEqualTo("a".repeat(299) + "…")
    }

    @Test
    fun `only the first 5 valid channels are kept`() {
        val entries = (1..7).map { """{"room_id": "!room$it:example.org", "title": "Room $it"}""" }
        assertThat(channelsOf(*entries.toTypedArray()).map { it.title })
            .containsExactly("Room 1", "Room 2", "Room 3", "Room 4", "Room 5")
            .inOrder()
    }

    @Test
    fun `invalid entries do not count towards the 5`() {
        val channels = channelsOf(
            """{"room_id": "!room1:example.org", "title": "Room 1"}""",
            """{"room_id": "#alias:example.org", "title": "An alias"}""",
            """{"room_id": "!room2:example.org", "title": ""}""",
            """"!room3:example.org"""",
            """{"room_id": "!room4:example.org", "title": "Room 4"}""",
            """{"room_id": "!room5:example.org", "title": "Room 5"}""",
            """{"room_id": "!room6:example.org", "title": "Room 6"}""",
            """{"room_id": "!room7:example.org", "title": "Room 7"}""",
            """{"room_id": "!room8:example.org", "title": "Room 8"}""",
        )
        assertThat(channels.map { it.title }).containsExactly("Room 1", "Room 4", "Room 5", "Room 6", "Room 7").inOrder()
    }

    @Test
    fun `a room id must be a room id`() {
        listOf(
            """{"title": "No room"}""",
            """{"room_id": null, "title": "Null"}""",
            """{"room_id": 42, "title": "A number"}""",
            """{"room_id": "", "title": "Empty"}""",
            """{"room_id": "hello:example.org", "title": "No sigil"}""",
            """{"room_id": "#hello:example.org", "title": "An alias"}""",
            """{"room_id": "@alice:example.org", "title": "A user"}""",
            """{"room_id": "!", "title": "A sigil alone"}""",
            """{"room_id": ["!hello:example.org"], "title": "An array"}""",
        ).forEach { entry ->
            assertThat(channelsOf(entry)).isEmpty()
        }
        assertThat(channelsOf("""{"room_id": "!hello:example.org", "title": "Say hello"}""").single().roomId).isEqualTo(hello)
    }

    @Test
    fun `a title is trimmed and has 1 to 40 characters`() {
        assertThat(channelsOf("""{"room_id": "!hello:example.org", "title": "  Say hello  "}""").single().title).isEqualTo("Say hello")
        val forty = "t".repeat(40)
        assertThat(channelsOf("""{"room_id": "!hello:example.org", "title": "$forty"}""").single().title).isEqualTo(forty)
        assertThat(channelsOf("""{"room_id": "!hello:example.org", "title": "  $forty  "}""").single().title).isEqualTo(forty)
        listOf(
            "\"${"t".repeat(41)}\"",
            "\"\"",
            "\"   \"",
            "null",
            "42",
            "[\"Say hello\"]",
        ).forEach { title ->
            assertThat(channelsOf("""{"room_id": "!hello:example.org", "title": $title}""")).isEmpty()
        }
    }

    @Test
    fun `the first valid entry for a room wins`() {
        val channels = channelsOf(
            """{"room_id": "!hello:example.org", "title": ""}""",
            """{"room_id": "!hello:example.org", "title": "First"}""",
            """{"room_id": "!rules:example.org", "title": "Rules"}""",
            """{"room_id": "!hello:example.org", "title": "Second", "emoji": "👋"}""",
        )
        assertThat(channels).containsExactly(
            LatticeWelcomeChannel(roomId = hello, title = "First", emoji = null),
            LatticeWelcomeChannel(roomId = rules, title = "Rules", emoji = null),
        ).inOrder()
    }

    @Test
    fun `an emoji has at most 8 characters, or is none`() {
        fun emojiOf(value: String) = channelsOf("""{"room_id": "!hello:example.org", "title": "Say hello", "emoji": $value}""").single().emoji
        assertThat(emojiOf("\"👋\"")).isEqualTo("👋")
        // A family: 8 UTF-16 units, as the desktop counts them.
        assertThat(emojiOf("\"👨‍👩‍👧\"")).isEqualTo("👨‍👩‍👧")
        assertThat(emojiOf("\"abcdefgh\"")).isEqualTo("abcdefgh")
        assertThat(emojiOf("\" 🎉 \"")).isEqualTo("🎉")
        assertThat(emojiOf("\"abcdefghi\"")).isNull()
        assertThat(emojiOf("\"👨‍👩‍👧‍👦\"")).isNull()
        assertThat(emojiOf("\"\"")).isNull()
        assertThat(emojiOf("\"  \"")).isNull()
        assertThat(emojiOf("null")).isNull()
        assertThat(emojiOf("42")).isNull()
    }

    @Test
    fun `channels that are not an array are none, and unknown fields are ignored`() {
        listOf("null", "42", "\"!hello:example.org\"", """{"room_id": "!hello:example.org", "title": "Say hello"}""").forEach { value ->
            assertThat(LatticeWelcomeParser.parse("""{"enabled": true, "description": "Hi", "channels": $value}""")!!.channels).isEmpty()
        }
        val welcome = LatticeWelcomeParser.parse(
            """{"enabled": true, "theme": "dark", "channels": [{"room_id": "!hello:example.org", "title": "Say hello", "colour": "#ff0000"}]}"""
        )!!
        assertThat(welcome.channels.single().title).isEqualTo("Say hello")
    }

    @Test
    fun `child links stand where their via is not empty`() {
        val links = LatticeWelcomeParser.childLinks(
            listOf(
                childEvent(rules, """{"via": ["example.org"]}"""),
                childEvent(hello, """{"via": ["example.org", "other.example.org"], "suggested": true}"""),
                childEvent(builds, """{"via": []}"""),
                childEvent(RoomId("!removed:example.org"), "{}"),
                childEvent(RoomId("!broken:example.org"), "not json"),
                childEvent(RoomId("!string:example.org"), """{"via": "example.org"}"""),
                RawStateEvent(type = "m.space.parent", stateKey = "!parent:example.org", contentJson = """{"via": ["example.org"]}"""),
                RawStateEvent(type = SPACE_CHILD_EVENT_TYPE, stateKey = "not a room", contentJson = """{"via": ["example.org"]}"""),
            )
        )
        assertThat(links).isEqualTo(
            mapOf(
                rules to listOf("example.org"),
                hello to listOf("example.org", "other.example.org"),
            )
        )
    }

    @Test
    fun `only the channels whose room is a child of the space are shown, with their via`() {
        val welcome = LatticeWelcome(
            description = null,
            channels = listOf(
                LatticeWelcomeChannel(roomId = rules, title = "Read the rules", emoji = "📜"),
                LatticeWelcomeChannel(roomId = hello, title = "Say hello", emoji = "👋"),
                LatticeWelcomeChannel(roomId = builds, title = "Show your station", emoji = null),
            ),
        )
        val links = LatticeWelcomeParser.childLinks(
            listOf(
                childEvent(rules, """{"via": ["example.org"]}"""),
                childEvent(hello, """{"via": []}"""),
                childEvent(RoomId("!other:example.org"), """{"via": ["example.org"]}"""),
            )
        )
        val shown = welcome.withChildLinks(links)
        assertThat(shown.channels).containsExactly(
            LatticeWelcomeChannel(roomId = rules, title = "Read the rules", emoji = "📜", via = listOf("example.org")),
        )
        assertThat(shown.hasSomethingToShow).isTrue()
        assertThat(welcome.withChildLinks(emptyMap()).hasSomethingToShow).isFalse()
        assertThat(welcome.copy(description = "Hi").withChildLinks(emptyMap()).hasSomethingToShow).isTrue()
    }

    private fun childEvent(roomId: RoomId, content: String) = RawStateEvent(type = SPACE_CHILD_EVENT_TYPE, stateKey = roomId.value, contentJson = content)
}
