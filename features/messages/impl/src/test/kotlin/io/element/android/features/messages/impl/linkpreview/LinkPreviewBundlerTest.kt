/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.linkpreview

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.media.FakeMatrixMediaLoader
import io.element.android.libraries.preferences.api.store.LinkPreviewSettings
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class LinkPreviewBundlerTest {
    private val openGraph = """
        {"og:title":"A walk along the harbour","og:site_name":"Example News","og:image":"mxc://example.org/picture",
         "og:image:width":1200,"og:image:height":630,"og:image:type":"image/jpeg","matrix:image:size":3}
    """.trimIndent()

    @Test
    fun `in an unencrypted room, the homeserver's preview and its picture as they are`() = runTest {
        val bundler = createBundler(FakeMatrixClient().apply { getUrlPreviewLambda = { Result.success(openGraph) } })
        val entry = entriesOf(bundler.preparedBundleFor("Look: https://example.org/a", null, isEncrypted = false)).single()
        assertThat(entry.string("matched_url")).isEqualTo("https://example.org/a")
        assertThat(entry.string("og:title")).isEqualTo("A walk along the harbour")
        assertThat(entry.string("og:site_name")).isEqualTo("Example News")
        assertThat(entry.string("og:image")).isEqualTo("mxc://example.org/picture")
        assertThat(entry.string("og:image:width")).isEqualTo("1200")
        assertThat(entry.string("og:image:height")).isEqualTo("630")
        assertThat(entry.string("og:image:type")).isEqualTo("image/jpeg")
        assertThat(entry.containsKey("beeper:image:encryption")).isFalse()
        // Read back as the timeline reads it.
        val parsed = LinkPreviewParser.bundledIn("""{"content":${bundler.readyBundleFor("https://example.org/a", null, false)}}""")
        assertThat(parsed.single().image?.source).isEqualTo(MediaSource("mxc://example.org/picture"))
    }

    @Test
    fun `in an encrypted room, the picture is encrypted and uploaded again`() = runTest {
        val plain = byteArrayOf(1, 2, 3)
        val client = FakeMatrixClient(matrixMediaLoader = loaderOf(Result.success(plain))).apply {
            getUrlPreviewLambda = { Result.success(openGraph) }
            givenUploadMediaResult(Result.success("mxc://example.org/encrypted"))
        }
        val bundle = createBundler(client).preparedBundleFor("Look: https://example.org/a", null, isEncrypted = true)
        val entry = entriesOf(bundle).single()
        assertThat(entry.containsKey("og:image")).isFalse()
        val file = entry["beeper:image:encryption"]!!.jsonObject
        assertThat(file.string("url")).isEqualTo("mxc://example.org/encrypted")
        assertThat(file.string("v")).isEqualTo("v2")
        assertThat(file["key"]!!.jsonObject.string("alg")).isEqualTo("A256CTR")
        assertThat(file.string("iv")).isNotEmpty()
        assertThat(file["hashes"]!!.jsonObject.string("sha256")).isNotEmpty()
        assertThat(entry.string("matrix:image:size")).isEqualTo("3")
        // Read back as the timeline reads it: an encrypted picture.
        val image = LinkPreviewParser.bundledIn("""{"content":$bundle}""").single().image!!
        assertThat(image.isEncrypted).isTrue()
        assertThat(image.source.safeUrl).isEqualTo("mxc://example.org/encrypted")
    }

    @Test
    fun `in an encrypted room, a picture that cannot be loaded is left out`() = runTest {
        val client = FakeMatrixClient(matrixMediaLoader = loaderOf(Result.failure(IllegalStateException()))).apply {
            getUrlPreviewLambda = { Result.success(openGraph) }
        }
        val entry = entriesOf(createBundler(client).preparedBundleFor("https://example.org/a", null, isEncrypted = true)).single()
        assertThat(entry.string("og:title")).isEqualTo("A walk along the harbour")
        assertThat(entry.containsKey("og:image")).isFalse()
        assertThat(entry.containsKey("beeper:image:encryption")).isFalse()
    }

    @Test
    fun `links without a preview are left out, and with none there is nothing to send`() = runTest {
        val client = FakeMatrixClient().apply {
            getUrlPreviewLambda = { url -> Result.success(if (url.endsWith("a")) openGraph else null) }
        }
        val bundler = createBundler(client)
        assertThat(entriesOf(bundler.preparedBundleFor("https://example.org/a https://example.org/b", null, false)).map { it.string("matched_url") })
            .containsExactly("https://example.org/a")
        assertThat(bundler.preparedBundleFor("https://example.org/b", null, false)).isNull()
    }

    @Test
    fun `no links, or the setting off, nothing is asked`() = runTest {
        val client = FakeMatrixClient().apply { getUrlPreviewLambda = { error("Not asked") } }
        assertThat(createBundler(client).preparedBundleFor("No link here", null, false)).isNull()
        val off = InMemorySessionPreferencesStore(linkPreviewSettings = LinkPreviewSettings(sendPreviews = false))
        assertThat(createBundler(client, off).preparedBundleFor("https://example.org/a", null, false)).isNull()
    }

    @Test
    fun `at sending, nothing is asked, and a link not looked up yet is named alone beside the previews that are ready`() = runTest {
        var asked = 0
        val client = FakeMatrixClient().apply {
            getUrlPreviewLambda = {
                asked++
                Result.success(openGraph)
            }
        }
        val bundler = createBundler(client)
        bundler.prepare("https://example.org/a", null, isEncrypted = false)
        assertThat(asked).isEqualTo(1)

        val entries = entriesOf(bundler.readyBundleFor("https://example.org/a and https://example.org/new", null, isEncrypted = false))
        assertThat(asked).isEqualTo(1)
        assertThat(entries.map { it.string("matched_url") }).containsExactly("https://example.org/a", "https://example.org/new").inOrder()
        assertThat(entries[0].string("og:title")).isEqualTo("A walk along the harbour")
        // The readers' apps look this one up by their own rules
        assertThat(entries[1].keys).containsExactly("matched_url")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `at sending, with no preview ready, the message goes as it is`() = runTest {
        val client = FakeMatrixClient().apply { getUrlPreviewLambda = { error("Not asked at sending") } }
        val bundler = createBundler(client)
        // Let the settings be read, as they are long before anything is sent
        runCurrent()
        assertThat(bundler.readyBundleFor("Look: https://example.org/a", null, isEncrypted = false)).isNull()
        assertThat(bundler.readyBundleFor("Look: https://example.org/a", null, isEncrypted = true)).isNull()
    }

    @Test
    fun `in an encrypted room, a preview whose picture is not uploaded yet goes without it`() = runTest {
        val client = FakeMatrixClient().apply { getUrlPreviewLambda = { Result.success(openGraph) } }
        val bundler = createBundler(client)
        // Looked up for an unencrypted room: no encrypted copy of the picture was made
        bundler.prepare("https://example.org/a", null, isEncrypted = false)
        val entry = entriesOf(bundler.readyBundleFor("https://example.org/a", null, isEncrypted = true)).single()
        assertThat(entry.string("og:title")).isEqualTo("A walk along the harbour")
        assertThat(entry.containsKey("og:image")).isFalse()
        assertThat(entry.containsKey("beeper:image:encryption")).isFalse()
    }

    @Test
    fun `in an encrypted room, a picture is encrypted and uploaded once, and one that failed is tried again`() = runTest {
        val plain = byteArrayOf(1, 2, 3)
        var loads = 0
        var fail = true
        val loader = object : MatrixMediaLoader by FakeMatrixMediaLoader() {
            override suspend fun loadMediaContent(source: MediaSource): Result<ByteArray> {
                loads++
                return if (fail) Result.failure(IllegalStateException()) else Result.success(plain)
            }
        }
        val client = FakeMatrixClient(matrixMediaLoader = loader).apply {
            getUrlPreviewLambda = { Result.success(openGraph) }
            givenUploadMediaResult(Result.success("mxc://example.org/encrypted"))
        }
        val bundler = createBundler(client)
        bundler.prepare("https://example.org/a", null, isEncrypted = true)
        assertThat(entriesOf(bundler.readyBundleFor("https://example.org/a", null, true)).single().containsKey("beeper:image:encryption")).isFalse()
        fail = false
        bundler.prepare("https://example.org/a ", null, isEncrypted = true)
        bundler.prepare("https://example.org/a !", null, isEncrypted = true)
        assertThat(loads).isEqualTo(2)
        val file = entriesOf(bundler.readyBundleFor("https://example.org/a", null, true)).single()["beeper:image:encryption"]!!.jsonObject
        assertThat(file.string("url")).isEqualTo("mxc://example.org/encrypted")
    }

    /** What used to be sent: the previews made, then the bundle. */
    private suspend fun LinkPreviewBundler.preparedBundleFor(body: String, htmlBody: String?, isEncrypted: Boolean): String? {
        prepare(body, htmlBody, isEncrypted)
        return readyBundleFor(body, htmlBody, isEncrypted)
    }

    private fun TestScope.createBundler(
        client: FakeMatrixClient,
        store: InMemorySessionPreferencesStore = InMemorySessionPreferencesStore(),
    ) = DefaultLinkPreviewBundler(
        matrixClient = client,
        repository = LinkPreviewRepository(client, store, backgroundScope),
        dispatchers = testCoroutineDispatchers(),
    )

    private fun loaderOf(result: Result<ByteArray>): MatrixMediaLoader = object : MatrixMediaLoader by FakeMatrixMediaLoader() {
        override suspend fun loadMediaContent(source: MediaSource): Result<ByteArray> = result
    }

    private fun entriesOf(bundle: String?): List<JsonObject> {
        val content = Json.parseToJsonElement(bundle!!).jsonObject
        return content["com.beeper.linkpreviews"]!!.jsonArray.map { it.jsonObject }
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.content
}
