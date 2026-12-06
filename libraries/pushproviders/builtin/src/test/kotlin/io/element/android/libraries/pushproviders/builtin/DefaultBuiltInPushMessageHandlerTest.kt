/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.pushproviders.builtin

import io.element.android.libraries.androidutils.json.DefaultJsonProvider
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.push.test.push.FakeFetchPushForegroundServiceManager
import io.element.android.libraries.push.test.test.FakePushHandler
import io.element.android.libraries.pushproviders.api.BadgePushData
import io.element.android.libraries.pushproviders.api.PushData
import io.element.android.libraries.pushproviders.builtin.connection.NtfyEvent
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushParser
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class DefaultBuiltInPushMessageHandlerTest : RobolectricTest() {
    private val registration = BuiltInPushRegistration(
        clientSecret = "aClientSecret",
        serverUrl = "https://ntfy.sh",
        topic = "upAbCdEf123456",
    )

    @Test
    fun `a push is handed to the push handler of the session of its topic`() = runTest {
        val handle = lambdaRecorder<PushData, String, Boolean> { _, _ -> true }
        val stop = lambdaRecorder<Boolean> { true }
        val handler = createHandler(
            pushHandler = FakePushHandler(handleResult = handle),
            fetchPushForegroundServiceManager = FakeFetchPushForegroundServiceManager(unlock = stop),
        )
        handler.handle("https://ntfy.sh", aMessage(MATRIX_PUSH))
        handle.assertions().isCalledOnce().with(
            value(PushData(eventId = AN_EVENT_ID, roomId = A_ROOM_ID, unread = 2, clientSecret = "aClientSecret")),
            value("Lattice - aClientSecret"),
        )
        // The push handler stops the service once the notification is shown.
        stop.assertions().isNeverCalled()
    }

    @Test
    fun `a badge push is handed over as one`() = runTest {
        val handleBadge = lambdaRecorder<BadgePushData, String, Unit> { _, _ -> }
        val handler = createHandler(pushHandler = FakePushHandler(handleBadgeResult = handleBadge))
        handler.handle("https://ntfy.sh", aMessage("""{"notification":{"counts":{"unread":0},"devices":[]}}"""))
        handleBadge.assertions().isCalledOnce()
    }

    @Test
    fun `an invalid push is reported as such`() = runTest {
        val handleInvalid = lambdaRecorder<String, String, Unit> { _, _ -> }
        val handler = createHandler(pushHandler = FakePushHandler(handleInvalidResult = handleInvalid))
        handler.handle("https://ntfy.sh", aMessage("not a push"))
        handleInvalid.assertions().isCalledOnce().with(value("Lattice - aClientSecret"), value("not a push"))
    }

    @Test
    fun `a push for a topic no session uses is ignored`() = runTest {
        // The fake push handler fails if called.
        val handler = createHandler(pushHandler = FakePushHandler())
        handler.handle("https://ntfy.sh", aMessage(MATRIX_PUSH, topic = "upGhIjKl789012"))
        handler.handle("https://ntfy.example.org", aMessage(MATRIX_PUSH))
    }

    private fun aMessage(body: String, topic: String = registration.topic) = NtfyEvent.Message(
        id = "hwQ2YpKdmg",
        time = 1_765_000_100,
        topic = topic,
        body = body.encodeToByteArray(),
    )

    private fun createHandler(
        pushHandler: FakePushHandler,
        fetchPushForegroundServiceManager: FakeFetchPushForegroundServiceManager = FakeFetchPushForegroundServiceManager(),
    ) = DefaultBuiltInPushMessageHandler(
        context = RuntimeEnvironment.getApplication(),
        store = InMemoryBuiltInPushStore(registrations = listOf(registration)),
        pushParser = UnifiedPushParser(DefaultJsonProvider()),
        pushHandler = pushHandler,
        fetchPushForegroundServiceManager = fetchPushForegroundServiceManager,
    )

    private companion object {
        val MATRIX_PUSH = """{"notification":{"event_id":"$AN_EVENT_ID","room_id":"$A_ROOM_ID","counts":{"unread":2},""" +
            """"prio":"high","devices":[{"app_id":"io.element.android","pushkey":"https://ntfy.sh/upAbCdEf123456?up=1",""" +
            """"data":{"cs":"aClientSecret","format":"event_id_only"}}]}}"""
    }
}
