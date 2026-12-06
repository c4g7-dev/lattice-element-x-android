/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.welcome

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Test

class LatticeWelcomeSeenContentTest {
    @Test
    fun `the spaces seen are the keys of spaces`() {
        val content = """{"spaces": {"!space:example.org": 1764950000000, "!other:example.org": 1764950001000}}"""
        assertThat(LatticeWelcomeSeenContent.seenSpaceIds(content)).containsExactly("!space:example.org", "!other:example.org")
    }

    @Test
    fun `a missing or invalid content is empty`() {
        listOf(null, "", "not json", "[]", "42", "{}", """{"spaces": null}""", """{"spaces": ["!space:example.org"]}""").forEach { content ->
            assertThat(LatticeWelcomeSeenContent.seenSpaceIds(content)).isEmpty()
        }
    }

    @Test
    fun `a writer adds its keys`() {
        val written = LatticeWelcomeSeenContent.withSeen(null, mapOf("!space:example.org" to 1_764_950_000_000))
        assertThat(parse(written)).isEqualTo(parse("""{"spaces": {"!space:example.org": 1764950000000}}"""))
    }

    @Test
    fun `a writer keeps every other key`() {
        val content = """{"spaces": {"!desktop:example.org": 1, "!both:example.org": 2}, "version": 3, "other": {"a": [1, 2]}}"""
        val written = LatticeWelcomeSeenContent.withSeen(content, mapOf("!phone:example.org" to 10L, "!both:example.org" to 20L))
        assertThat(parse(written)).isEqualTo(
            parse("""{"spaces": {"!desktop:example.org": 1, "!both:example.org": 2, "!phone:example.org": 10}, "version": 3, "other": {"a": [1, 2]}}""")
        )
        assertThat(LatticeWelcomeSeenContent.seenSpaceIds(written)).containsExactly("!desktop:example.org", "!both:example.org", "!phone:example.org")
    }

    @Test
    fun `an invalid content or spaces is written anew`() {
        assertThat(parse(LatticeWelcomeSeenContent.withSeen("not json", mapOf("!space:example.org" to 1L))))
            .isEqualTo(parse("""{"spaces": {"!space:example.org": 1}}"""))
        assertThat(parse(LatticeWelcomeSeenContent.withSeen("""{"spaces": [1], "keep": true}""", mapOf("!space:example.org" to 1L))))
            .isEqualTo(parse("""{"spaces": {"!space:example.org": 1}, "keep": true}"""))
    }

    private fun parse(json: String) = Json.parseToJsonElement(json) as JsonObject
}
