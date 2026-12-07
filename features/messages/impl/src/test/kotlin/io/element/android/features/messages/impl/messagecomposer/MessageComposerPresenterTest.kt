/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.features.messages.impl.messagecomposer

import android.net.Uri
import androidx.compose.runtime.remember
import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import im.vector.app.features.analytics.plan.Composer
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.features.location.api.LocationService
import io.element.android.features.location.test.FakeLocationService
import io.element.android.features.messages.api.timeline.TextPillificator
import io.element.android.features.messages.impl.FakeMessagesNavigator
import io.element.android.features.messages.impl.MessagesNavigator
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.features.messages.impl.draft.ComposerDraftService
import io.element.android.features.messages.impl.draft.FakeComposerDraftService
import io.element.android.features.messages.impl.linkpreview.DefaultLinkPreviewBundler
import io.element.android.features.messages.impl.linkpreview.FakeLinkPreviewBundler
import io.element.android.features.messages.impl.linkpreview.LinkPreviewBundler
import io.element.android.features.messages.impl.linkpreview.LinkPreviewRepository
import io.element.android.features.messages.impl.messagecomposer.suggestions.SuggestionsProcessor
import io.element.android.features.messages.impl.timeline.TimelineController
import io.element.android.features.messages.impl.utils.FakeMentionSpanFormatter
import io.element.android.features.messages.test.timeline.FakeTextPillificator
import io.element.android.features.share.api.ShareIntentData
import io.element.android.features.share.api.SharedMediaInbox
import io.element.android.features.share.api.UriToShare
import io.element.android.features.share.test.FakeSharedMediaInbox
import io.element.android.libraries.androidutils.file.TemporaryUriDeleter
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.emoji.api.picker.EmojiPickerPresenter
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.emoji.api.recentemojis.EmptyGetRecentEmojis
import io.element.android.libraries.emoji.test.FakeEmojiPickerState
import io.element.android.libraries.emoji.test.fakeEmojiPickerPresenter
import io.element.android.libraries.emoji.test.fakeEmojiPickerPresenterFactory
import io.element.android.libraries.featureflag.api.FeatureFlags
import io.element.android.libraries.featureflag.test.FakeFeatureFlagService
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.media.FileInfo
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.VideoInfo
import io.element.android.libraries.matrix.api.permalink.PermalinkBuilder
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.RoomMembersState
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.api.timeline.MsgType
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.TimelineException
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import io.element.android.libraries.matrix.test.ANOTHER_MESSAGE
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_CAPTION
import io.element.android.libraries.matrix.test.A_MESSAGE
import io.element.android.libraries.matrix.test.A_REPLY
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.A_TRANSACTION_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.A_USER_ID_4
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.media.FakeMediaUploadHandler
import io.element.android.libraries.matrix.test.permalink.FakePermalinkBuilder
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.powerlevels.FakeRoomPermissions
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.matrix.ui.media.contentvalidation.InMemoryEventContentValidationCache
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.mediapickers.api.PickerProvider
import io.element.android.libraries.mediapickers.test.FakePickerProvider
import io.element.android.libraries.mediaupload.api.MaxUploadSizeProvider
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfig
import io.element.android.libraries.mediaupload.api.MediaPreProcessor
import io.element.android.libraries.mediaupload.api.MediaSender
import io.element.android.libraries.mediaupload.api.MediaSenderFactory
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaupload.impl.DefaultMediaSender
import io.element.android.libraries.mediaupload.test.FakeMediaOptimizationConfigProvider
import io.element.android.libraries.mediaupload.test.FakeMediaPreProcessor
import io.element.android.libraries.mediaupload.test.FakeMediaSender
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaFactory
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.permissions.test.FakePermissionsPresenter
import io.element.android.libraries.permissions.test.FakePermissionsPresenterFactory
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.push.test.notifications.conversations.FakeNotificationConversationService
import io.element.android.libraries.slashcommands.api.SlashCommand
import io.element.android.libraries.slashcommands.api.SlashCommandService
import io.element.android.libraries.slashcommands.test.FakeSlashCommandService
import io.element.android.libraries.textcomposer.mentions.MentionSpanProvider
import io.element.android.libraries.textcomposer.mentions.MentionSpanTheme
import io.element.android.libraries.textcomposer.mentions.ResolvedSuggestion
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.Suggestion
import io.element.android.libraries.textcomposer.model.SuggestionType
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.services.analytics.test.FakeAnalyticsService
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.awaitLastSequentialItem
import io.element.android.tests.testutils.fake.FakeTemporaryUriDeleter
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.assert
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.element.android.tests.testutils.waitForPredicate
import io.mockk.mockk
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import uniffi.wysiwyg_composer.MentionsState
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

class MessageComposerPresenterTest : RobolectricTest() {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val pickerProvider = FakePickerProvider().apply {
        givenResult(mockk()) // Uri is not available in JVM, so the only way to have a non-null Uri is using Mockk
    }
    private val mediaPreProcessor = FakeMediaPreProcessor()
    private val snackbarDispatcher = SnackbarDispatcher()
    private val mockMediaUrl: Uri = mockk("localMediaUri")
    private val localMediaFactory = FakeLocalMediaFactory(mockMediaUrl)
    private val analyticsService = FakeAnalyticsService()
    private val notificationConversationService = FakeNotificationConversationService()

    @Test
    fun `present - initial state`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.isFullScreen).isFalse()
            assertThat(initialState.textEditorState.messageHtml()).isEqualTo("")
            assertThat(initialState.mode).isEqualTo(MessageComposerMode.Normal)
            assertThat(initialState.isInThreadTimeline).isFalse()
            assertThat(initialState.showAttachmentSourcePicker).isFalse()
            assertThat(initialState.emojiPickerState).isEqualTo(ComposerEmojiPickerState.Hidden)
            assertThat(initialState.canShareLocation).isTrue()
            assertThat(initialState.slashCommandAction).isEqualTo(AsyncAction.Uninitialized)
        }
    }

    @Test
    fun `present - when a threadRoot is provided, isInThreadTimeline is true`() = runTest {
        val presenter = createPresenter(
            threadRoot = A_THREAD_ID,
        )
        presenter.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.mode).isEqualTo(MessageComposerMode.Normal)
            assertThat(initialState.isInThreadTimeline).isTrue()
        }
    }

    @Test
    fun `present - toggle fullscreen`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink.invoke(MessageComposerEvent.ToggleFullScreenState)
            val fullscreenState = awaitItem()
            assertThat(fullscreenState.isFullScreen).isTrue()
            fullscreenState.eventSink.invoke(MessageComposerEvent.ToggleFullScreenState)
            val notFullscreenState = awaitItem()
            assertThat(notFullscreenState.isFullScreen).isFalse()
        }
    }

    @Test
    fun `present - change message`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.textEditorState.setHtml(A_MESSAGE)
            assertThat(initialState.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)
            initialState.textEditorState.setHtml("")
            assertThat(initialState.textEditorState.messageHtml()).isEqualTo("")
        }
    }

    @Test
    fun `present - change mode to edit`() = runTest {
        val loadDraftLambda = lambdaRecorder { _: RoomId, _: ThreadId?, _: Boolean ->
            ComposerDraft(A_MESSAGE, A_MESSAGE, ComposerDraftType.NewMessage)
        }
        val updateDraftLambda = lambdaRecorder { _: RoomId, _: ThreadId?, _: ComposerDraft?, _: Boolean -> }
        val draftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
            this.saveDraftLambda = updateDraftLambda
        }
        val presenter = createPresenter(
            draftService = draftService,
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            var state = awaitFirstItem()
            val mode = anEditMode(message = ANOTHER_MESSAGE)
            state.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(mode)
            assertThat(state.textEditorState.messageHtml()).isEqualTo(ANOTHER_MESSAGE)
            state = backToNormalMode(state)
            // The message that was being edited is cleared and volatile draft is loaded
            assertThat(state.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)

            assert(loadDraftLambda)
                .isCalledExactly(2)
                .withSequence(
                    // Automatic load of draft
                    listOf(value(A_ROOM_ID), value(null), value(false)),
                    // Load of volatile draft when closing edit mode
                    listOf(value(A_ROOM_ID), value(null), value(true))
                )

            assert(updateDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), any(), value(true))
        }
    }

    @Test
    fun `present - change mode to edit caption`() = runTest {
        val loadDraftLambda = lambdaRecorder { _: RoomId, _: ThreadId?, _: Boolean ->
            ComposerDraft(A_MESSAGE, A_MESSAGE, ComposerDraftType.NewMessage)
        }
        val updateDraftLambda = lambdaRecorder { _: RoomId, _: ThreadId?, _: ComposerDraft?, _: Boolean -> }
        val draftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
            this.saveDraftLambda = updateDraftLambda
        }
        val presenter = createPresenter(
            draftService = draftService,
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            var state = awaitFirstItem()
            val mode = anEditCaptionMode(caption = A_CAPTION)
            state.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(mode)
            assertThat(state.textEditorState.messageHtml()).isEqualTo(A_CAPTION)
            state = backToNormalMode(state)
            // The caption that was being edited is cleared and volatile draft is loaded
            assertThat(state.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)

            assert(loadDraftLambda)
                .isCalledExactly(2)
                .withSequence(
                    // Automatic load of draft
                    listOf(value(A_ROOM_ID), value(null), value(false)),
                    // Load of volatile draft when closing edit mode
                    listOf(value(A_ROOM_ID), value(null), value(true))
                )
            assert(updateDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), any(), value(true))
        }
    }

    @Test
    fun `present - change mode to edit caption and send the caption`() = runTest {
        val editCaptionLambda = lambdaRecorder { _: EventOrTransactionId, _: String?, _: String? ->
            Result.success(Unit)
        }
        val timeline = FakeTimeline().apply {
            this.editCaptionLambda = editCaptionLambda
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = timeline,
            typingNoticeResult = { Result.success(Unit) }
        )
        val presenter = createPresenter(
            room = joinedRoom,
            isRichTextEditorEnabled = false,
        )
        val permalinkBuilder = FakePermalinkBuilder(permalinkForUserLambda = { Result.success("") })
        presenter.test {
            var state = awaitFirstItem()
            val mode = anEditCaptionMode(caption = A_CAPTION)
            state.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(mode)
            assertThat(state.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo(A_CAPTION)
            state.eventSink.invoke(MessageComposerEvent.SendMessage)
            val messageSentState = awaitItem()
            assertThat(messageSentState.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo("")
            waitForPredicate { analyticsService.capturedEvents.size == 1 }
            assertThat(analyticsService.capturedEvents).containsExactly(
                Composer(
                    inThread = false,
                    isEditing = true,
                    isReply = false,
                    messageType = Composer.MessageType.Text,
                )
            )
            assert(editCaptionLambda)
                .isCalledOnce()
                .with(value(AN_EVENT_ID.toEventOrTransactionId()), value(A_CAPTION), value(null))
        }
    }

    @Test
    fun `present - change mode to reply after edit`() = runTest {
        val loadDraftLambda = lambdaRecorder { _: RoomId, _: ThreadId?, _: Boolean ->
            ComposerDraft(A_MESSAGE, A_MESSAGE, ComposerDraftType.NewMessage)
        }
        val updateDraftLambda = lambdaRecorder { _: RoomId, _: ThreadId?, _: ComposerDraft?, _: Boolean -> }
        val draftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
            this.saveDraftLambda = updateDraftLambda
        }
        val presenter = createPresenter(
            draftService = draftService,
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            var state = awaitFirstItem()
            val editMode = anEditMode(message = ANOTHER_MESSAGE)
            state.eventSink.invoke(MessageComposerEvent.SetMode(editMode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(editMode)
            assertThat(state.textEditorState.messageHtml()).isEqualTo(ANOTHER_MESSAGE)

            val replyMode = aReplyMode()
            state.eventSink.invoke(MessageComposerEvent.SetMode(replyMode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(replyMode)
            assertThat(state.textEditorState.messageHtml()).isEmpty()

            assert(loadDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), value(false))

            assert(updateDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), any(), value(true))
        }
    }

    @Test
    fun `present - change mode to reply`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            var state = awaitFirstItem()
            val mode = aReplyMode()
            state.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(mode)
            assertThat(state.textEditorState.messageHtml()).isEqualTo("")
            backToNormalMode(state)
        }
    }

    @Test
    fun `present - cancel reply`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            var state = awaitFirstItem()
            val mode = aReplyMode()
            state.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(mode)
            state.textEditorState.setHtml(A_REPLY)
            state = backToNormalMode(state)

            // The message typed while replying is not cleared
            assertThat(state.textEditorState.messageHtml()).isEqualTo(A_REPLY)
        }
    }

    @Test
    fun `present - send message with rich text enabled`() = runTest {
        val presenter = createPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendMessageLambda = { _, _, _, _, _ -> Result.success(Unit) }
                },
                typingNoticeResult = { Result.success(Unit) }
            ),
            slashCommandService = FakeSlashCommandService(
                parseResult = { _, _, _ -> SlashCommand.NotACommand }
            ),
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            val initialState = awaitFirstItem()
            initialState.textEditorState.setHtml(A_MESSAGE)
            val withMessageState = awaitItem()
            assertThat(withMessageState.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)
            withMessageState.eventSink.invoke(MessageComposerEvent.SendMessage)
            val messageSentState = awaitItem()
            assertThat(messageSentState.textEditorState.messageHtml()).isEqualTo("")
            waitForPredicate { analyticsService.capturedEvents.size == 1 }
            assertThat(analyticsService.capturedEvents).containsExactly(
                Composer(
                    inThread = false,
                    isEditing = false,
                    isReply = false,
                    messageType = Composer.MessageType.Text,
                )
            )
        }
    }

    @Test
    fun `present - send message with plain text enabled`() = runTest {
        val permalinkBuilder = FakePermalinkBuilder(permalinkForUserLambda = { Result.success("") })
        val presenter = createPresenter(
            isRichTextEditorEnabled = false,
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendMessageLambda = { _, _, _, _, _ -> Result.success(Unit) }
                },
                typingNoticeResult = { Result.success(Unit) }
            ),
            slashCommandService = FakeSlashCommandService(
                parseResult = { _, _, _ -> SlashCommand.NotACommand }
            ),
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            val messageMarkdown = state.textEditorState.messageMarkdown(permalinkBuilder)
            remember(state, messageMarkdown) { state }
        }.test {
            val initialState = awaitFirstItem()
            initialState.textEditorState.setMarkdown(A_MESSAGE)
            val withMessageState = awaitItem()
            assertThat(withMessageState.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo(A_MESSAGE)
            assertThat(withMessageState.textEditorState.messageHtml()).isNull()
            withMessageState.eventSink.invoke(MessageComposerEvent.SendMessage)
            val messageSentState = awaitItem()
            assertThat(messageSentState.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo("")
            waitForPredicate { analyticsService.capturedEvents.size == 1 }
            assertThat(analyticsService.capturedEvents).containsExactly(
                Composer(
                    inThread = false,
                    isEditing = false,
                    isReply = false,
                    messageType = Composer.MessageType.Text,
                )
            )
        }
    }

    @Test
    fun `present - edit sent message`() = runTest {
        val editMessageLambda = lambdaRecorder { _: EventOrTransactionId, _: String, _: String?, _: List<IntentionalMention> ->
            Result.success(Unit)
        }
        val timeline = FakeTimeline().apply {
            this.editMessageLambda = editMessageLambda
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = timeline,
            typingNoticeResult = { Result.success(Unit) }
        )
        val presenter = createPresenter(
            joinedRoom,
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.textEditorState.messageHtml()).isEqualTo("")
            val mode = anEditMode()
            initialState.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            val withMessageState = awaitItem()
            assertThat(withMessageState.mode).isEqualTo(mode)
            assertThat(withMessageState.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)
            withMessageState.textEditorState.setHtml(ANOTHER_MESSAGE)
            val withEditedMessageState = awaitItem()
            assertThat(withEditedMessageState.textEditorState.messageHtml()).isEqualTo(ANOTHER_MESSAGE)
            withEditedMessageState.eventSink.invoke(MessageComposerEvent.SendMessage)
            skipItems(1)
            val messageSentState = awaitItem()
            assertThat(messageSentState.textEditorState.messageHtml()).isEqualTo("")

            advanceUntilIdle()

            assert(editMessageLambda)
                .isCalledOnce()
                .with(value(AN_EVENT_ID.toEventOrTransactionId()), value(ANOTHER_MESSAGE), value(ANOTHER_MESSAGE), any())

            assertThat(analyticsService.capturedEvents).containsExactly(
                Composer(
                    inThread = false,
                    isEditing = true,
                    isReply = false,
                    messageType = Composer.MessageType.Text,
                )
            )
        }
    }

    @Test
    fun `present - edit sent message event not found`() = runTest {
        val timelineEditMessageLambda = lambdaRecorder { _: EventOrTransactionId, _: String, _: String?, _: List<IntentionalMention> ->
            Result.failure<Unit>(TimelineException.EventNotFound)
        }
        val timeline = FakeTimeline().apply {
            this.editMessageLambda = timelineEditMessageLambda
        }
        val roomEditMessageLambda = lambdaRecorder { _: EventId?, _: String, _: String?, _: List<IntentionalMention> ->
            Result.success(Unit)
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = timeline,
            typingNoticeResult = { Result.success(Unit) },
            editMessageLambda = roomEditMessageLambda,
        )
        val presenter = createPresenter(
            joinedRoom,
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.textEditorState.messageHtml()).isEqualTo("")
            val mode = anEditMode()
            initialState.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            val withMessageState = awaitItem()
            assertThat(withMessageState.mode).isEqualTo(mode)
            assertThat(withMessageState.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)
            withMessageState.textEditorState.setHtml(ANOTHER_MESSAGE)
            val withEditedMessageState = awaitItem()
            assertThat(withEditedMessageState.textEditorState.messageHtml()).isEqualTo(ANOTHER_MESSAGE)
            withEditedMessageState.eventSink.invoke(MessageComposerEvent.SendMessage)
            skipItems(1)
            val messageSentState = awaitItem()
            assertThat(messageSentState.textEditorState.messageHtml()).isEqualTo("")

            advanceUntilIdle()

            assert(timelineEditMessageLambda)
                .isCalledOnce()
                .with(value(AN_EVENT_ID.toEventOrTransactionId()), value(ANOTHER_MESSAGE), value(ANOTHER_MESSAGE), any())

            assert(roomEditMessageLambda)
                .isCalledOnce()
                .with(value(AN_EVENT_ID), value(ANOTHER_MESSAGE), value(ANOTHER_MESSAGE), any())

            assertThat(analyticsService.capturedEvents).containsExactly(
                Composer(
                    inThread = false,
                    isEditing = true,
                    isReply = false,
                    messageType = Composer.MessageType.Text,
                )
            )
        }
    }

    @Test
    fun `present - edit not sent message`() = runTest {
        val editMessageLambda = lambdaRecorder { _: EventOrTransactionId, _: String, _: String?, _: List<IntentionalMention> ->
            Result.success(Unit)
        }
        val timeline = FakeTimeline().apply {
            this.editMessageLambda = editMessageLambda
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = timeline,
            typingNoticeResult = { Result.success(Unit) },
        )
        val presenter = createPresenter(
            joinedRoom,
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.textEditorState.messageHtml()).isEqualTo("")
            val mode = anEditMode(eventOrTransactionId = A_TRANSACTION_ID.toEventOrTransactionId())
            initialState.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            val withMessageState = awaitItem()
            assertThat(withMessageState.mode).isEqualTo(mode)
            assertThat(withMessageState.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)
            withMessageState.textEditorState.setHtml(ANOTHER_MESSAGE)
            val withEditedMessageState = awaitItem()
            assertThat(withEditedMessageState.textEditorState.messageHtml()).isEqualTo(ANOTHER_MESSAGE)
            withEditedMessageState.eventSink.invoke(MessageComposerEvent.SendMessage)
            skipItems(1)
            val messageSentState = awaitItem()
            assertThat(messageSentState.textEditorState.messageHtml()).isEqualTo("")

            advanceUntilIdle()

            assert(editMessageLambda)
                .isCalledOnce()
                .with(value(A_TRANSACTION_ID.toEventOrTransactionId()), value(ANOTHER_MESSAGE), value(ANOTHER_MESSAGE), any())

            assertThat(analyticsService.capturedEvents).containsExactly(
                Composer(
                    inThread = false,
                    isEditing = true,
                    isReply = false,
                    messageType = Composer.MessageType.Text,
                )
            )
        }
    }

    @Test
    fun `present - reply message`() = runTest {
        val replyMessageLambda = lambdaRecorder { _: EventId?, _: String, _: String?, _: List<IntentionalMention>, _: Boolean, _: MsgType ->
            Result.success(Unit)
        }
        val timeline = FakeTimeline().apply {
            this.replyMessageLambda = replyMessageLambda
        }
        val joinedRoom = FakeJoinedRoom(
            liveTimeline = timeline,
            typingNoticeResult = { Result.success(Unit) }
        )
        val presenter = createPresenter(
            joinedRoom,
        )
        presenter.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.textEditorState.messageHtml()).isEqualTo("")
            val mode = aReplyMode()
            initialState.eventSink.invoke(MessageComposerEvent.SetMode(mode))
            val state = awaitItem()
            assertThat(state.mode).isEqualTo(mode)
            assertThat(state.textEditorState.messageHtml()).isEqualTo("")
            state.textEditorState.setHtml(A_REPLY)
            assertThat(state.textEditorState.messageHtml()).isEqualTo(A_REPLY)
            state.eventSink.invoke(MessageComposerEvent.SendMessage)
            val messageSentState = awaitItem()
            assertThat(messageSentState.textEditorState.messageHtml()).isEqualTo("")

            advanceUntilIdle()

            assert(replyMessageLambda)
                .isCalledOnce()
                .with(any(), value(A_REPLY), value(A_REPLY), any(), value(false), value(MsgType.MSG_TYPE_TEXT))

            assertThat(analyticsService.capturedEvents).containsExactly(
                Composer(
                    inThread = false,
                    isEditing = false,
                    isReply = true,
                    messageType = Composer.MessageType.Text,
                )
            )
        }
    }

    @Test
    fun `present - Open attachments menu`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.showAttachmentSourcePicker).isFalse()
            initialState.eventSink(MessageComposerEvent.AddAttachment)
            assertThat(awaitItem().showAttachmentSourcePicker).isTrue()
        }
    }

    @Test
    fun `present - Dismiss attachments menu`() = runTest {
        val presenter = createPresenter()
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.AddAttachment)
            skipItems(1)

            initialState.eventSink(MessageComposerEvent.DismissAttachmentMenu)
            assertThat(awaitItem().showAttachmentSourcePicker).isFalse()
        }
    }

    @Test
    fun `present - open and dismiss the emoji picker`() = runTest {
        val emojiPickerState = FakeEmojiPickerState(isReady = true)
        val presenter = createPresenter(emojiPickerPresenter = fakeEmojiPickerPresenter(emojiPickerState))
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.OpenEmojiPicker)
            assertThat(awaitItem().emojiPickerState).isEqualTo(ComposerEmojiPickerState.Shown(emojiPickerState))
            initialState.eventSink(MessageComposerEvent.DismissEmojiPicker)
            assertThat(awaitItem().emojiPickerState).isEqualTo(ComposerEmojiPickerState.Hidden)
        }
    }

    @Test
    fun `present - ToggleTextFormatting dismisses the emoji picker`() = runTest {
        val presenter = createPresenter(emojiPickerPresenter = fakeEmojiPickerPresenter(FakeEmojiPickerState(isReady = true)))
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.OpenEmojiPicker)
            assertThat(awaitItem().emojiPickerState).isInstanceOf(ComposerEmojiPickerState.Shown::class.java)
            initialState.eventSink(MessageComposerEvent.ToggleTextFormatting(true))
            val state = awaitLastSequentialItem()
            assertThat(state.showTextFormatting).isTrue()
            assertThat(state.emojiPickerState).isEqualTo(ComposerEmojiPickerState.Hidden)
        }
    }

    @Test
    fun `present - emoji picker is loading until its data is ready`() = runTest {
        val presenter = createPresenter(emojiPickerPresenter = fakeEmojiPickerPresenter(FakeEmojiPickerState(isReady = false)))
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.OpenEmojiPicker)
            assertThat(awaitItem().emojiPickerState).isEqualTo(ComposerEmojiPickerState.Loading)
        }
    }

    @Test
    fun `present - insert emoji adds it at the cursor position and records it as recent`() = runTest {
        val addRecentEmojiLambda = lambdaRecorder<String, Result<Unit>> { Result.success(Unit) }
        val presenter = createPresenter(
            isRichTextEditorEnabled = false,
            addRecentEmoji = { addRecentEmojiLambda(it) },
        )
        presenter.test {
            val initialState = awaitFirstItem()
            val markdownState = (initialState.textEditorState as TextEditorState.Markdown).state
            markdownState.text.update("Hello world", true)
            markdownState.selection = 5..5
            initialState.eventSink(MessageComposerEvent.InsertEmoji("😀"))
            assertThat(markdownState.text.value().toString()).isEqualTo("Hello😀 world")
            assertThat(markdownState.selection).isEqualTo(7..7)
            runCurrent()
            addRecentEmojiLambda.assertions().isCalledOnce().with(value("😀"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - DeleteBackward removes the text before the cursor in the markdown editor`() = runTest {
        val presenter = createPresenter(isRichTextEditorEnabled = false)
        presenter.test {
            val initialState = awaitFirstItem()
            val markdownState = (initialState.textEditorState as TextEditorState.Markdown).state
            markdownState.text.update("Hello \uD83D\uDE00", true)
            markdownState.selection = 8..8
            initialState.eventSink(MessageComposerEvent.DeleteBackward)
            assertThat(markdownState.text.value().toString()).isEqualTo("Hello ")
            assertThat(markdownState.selection).isEqualTo(6..6)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - Pick image from gallery`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = room,
            navigator = navigator,
        )
        pickerProvider.givenMimeType(MimeTypes.Images)
        mediaPreProcessor.givenResult(
            Result.success(
                MediaUploadInfo.Image(
                    file = File("/some/path"),
                    imageInfo = ImageInfo(
                        width = null,
                        height = null,
                        mimetype = null,
                        size = null,
                        thumbnailInfo = null,
                        thumbnailSource = null,
                        blurhash = null,
                    ),
                    thumbnailFile = File("/some/path")
                )
            )
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - Pick video from gallery`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = room,
            navigator = navigator,
        )
        pickerProvider.givenMimeType(MimeTypes.Videos)
        mediaPreProcessor.givenResult(
            Result.success(
                MediaUploadInfo.Video(
                    file = File("/some/path"),
                    videoInfo = VideoInfo(
                        width = null,
                        height = null,
                        mimetype = null,
                        duration = null,
                        size = null,
                        thumbnailInfo = null,
                        thumbnailSource = null,
                        blurhash = null,
                    ),
                    thumbnailFile = File("/some/path")
                )
            )
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - Pick media from gallery while editing keeps the edit pending`() = runTest {
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(navigator = navigator)
        pickerProvider.givenMimeType(MimeTypes.Images)
        presenter.test {
            var state = awaitFirstItem()
            val editMode = anEditMode()
            state.eventSink(MessageComposerEvent.SetMode(editMode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(editMode)
            // The media is sent as a new message while the edit stays active. If the mode reset,
            // a Normal-mode state would be emitted and expectNoEvents() below would fail.
            state.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
            expectNoEvents()
            assertThat(state.mode).isEqualTo(editMode)
        }
    }

    @Test
    fun `present - without the attachment tray, picking media while replying clears the reply mode`() = runTest {
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(featureFlagService = attachmentTrayOff(), navigator = navigator)
        pickerProvider.givenMimeType(MimeTypes.Images)
        presenter.test {
            var state = awaitFirstItem()
            state.eventSink(MessageComposerEvent.SetMode(aReplyMode()))
            state = awaitItem()
            assertThat(state.mode).isInstanceOf(MessageComposerMode.Reply::class.java)
            // The media becomes the reply, so the reply intent is consumed and the composer resets.
            state.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
            state = awaitItem()
            assertThat(state.mode).isEqualTo(MessageComposerMode.Normal)
        }
    }

    @Test
    fun `present - Pick multiple media from gallery while editing keeps the edit pending`() = runTest {
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            navigator = navigator,
            featureFlagService = FakeFeatureFlagService(
                initialState = mapOf(FeatureFlags.SendGalleryMessages.key to true)
            ),
        )
        pickerProvider.givenMimeType(MimeTypes.Images)
        // Two Uris take the multi-item branch (handlePickedMediaList) instead of delegating to the
        // single-item path, so the edit is preserved for gallery messages too.
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        presenter.test {
            var state = awaitFirstItem()
            val editMode = anEditMode()
            state.eventSink(MessageComposerEvent.SetMode(editMode))
            state = awaitItem()
            assertThat(state.mode).isEqualTo(editMode)
            state.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
            expectNoEvents()
            assertThat(state.mode).isEqualTo(editMode)
        }
    }

    @Test
    fun `present - Pick media from gallery & cancel does nothing`() = runTest {
        val presenter = createPresenter()
        with(pickerProvider) {
            givenResult(null) // Simulate a user canceling the flow
            givenMimeType(MimeTypes.Images)
        }
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            // No crashes here, otherwise it fails
        }
    }

    @Test
    fun `present - without the attachment tray, a file from storage opens the preview`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = room,
            navigator = navigator,
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.FromFiles)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - create poll`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val presenter = createPresenter(room = room)
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.AddAttachment)
            val attachmentOpenState = awaitItem()
            assertThat(attachmentOpenState.showAttachmentSourcePicker).isTrue()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.Poll)
            val finalState = awaitItem()
            assertThat(finalState.showAttachmentSourcePicker).isFalse()
        }
    }

    @Test
    fun `present - share location`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val presenter = createPresenter(room = room)
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.AddAttachment)
            val attachmentOpenState = awaitItem()
            assertThat(attachmentOpenState.showAttachmentSourcePicker).isTrue()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.Location)
            val finalState = awaitItem()
            assertThat(finalState.showAttachmentSourcePicker).isFalse()
        }
    }

    @Test
    fun `present - Take photo`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val permissionPresenter = FakePermissionsPresenter().apply { setPermissionGranted() }
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = room,
            permissionPresenter = permissionPresenter,
            navigator = navigator,
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.PhotoFromCamera)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - Take photo with permission request`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val permissionPresenter = FakePermissionsPresenter()
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = room,
            permissionPresenter = permissionPresenter,
            navigator = navigator,
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.PhotoFromCamera)
            permissionPresenter.setPermissionGranted()
            onPreviewAttachmentLambda.assertions().isCalledOnce()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - Record video`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val permissionPresenter = FakePermissionsPresenter().apply { setPermissionGranted() }
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = room,
            permissionPresenter = permissionPresenter,
            navigator = navigator,
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.VideoFromCamera)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - Record video with permission request`() = runTest {
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        )
        val permissionPresenter = FakePermissionsPresenter()
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val navigator = FakeMessagesNavigator(
            onPreviewAttachmentLambda = onPreviewAttachmentLambda
        )
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = room,
            permissionPresenter = permissionPresenter,
            navigator = navigator,
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.VideoFromCamera)
            val permissionState = awaitItem()
            assertThat(permissionState.showAttachmentSourcePicker).isFalse()
            permissionPresenter.setPermissionGranted()
            skipItems(1)
            onPreviewAttachmentLambda.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - errors are tracked`() = runTest {
        val testException = Exception("Test error")
        val presenter = createPresenter()
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.Error(testException))
            assertThat(analyticsService.trackedErrors).containsExactly(testException)
        }
    }

    @Test
    fun `present - ToggleTextFormatting toggles text formatting`() = runTest {
        val presenter = createPresenter(isRichTextEditorEnabled = false)
        presenter.test {
            val initialState = awaitFirstItem()
            assertThat(initialState.showTextFormatting).isFalse()
            initialState.eventSink(MessageComposerEvent.AddAttachment)
            val composerOptions = awaitItem()
            assertThat(composerOptions.showAttachmentSourcePicker).isTrue()
            composerOptions.eventSink(MessageComposerEvent.ToggleTextFormatting(true))
            skipItems(2) // composer options closed
            val showTextFormatting = awaitItem()
            assertThat(showTextFormatting.showAttachmentSourcePicker).isFalse()
            assertThat(showTextFormatting.showTextFormatting).isTrue()
            assertThat(analyticsService.capturedEvents).containsExactly(
                Interaction(index = null, interactionType = null, name = Interaction.Name.MobileRoomComposerFormattingEnabled)
            )
            analyticsService.capturedEvents.clear()
            showTextFormatting.eventSink(MessageComposerEvent.ToggleTextFormatting(false))
            skipItems(1)
            val finished = awaitItem()
            assertThat(finished.showTextFormatting).isFalse()
            assertThat(analyticsService.capturedEvents).isEmpty()
        }
    }

    @Test
    fun `present - room member mention suggestions`() = runTest {
        val currentUser = aRoomMember(userId = A_USER_ID, membership = RoomMembershipState.JOIN)
        val invitedUser = aRoomMember(userId = A_USER_ID_3, membership = RoomMembershipState.INVITE)
        val bob = aRoomMember(userId = A_USER_ID_2, membership = RoomMembershipState.JOIN)
        val david = aRoomMember(userId = A_USER_ID_4, displayName = "Dave", membership = RoomMembershipState.JOIN)
        val room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                roomPermissions = FakeRoomPermissions(
                    canTriggerRoomNotification = true,
                ),
                updateMembersResult = {},
            ),
            typingNoticeResult = { Result.success(Unit) }
        ).apply {
            givenRoomMembersState(
                RoomMembersState.Ready(
                    persistentListOf(currentUser, invitedUser, bob, david),
                )
            )
            givenRoomInfo(aRoomInfo(isDirect = false))
        }
        val presenter = createPresenter(
            room = room,
            slashCommandService = FakeSlashCommandService(
                getSuggestionsResult = { _, _ -> emptyList() },
            ),
        )
        presenter.test {
            val initialState = awaitItem()

            // A null suggestion (no suggestion was received) returns nothing
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(null))
            assertThat(awaitItem().suggestions).isEmpty()

            // An empty suggestion returns the room and joined members that are not the current user
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "")))
            assertThat(awaitItem().suggestions)
                .containsExactly(ResolvedSuggestion.AtRoom, ResolvedSuggestion.Member(bob), ResolvedSuggestion.Member(david))

            // A suggestion containing a part of "room" will also return the room mention
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "roo")))
            assertThat(awaitItem().suggestions).containsExactly(ResolvedSuggestion.AtRoom)

            // A non-empty suggestion will return those joined members whose user id matches it
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "bob")))
            assertThat(awaitItem().suggestions).containsExactly(ResolvedSuggestion.Member(bob))

            // A non-empty suggestion will return those joined members whose display name matches it
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "dave")))
            assertThat(awaitItem().suggestions).containsExactly(ResolvedSuggestion.Member(david))

            // If the suggestion isn't a mention, no suggestions are returned
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Command, "")))
            assertThat(awaitItem().suggestions).isEmpty()
        }
    }

    @Test
    fun `present - mention suggestions refresh the room members`() = runTest {
        val currentUser = aRoomMember(userId = A_USER_ID, membership = RoomMembershipState.JOIN)
        val bob = aRoomMember(userId = A_USER_ID_2, membership = RoomMembershipState.JOIN)
        val updateMembersResult = lambdaRecorder<Unit> { }
        val room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                roomPermissions = FakeRoomPermissions(
                    canTriggerRoomNotification = true,
                ),
                updateMembersResult = updateMembersResult,
            ),
            typingNoticeResult = { Result.success(Unit) }
        ).apply {
            givenRoomMembersState(
                RoomMembersState.Ready(
                    persistentListOf(currentUser, bob),
                )
            )
            givenRoomInfo(aRoomInfo(isDirect = false))
        }
        val presenter = createPresenter(
            room = room,
            slashCommandService = FakeSlashCommandService(
                getSuggestionsResult = { _, _ -> emptyList() },
            ),
        )
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "")))
            skipItems(1)
            assertThat(awaitItem().suggestions).containsExactly(ResolvedSuggestion.AtRoom, ResolvedSuggestion.Member(bob))
            updateMembersResult.assertions().isCalledOnce()

            // Typing after the `@` must not refresh the members again
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 1, SuggestionType.Mention, "b")))
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 2, SuggestionType.Mention, "bo")))
            advanceUntilIdle()
            updateMembersResult.assertions().isCalledOnce()

            // Starting a new mention refreshes them again
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(null))
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "")))
            advanceUntilIdle()
            updateMembersResult.assertions().isCalledExactly(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - room mention suggestions no permission`() = runTest {
        val currentUser = aRoomMember(userId = A_USER_ID, membership = RoomMembershipState.JOIN)
        val invitedUser = aRoomMember(userId = A_USER_ID_3, membership = RoomMembershipState.INVITE)
        val bob = aRoomMember(userId = A_USER_ID_2, membership = RoomMembershipState.JOIN)
        val david = aRoomMember(userId = A_USER_ID_4, displayName = "Dave", membership = RoomMembershipState.JOIN)
        val room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                roomPermissions = FakeRoomPermissions(
                    canTriggerRoomNotification = false,
                ),
                updateMembersResult = {},
            ),
            typingNoticeResult = { Result.success(Unit) }
        ).apply {
            givenRoomMembersState(
                RoomMembersState.Ready(
                    persistentListOf(currentUser, invitedUser, bob, david),
                )
            )
            givenRoomInfo(aRoomInfo(isDirect = false))
        }
        val presenter = createPresenter(room)
        presenter.test {
            val initialState = awaitItem()
            // An empty suggestion returns the joined members that are not the current user, but not the room
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "")))
            skipItems(1)
            assertThat(awaitItem().suggestions)
                .containsExactly(ResolvedSuggestion.Member(bob), ResolvedSuggestion.Member(david))
        }
    }

    @Test
    fun `present - room member mention suggestions in a DM`() = runTest {
        val currentUser = aRoomMember(userId = A_USER_ID, membership = RoomMembershipState.JOIN)
        val invitedUser = aRoomMember(userId = A_USER_ID_3, membership = RoomMembershipState.INVITE)
        val bob = aRoomMember(userId = A_USER_ID_2, membership = RoomMembershipState.JOIN)
        val david = aRoomMember(userId = A_USER_ID_4, displayName = "Dave", membership = RoomMembershipState.JOIN)
        val room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                roomPermissions = FakeRoomPermissions(canTriggerRoomNotification = true),
                updateMembersResult = {},
            ),
            typingNoticeResult = { Result.success(Unit) }
        ).apply {
            givenRoomMembersState(
                RoomMembersState.Ready(
                    persistentListOf(currentUser, invitedUser, bob, david),
                )
            )
            givenRoomInfo(
                aRoomInfo(
                    isDm = true,
                    activeMembersCount = 2,
                )
            )
        }
        val presenter = createPresenter(room)
        presenter.test {
            val initialState = awaitItem()
            // An empty suggestion returns the joined members that are not the current user, but not the room
            initialState.eventSink(MessageComposerEvent.SuggestionReceived(Suggestion(0, 0, SuggestionType.Mention, "")))
            skipItems(1)
            assertThat(awaitItem().suggestions)
                .containsExactly(ResolvedSuggestion.Member(bob), ResolvedSuggestion.Member(david))
        }
    }

    fun `present - InsertSuggestion`() = runTest {
        val presenter = createPresenter(
            permalinkBuilder = FakePermalinkBuilder(
                permalinkForUserLambda = {
                    Result.success("https://matrix.to/#/${A_USER_ID_2.value}")
                }
            )
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.textEditorState.setHtml("Hey @bo")
            initialState.eventSink(MessageComposerEvent.InsertSuggestion(ResolvedSuggestion.Member(aRoomMember(userId = A_USER_ID_2))))

            assertThat(initialState.textEditorState.messageHtml())
                .isEqualTo("Hey <a href='https://matrix.to/#/${A_USER_ID_2.value}'>${A_USER_ID_2.value}</a>")
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `present - send messages with intentional mentions`() = runTest {
        val replyMessageLambda = lambdaRecorder { _: EventId?, _: String, _: String?, _: List<IntentionalMention>, _: Boolean, _: MsgType ->
            Result.success(Unit)
        }
        val editMessageLambda = lambdaRecorder { _: EventOrTransactionId, _: String, _: String?, _: List<IntentionalMention> ->
            Result.success(Unit)
        }
        val sendMessageResult = lambdaRecorder { _: String, _: String?, _: List<IntentionalMention>, _: MsgType, _: Boolean ->
            Result.success(Unit)
        }
        val timeline = FakeTimeline().apply {
            this.replyMessageLambda = replyMessageLambda
            this.editMessageLambda = editMessageLambda
            sendMessageLambda = sendMessageResult
        }
        val room = FakeJoinedRoom(
            liveTimeline = timeline,
            typingNoticeResult = { Result.success(Unit) }
        )
        val presenter = createPresenter(
            room = room,
            slashCommandService = FakeSlashCommandService(
                parseResult = { _, _, _ -> SlashCommand.NotACommand }
            ),
        )
        presenter.test {
            val initialState = awaitFirstItem()

            // Check intentional mentions on message sent
            val mentionUser1 = listOf(A_USER_ID.value)
            (initialState.textEditorState as? TextEditorState.Rich)?.richTextEditorState?.mentionsState = MentionsState(
                userIds = mentionUser1,
                roomIds = emptyList(),
                roomAliases = emptyList(),
                hasAtRoomMention = false
            )
            initialState.textEditorState.setHtml(A_MESSAGE)
            initialState.eventSink(MessageComposerEvent.SendMessage)

            advanceUntilIdle()

            sendMessageResult.assertions().isCalledOnce()
                .with(value(A_MESSAGE), any(), value(listOf(IntentionalMention.User(A_USER_ID))), value(MsgType.MSG_TYPE_TEXT), value(false))

            // Check intentional mentions on reply sent
            initialState.eventSink(MessageComposerEvent.SetMode(aReplyMode()))
            val mentionUser2 = listOf(A_USER_ID_2.value)
            (awaitItem().textEditorState as? TextEditorState.Rich)?.richTextEditorState?.mentionsState = MentionsState(
                userIds = mentionUser2,
                roomIds = emptyList(),
                roomAliases = emptyList(),
                hasAtRoomMention = false
            )

            initialState.eventSink(MessageComposerEvent.SendMessage)
            advanceUntilIdle()

            assert(replyMessageLambda)
                .isCalledOnce()
                .with(any(), any(), any(), value(listOf(IntentionalMention.User(A_USER_ID_2))), value(false), value(MsgType.MSG_TYPE_TEXT))

            // Check intentional mentions on edit message
            skipItems(1)
            initialState.eventSink(MessageComposerEvent.SetMode(anEditMode()))
            val mentionUser3 = listOf(A_USER_ID_3.value)
            (awaitItem().textEditorState as? TextEditorState.Rich)?.richTextEditorState?.mentionsState = MentionsState(
                userIds = mentionUser3,
                roomIds = emptyList(),
                roomAliases = emptyList(),
                hasAtRoomMention = false
            )

            initialState.eventSink(MessageComposerEvent.SendMessage)
            advanceUntilIdle()

            assert(editMessageLambda)
                .isCalledOnce()
                .with(any(), any(), any(), value(listOf(IntentionalMention.User(A_USER_ID_3))))

            skipItems(1)
        }
    }

    @Test
    fun `present - without the attachment tray, a picture from the keyboard is sent at once`() = runTest {
        val presenter = createPresenter(
            featureFlagService = attachmentTrayOff(),
            room = FakeJoinedRoom(
                typingNoticeResult = { Result.success(Unit) },
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ ->
                        Result.success(FakeMediaUploadHandler())
                    }
                }
            ),
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            remember(state, state.textEditorState.messageHtml()) { state }
        }.test {
            val initialState = awaitFirstItem()
            initialState.eventSink.invoke(MessageComposerEvent.SendUri(Uri.parse("content://uri")))
            waitForPredicate { mediaPreProcessor.processCallCount == 1 }
        }
    }

    @Test
    fun `present - handle typing notice event`() = runTest {
        val typingNoticeResult = lambdaRecorder<Boolean, Result<Unit>> { Result.success(Unit) }
        val room = FakeJoinedRoom(
            typingNoticeResult = typingNoticeResult,
        )
        val presenter = createPresenter(room = room)
        presenter.test {
            val initialState = awaitFirstItem()
            typingNoticeResult.assertions().isNeverCalled()
            initialState.eventSink.invoke(MessageComposerEvent.TypingNotice(true))
            initialState.eventSink.invoke(MessageComposerEvent.TypingNotice(false))
            advanceUntilIdle()
            typingNoticeResult.assertions().isCalledExactly(2)
                .withSequence(
                    listOf(value(true)),
                    listOf(value(false)),
                )
        }
    }

    @Test
    fun `present - handle typing notice event when sending typing notice is disabled`() = runTest {
        val typingNoticeResult = lambdaRecorder<Boolean, Result<Unit>> { Result.success(Unit) }
        val room = FakeJoinedRoom(
            typingNoticeResult = typingNoticeResult
        )
        val store = InMemorySessionPreferencesStore(
            isSendTypingNotificationsEnabled = false
        )
        val presenter = createPresenter(room = room, sessionPreferencesStore = store)
        presenter.test {
            val initialState = awaitFirstItem()
            typingNoticeResult.assertions().isNeverCalled()
            initialState.eventSink.invoke(MessageComposerEvent.TypingNotice(true))
            initialState.eventSink.invoke(MessageComposerEvent.TypingNotice(false))
            typingNoticeResult.assertions().isNeverCalled()
        }
    }

    @Test
    fun `present - when there is no draft, nothing is restored`() = runTest {
        val loadDraftLambda = lambdaRecorder<RoomId, ThreadId?, Boolean, ComposerDraft?> { _, _, _ -> null }
        val composerDraftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
        }
        val presenter = createPresenter(draftService = composerDraftService)
        presenter.test {
            awaitFirstItem()
            assert(loadDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), value(false))

            ensureAllEventsConsumed()
        }
    }

    @Test
    fun `present - when there is a draft for new message with plain text, it is restored`() = runTest {
        val loadDraftLambda = lambdaRecorder<RoomId, ThreadId?, Boolean, ComposerDraft?> { _, _, _ ->
            ComposerDraft(plainText = A_MESSAGE, htmlText = null, draftType = ComposerDraftType.NewMessage)
        }
        val composerDraftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
        }
        val permalinkBuilder = FakePermalinkBuilder()
        val presenter = createPresenter(
            draftService = composerDraftService,
            permalinkBuilder = permalinkBuilder,
        )
        presenter.test {
            skipItems(2)
            awaitItem().also { state ->
                assertThat(state.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo(A_MESSAGE)
                assertThat(state.textEditorState.messageHtml()).isNull()
            }
            assert(loadDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), value(false))

            ensureAllEventsConsumed()
        }
    }

    @Test
    fun `present - when there is a draft for new message with rich text, it is restored`() = runTest {
        val loadDraftLambda = lambdaRecorder<RoomId, ThreadId?, Boolean, ComposerDraft?> { _, _, _ ->
            ComposerDraft(
                plainText = A_MESSAGE,
                htmlText = A_MESSAGE,
                draftType = ComposerDraftType.NewMessage
            )
        }
        val composerDraftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
        }
        val permalinkBuilder = FakePermalinkBuilder()
        val presenter = createPresenter(
            draftService = composerDraftService,
            permalinkBuilder = permalinkBuilder,
        )
        presenter.test {
            skipItems(1)
            awaitItem().also { state ->
                assertThat(state.showTextFormatting).isTrue()
                assertThat(state.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo(A_MESSAGE)
                assertThat(state.textEditorState.messageHtml()).isEqualTo(A_MESSAGE)
            }
            assert(loadDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), value(false))
            ensureAllEventsConsumed()
        }
    }

    @Test
    fun `present - when there is a draft for edit, it is restored`() = runTest {
        val loadDraftLambda = lambdaRecorder<RoomId, ThreadId?, Boolean, ComposerDraft?> { _, _, _ ->
            ComposerDraft(
                plainText = A_MESSAGE,
                htmlText = null,
                draftType = ComposerDraftType.Edit(AN_EVENT_ID)
            )
        }
        val composerDraftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
        }
        val permalinkBuilder = FakePermalinkBuilder()
        val presenter = createPresenter(
            draftService = composerDraftService,
            permalinkBuilder = permalinkBuilder,
        )
        presenter.test {
            skipItems(2)
            awaitItem().also { state ->
                assertThat(state.showTextFormatting).isFalse()
                assertThat(state.mode).isEqualTo(anEditMode())
                assertThat(state.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo(A_MESSAGE)
                assertThat(state.textEditorState.messageHtml()).isNull()
            }
            assert(loadDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), value(false))

            ensureAllEventsConsumed()
        }
    }

    @Test
    fun `present - when there is a draft for reply, it is restored`() = runTest {
        val loadDraftLambda = lambdaRecorder<RoomId, ThreadId?, Boolean, ComposerDraft?> { _, _, _ ->
            ComposerDraft(
                plainText = A_MESSAGE,
                htmlText = null,
                draftType = ComposerDraftType.Reply(AN_EVENT_ID)
            )
        }
        val composerDraftService = FakeComposerDraftService().apply {
            this.loadDraftLambda = loadDraftLambda
        }
        val loadReplyDetailsLambda = lambdaRecorder<EventId, InReplyTo> { eventId ->
            InReplyTo.Pending(eventId)
        }
        val timeline = FakeTimeline().apply {
            this.loadReplyDetailsLambda = loadReplyDetailsLambda
        }
        val room = FakeJoinedRoom(
            liveTimeline = timeline,
            typingNoticeResult = { Result.success(Unit) },
        )
        val permalinkBuilder = FakePermalinkBuilder()
        val presenter = createPresenter(
            room = room,
            draftService = composerDraftService,
            permalinkBuilder = permalinkBuilder,
        )
        presenter.test {
            skipItems(2)
            awaitItem().also { state ->
                assertThat(state.showTextFormatting).isFalse()
                assertThat(state.mode).isEqualTo(aReplyMode())
                assertThat(state.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo(A_MESSAGE)
                assertThat(state.textEditorState.messageHtml()).isNull()
            }
            assert(loadDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), value(false))

            assert(loadReplyDetailsLambda)
                .isCalledOnce()
                .with(value(AN_EVENT_ID))

            ensureAllEventsConsumed()
        }
    }

    @Test
    fun `present - when save draft event is invoked and composer is empty then service is called with null draft`() = runTest {
        val saveDraftLambda = lambdaRecorder<RoomId, ThreadId?, ComposerDraft?, Boolean, Unit> { _, _, _, _ -> }
        val composerDraftService = FakeComposerDraftService().apply {
            this.saveDraftLambda = saveDraftLambda
        }
        val presenter = createPresenter(draftService = composerDraftService)
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink.invoke(MessageComposerEvent.SaveDraft)
            advanceUntilIdle()
            assert(saveDraftLambda)
                .isCalledOnce()
                .with(value(A_ROOM_ID), value(null), value(null), value(false))
        }
    }

    @Test
    fun `present - when save draft event is invoked and composer is not empty then service is called`() = runTest {
        val saveDraftLambda = lambdaRecorder<RoomId, ThreadId?, ComposerDraft?, Boolean, Unit> { _, _, _, _ -> }
        val composerDraftService = FakeComposerDraftService().apply {
            this.saveDraftLambda = saveDraftLambda
        }
        val permalinkBuilder = FakePermalinkBuilder()
        val presenter = createPresenter(
            isRichTextEditorEnabled = false,
            draftService = composerDraftService,
            permalinkBuilder = permalinkBuilder,
        )
        moleculeFlow(RecompositionMode.Immediate) {
            val state = presenter.present()
            val messageMarkdown = state.textEditorState.messageMarkdown(permalinkBuilder)
            remember(state, messageMarkdown) { state }
        }.test {
            val initialState = awaitFirstItem()
            initialState.textEditorState.setMarkdown(A_MESSAGE)

            val withMessageState = awaitItem()
            assertThat(withMessageState.textEditorState.messageMarkdown(permalinkBuilder)).isEqualTo(A_MESSAGE)
            withMessageState.eventSink(MessageComposerEvent.SaveDraft)
            advanceUntilIdle()

            withMessageState.eventSink(MessageComposerEvent.ToggleTextFormatting(true))
            skipItems(1)
            val withFormattingState = awaitItem()
            assertThat(withFormattingState.showTextFormatting).isTrue()
            withFormattingState.eventSink(MessageComposerEvent.SaveDraft)
            advanceUntilIdle()

            withFormattingState.eventSink(MessageComposerEvent.SetMode(anEditMode()))
            val withEditModeState = awaitItem()
            assertThat(withEditModeState.mode).isEqualTo(anEditMode())
            withEditModeState.eventSink(MessageComposerEvent.SaveDraft)
            advanceUntilIdle()

            withEditModeState.eventSink(MessageComposerEvent.SetMode(aReplyMode()))
            val withReplyModeState = awaitItem()
            assertThat(withReplyModeState.mode).isEqualTo(aReplyMode())
            withReplyModeState.eventSink(MessageComposerEvent.SaveDraft)
            advanceUntilIdle()

            assert(saveDraftLambda)
                .isCalledExactly(5)
                .withSequence(
                    listOf(
                        value(A_ROOM_ID),
                        value(null),
                        value(ComposerDraft(plainText = A_MESSAGE, htmlText = null, draftType = ComposerDraftType.NewMessage)),
                        value(false)
                    ),
                    listOf(
                        value(A_ROOM_ID),
                        value(null),
                        value(ComposerDraft(plainText = A_MESSAGE, htmlText = A_MESSAGE, draftType = ComposerDraftType.NewMessage)),
                        value(false)
                    ),
                    listOf(
                        value(A_ROOM_ID),
                        value(null),
                        value(ComposerDraft(plainText = A_MESSAGE, htmlText = A_MESSAGE, draftType = ComposerDraftType.NewMessage)),
                        // The volatile draft created when switching to edit mode.
                        value(true)
                    ),
                    listOf(
                        value(A_ROOM_ID),
                        value(null),
                        value(ComposerDraft(plainText = A_MESSAGE, htmlText = A_MESSAGE, draftType = ComposerDraftType.Edit(AN_EVENT_ID))),
                        value(false)
                    ),
                    listOf(
                        value(A_ROOM_ID),
                        value(null),
                        // When moving from edit mode, text composer is cleared, so the draft is null
                        value(null),
                        value(false)
                    )
                )
        }
    }

    private suspend fun ReceiveTurbine<MessageComposerState>.backToNormalMode(state: MessageComposerState, skipCount: Int = 0): MessageComposerState {
        state.eventSink.invoke(MessageComposerEvent.CloseSpecialMode)
        skipItems(skipCount)
        val normalState = awaitItem()
        assertThat(normalState.mode).isEqualTo(MessageComposerMode.Normal)
        return normalState
    }

    @Test
    fun `present - picked pictures wait in the attachment tray, and the reply stays`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val presenter = createPresenter(navigator = FakeMessagesNavigator(onPreviewAttachmentLambda = onPreviewAttachmentLambda))
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.SetMode(aReplyMode()))
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 2 }
            assertThat(state.attachments.map { it.isImage to it.status }).containsExactly(
                true to ComposerAttachmentStatus.Ready,
                true to ComposerAttachmentStatus.Ready,
            )
            assertThat(state.canSendAttachments).isTrue()
            assertThat(state.mode).isInstanceOf(MessageComposerMode.Reply::class.java)
            onPreviewAttachmentLambda.assertions().isNeverCalled()
        }
    }

    @Test
    fun `present - while editing, picked media still open the preview`() = runTest {
        val onPreviewAttachmentLambda = lambdaRecorder { _: ImmutableList<Attachment>, _: EventId? -> }
        val presenter = createPresenter(navigator = FakeMessagesNavigator(onPreviewAttachmentLambda = onPreviewAttachmentLambda))
        pickerProvider.givenMimeType(MimeTypes.Images)
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.SetMode(anEditMode()))
            initialState.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            waitForPredicate { onPreviewAttachmentLambda.assertions().runCatchingExceptions { isCalledOnce() }.isSuccess }
            assertThat(awaitLastSequentialItem().attachments).isEmpty()
        }
    }

    @Test
    fun `present - the cross of an item removes it from the attachment tray`() = runTest {
        val deletedUris = mutableListOf<Uri?>()
        val presenter = createPresenter(temporaryUriDeleter = FakeTemporaryUriDeleter { deletedUris += it })
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 1 }
            val attachment = state.attachments.single()
            state.eventSink(MessageComposerEvent.RemoveAttachment(attachment.id))
            awaitState { it.attachments.isEmpty() }
            // A photo taken with the camera is a file of the app's own: it is deleted with it, if it is one.
            assertThat(deletedUris).containsExactly(attachment.localMedia.uri)
        }
    }

    @Test
    fun `present - send with pictures sends them as one batch, the text as their caption`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        val batches = mutableListOf<Pair<Int, String?>>()
        val mediaSender = FakeMediaSender(
            preProcessMediaResult = { Result.success(anImageUploadInfo()) },
            sendBatchResult = { infos, caption ->
                batches += infos.size to caption
                Result.success(Unit)
            },
        )
        val presenter = createPresenter(isRichTextEditorEnabled = false, mediaSender = mediaSender)
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 2 }
            state.textEditorState.setMarkdown(A_MESSAGE)
            state.eventSink(MessageComposerEvent.SendMessage)
            awaitState { it.attachments.isEmpty() }
            // One batch and no text message: the room's timeline would fail on one.
            assertThat(batches).containsExactly(2 to A_MESSAGE)
            assertThat(state.textEditorState.messageMarkdown(FakePermalinkBuilder())).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - send with files sends each file, then the text`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Pdf
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        val sent = mutableListOf<String>()
        val mediaSender = FakeMediaSender(
            preProcessMediaResult = { Result.success(aFileUploadInfo()) },
            sendPreProcessedMediaResult = {
                sent += "file"
                Result.success(Unit)
            },
        )
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) },
            liveTimeline = FakeTimeline().apply {
                sendMessageLambda = { body, _, _, _, _ ->
                    sent += "text: $body"
                    Result.success(Unit)
                }
            },
        )
        val presenter = createPresenter(room = room, isRichTextEditorEnabled = false, mediaSender = mediaSender)
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromFiles)
            val state = awaitState { it.attachments.size == 2 }
            assertThat(state.attachments.none { it.isImage }).isTrue()
            state.textEditorState.setMarkdown(A_MESSAGE)
            state.eventSink(MessageComposerEvent.SendMessage)
            awaitState { it.attachments.isEmpty() }
            waitForPredicate { sent.size == 3 }
            assertThat(sent).containsExactly("file", "file", "text: $A_MESSAGE").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - an attachment larger than the server takes stays in the tray, marked, and the text is sent`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        val largeFile = File.createTempFile("large", ".jpg").apply {
            writeBytes(ByteArray(2_000))
            deleteOnExit()
        }
        val sentTexts = mutableListOf<String>()
        val room = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) },
            liveTimeline = FakeTimeline().apply {
                sendMessageLambda = { body, _, _, _, _ ->
                    sentTexts += body
                    Result.success(Unit)
                }
            },
        )
        val presenter = createPresenter(
            room = room,
            isRichTextEditorEnabled = false,
            mediaSender = FakeMediaSender(preProcessMediaResult = { Result.success(anImageUploadInfo(largeFile)) }),
            maxUploadSizeProvider = MaxUploadSizeProvider { Result.success(1_000L) },
        )
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 1 }
            state.textEditorState.setMarkdown(A_MESSAGE)
            state.eventSink(MessageComposerEvent.SendMessage)
            val finalState = awaitState { it.attachments.singleOrNull()?.status is ComposerAttachmentStatus.TooLarge }
            assertThat(finalState.canSendAttachments).isFalse()
            waitForPredicate { sentTexts.size == 1 }
            assertThat(sentTexts).containsExactly(A_MESSAGE)
            assertThat(largeFile.exists()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - attachments that could not be sent stay in the tray and are sent with the next message`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        var batchResults = listOf(Result.failure<Unit>(AN_EXCEPTION), Result.success(Unit))
        val mediaSender = FakeMediaSender(
            preProcessMediaResult = { Result.success(anImageUploadInfo()) },
            sendBatchResult = { _, _ ->
                batchResults.first().also { batchResults = batchResults.drop(1) }
            },
        )
        val presenter = createPresenter(isRichTextEditorEnabled = false, mediaSender = mediaSender)
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 2 }
            state.eventSink(MessageComposerEvent.SendMessage)
            val failedState = awaitState { state -> state.attachments.all { it.status == ComposerAttachmentStatus.Failed } }
            assertThat(failedState.canSendAttachments).isTrue()
            failedState.eventSink(MessageComposerEvent.SendMessage)
            awaitState { it.attachments.isEmpty() }
            assertThat(batchResults).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the retry button of an item that could not be sent sends it again, on its own`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        var singleSends = 0
        val mediaSender = FakeMediaSender(
            preProcessMediaResult = { Result.success(anImageUploadInfo()) },
            sendBatchResult = { _, _ -> Result.failure(AN_EXCEPTION) },
            sendPreProcessedMediaResult = {
                singleSends++
                Result.success(Unit)
            },
        )
        val presenter = createPresenter(isRichTextEditorEnabled = false, mediaSender = mediaSender)
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 2 }
            state.eventSink(MessageComposerEvent.SendMessage)
            val failedState = awaitState { state -> state.attachments.size == 2 && state.attachments.all { it.status == ComposerAttachmentStatus.Failed } }
            val (first, second) = failedState.attachments
            failedState.textEditorState.setMarkdown("A draft")
            failedState.eventSink(MessageComposerEvent.RetryAttachment(first.id))
            val finalState = awaitState { it.attachments.size == 1 }
            // The other one waits for its own retry, or the next send; the draft is not sent with it.
            assertThat(finalState.attachments.single().id).isEqualTo(second.id)
            assertThat(finalState.attachments.single().status).isEqualTo(ComposerAttachmentStatus.Failed)
            assertThat(singleSends).isEqualTo(1)
            assertThat(finalState.textEditorState.messageMarkdown(FakePermalinkBuilder())).isEqualTo("A draft")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the retry button does nothing for an item that is ready, or already being sent`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        val mediaSender = FakeMediaSender(preProcessMediaResult = { Result.success(anImageUploadInfo()) })
        val presenter = createPresenter(isRichTextEditorEnabled = false, mediaSender = mediaSender)
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 1 }
            state.eventSink(MessageComposerEvent.RetryAttachment(state.attachments.single().id))
            // The fake sender fails the test if anything is sent.
            advanceUntilIdle()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the pictures of a gallery show how far they are uploaded`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        val uploaded = CompletableDeferred<Unit>()
        val mediaSender = FakeMediaSender(
            preProcessMediaResult = { Result.success(anImageUploadInfo()) },
            sendBatchProgress = listOf(0 to 1f, 1 to 0.256f),
            beforeSendBatchResult = { uploaded.await() },
            sendBatchResult = { _, _ -> Result.success(Unit) },
        )
        val presenter = createPresenter(isRichTextEditorEnabled = false, mediaSender = mediaSender)
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            val state = awaitState { it.attachments.size == 2 }
            state.eventSink(MessageComposerEvent.SendMessage)
            val uploadingState = awaitState { state ->
                state.attachments.map { it.status } == listOf(ComposerAttachmentStatus.Uploading(1f), ComposerAttachmentStatus.Uploading(0.25f))
            }
            assertThat(uploadingState.attachments.all { it.isSending }).isTrue()
            uploaded.complete(Unit)
            awaitState { it.attachments.isEmpty() }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a picture from the keyboard, pasted or dropped, waits in the tray as a copy, and the reply stays`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        val inserted = Uri.parse("content://keyboard/sticker")
        val copy = Uri.parse("content://app/cache/sticker.png")
        val opened = mutableListOf<Uri>()
        val presenter = createPresenter(
            insertedContentCopier = { uri ->
                opened += uri
                InsertedContent { InsertedContentCopy(copy, MimeTypes.Png) }
            },
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.eventSink(MessageComposerEvent.SetMode(aReplyMode()))
            initialState.eventSink(MessageComposerEvent.SendUri(inserted))
            val state = awaitState { it.attachments.size == 1 }
            val attachment = state.attachments.single()
            assertThat(opened).containsExactly(inserted)
            assertThat(attachment.localMedia.uri).isEqualTo(copy)
            assertThat(attachment.localMedia.info.mimeType).isEqualTo(MimeTypes.Png)
            assertThat(attachment.isImage).isTrue()
            assertThat(attachment.sendAsFile).isFalse()
            assertThat(state.mode).isInstanceOf(MessageComposerMode.Reply::class.java)
            // Nothing is sent before the user presses send.
            assertThat(mediaPreProcessor.processCallCount).isEqualTo(0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - an inserted picture that cannot be read is not added, and the user is told`() = runTest {
        val trays = ComposerAttachmentTrays()
        val presenter = createPresenter(insertedContentCopier = { null }, attachmentTrays = trays)
        presenter.test {
            awaitFirstItem().eventSink(MessageComposerEvent.SendUri(Uri.parse("content://keyboard/gone")))
            advanceUntilIdle()
            assertThat(snackbarDispatcher.snackbarMessage.first()?.messageResId).isEqualTo(R.string.screen_room_attachment_tray_insert_failed)
            assertThat(trays.trayFor(A_ROOM_ID, null).items).isEmpty()
            assertThat(mediaPreProcessor.processCallCount).isEqualTo(0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the tray keeps its items when the room is left and opened again, one tray per thread`() = runTest {
        localMediaFactory.fallbackMimeType = MimeTypes.Jpeg
        pickerProvider.givenMultipleResults(listOf(mockk(), mockk()))
        val trays = ComposerAttachmentTrays()
        createPresenter(attachmentTrays = trays).test {
            awaitFirstItem().eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            awaitState { it.attachments.size == 2 }
            cancelAndIgnoreRemainingEvents()
        }
        // The room's screen is opened again: a new presenter, the same session.
        createPresenter(attachmentTrays = trays).test {
            assertThat(awaitFirstItem().attachments).hasSize(2)
            cancelAndIgnoreRemainingEvents()
        }
        createPresenter(attachmentTrays = trays, threadRoot = A_THREAD_ID).test {
            assertThat(awaitFirstItem().attachments).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - media shared into the room wait in its tray, their text in the composer`() = runTest {
        val inbox = FakeSharedMediaInbox()
        val picture = Uri.parse("content://gallery/beach.jpg")
        val document = Uri.parse("content://files/notes.pdf")
        inbox.deliver(
            sessionId = A_SESSION_ID,
            roomId = A_ROOM_ID,
            content = ShareIntentData.Uris(
                text = "Look at this",
                uris = listOf(UriToShare(picture, MimeTypes.Jpeg), UriToShare(document, MimeTypes.Pdf)),
            ),
        )
        val presenter = createPresenter(isRichTextEditorEnabled = false, sharedMediaInbox = inbox)
        presenter.test {
            val state = awaitState { it.attachments.size == 2 }
            assertThat(state.attachments.map { it.localMedia.uri to it.isImage }).containsExactly(picture to true, document to false).inOrder()
            assertThat(state.attachments.none { it.sendAsFile }).isTrue()
            advanceUntilIdle()
            assertThat(state.textEditorState.messageMarkdown(FakePermalinkBuilder())).isEqualTo("Look at this")
            assertThat(mediaPreProcessor.processCallCount).isEqualTo(0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the composer of a thread does not take media shared into the room`() = runTest {
        val inbox = FakeSharedMediaInbox()
        inbox.deliver(A_SESSION_ID, A_ROOM_ID, ShareIntentData.Uris(text = null, uris = listOf(UriToShare(Uri.parse("content://a"), MimeTypes.Jpeg))))
        val trays = ComposerAttachmentTrays()
        val presenter = createPresenter(threadRoot = A_THREAD_ID, sharedMediaInbox = inbox, attachmentTrays = trays)
        presenter.test {
            awaitFirstItem()
            advanceUntilIdle()
            assertThat(trays.trayFor(A_ROOM_ID, A_THREAD_ID).items).isEmpty()
            assertThat(trays.trayFor(A_ROOM_ID, null).items).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun ReceiveTurbine<MessageComposerState>.awaitState(predicate: (MessageComposerState) -> Boolean): MessageComposerState {
        while (true) {
            val state = awaitItem()
            if (predicate(state)) return state
        }
    }

    private fun attachmentTrayOff() = FakeFeatureFlagService(initialState = mapOf(FeatureFlags.AttachmentTray.key to false))

    private fun anImageUploadInfo(file: File = File("/some/path")) = MediaUploadInfo.Image(
        file = file,
        imageInfo = ImageInfo(
            width = null,
            height = null,
            mimetype = MimeTypes.Jpeg,
            size = null,
            thumbnailInfo = null,
            thumbnailSource = null,
            blurhash = null,
        ),
        thumbnailFile = null,
    )

    private fun aFileUploadInfo() = MediaUploadInfo.AnyFile(
        file = File("/some/path"),
        fileInfo = FileInfo(mimetype = MimeTypes.Pdf, size = null, thumbnailInfo = null, thumbnailSource = null),
    )

    @Test
    fun `present - a message with a link is in the timeline at once, while its preview is still being made`() = runTest {
        val sent = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val timeline = FakeTimeline().apply {
            sendMessageLambda = sent
        }
        val previewMade = CompletableDeferred<Unit>()
        var preparing = 0
        val presenter = createPresenter(
            isRichTextEditorEnabled = false,
            room = FakeJoinedRoom(liveTimeline = timeline, typingNoticeResult = { Result.success(Unit) }),
            slashCommandService = FakeSlashCommandService(parseResult = { _, _, _ -> SlashCommand.NotACommand }),
            linkPreviewBundler = FakeLinkPreviewBundler(
                prepareLambda = { _, _, _ ->
                    preparing++
                    // The homeserver takes its time
                    previewMade.await()
                },
            ),
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.textEditorState.setMarkdown("Look: https://example.org/")
            advanceTimeBy(LINK_PREVIEWS_PREPARE_DELAY + 1.milliseconds)
            assertThat(preparing).isEqualTo(1)
            initialState.eventSink(MessageComposerEvent.SendMessage)
            // The fakes' calls take a millisecond each
            advanceTimeBy(50.milliseconds)
            // Sent while the preview is still being made
            sent.assertions().isCalledOnce().with(value("Look: https://example.org/"), any(), any(), any(), any())
            assertThat(previewMade.isCompleted).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a message is sent at once with the previews made while it was written`() = runTest {
        val sentWithPreviews = lambdaRecorder<String, String?, List<IntentionalMention>, String, Result<Unit>> { _, _, _, _ -> Result.success(Unit) }
        val timeline = FakeTimeline().apply {
            sendMessageWithExtraContentLambda = sentWithPreviews
        }
        var asked = 0
        val client = FakeMatrixClient().apply {
            getUrlPreviewLambda = {
                asked++
                Result.success("""{"og:title":"A walk along the harbour","og:site_name":"Example News"}""")
            }
        }
        val presenter = createPresenter(
            isRichTextEditorEnabled = false,
            room = FakeJoinedRoom(liveTimeline = timeline, typingNoticeResult = { Result.success(Unit) }),
            slashCommandService = FakeSlashCommandService(parseResult = { _, _, _ -> SlashCommand.NotACommand }),
            linkPreviewBundler = DefaultLinkPreviewBundler(
                matrixClient = client,
                repository = LinkPreviewRepository(client, InMemorySessionPreferencesStore(), backgroundScope),
                dispatchers = testCoroutineDispatchers(),
            ),
        )
        presenter.test {
            val initialState = awaitFirstItem()
            // Written in two steps: looked up once the text stays as it is
            initialState.textEditorState.setMarkdown("Look: https://example.org/")
            advanceTimeBy(LINK_PREVIEWS_PREPARE_DELAY / 2)
            initialState.textEditorState.setMarkdown("Look: https://example.org/a")
            advanceTimeBy(LINK_PREVIEWS_PREPARE_DELAY + 1.milliseconds)
            assertThat(asked).isEqualTo(1)

            initialState.eventSink(MessageComposerEvent.SendMessage)
            advanceTimeBy(50.milliseconds)
            sentWithPreviews.assertions().isCalledOnce().with(
                value("Look: https://example.org/a"),
                any(),
                any(),
                value(
                    """{"com.beeper.linkpreviews":[{"matched_url":"https://example.org/a",""" +
                        """"og:site_name":"Example News","og:title":"A walk along the harbour"}]}"""
                ),
            )
            // Nothing more was asked at sending
            assertThat(asked).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a link sent before its preview was looked up goes without one, at once`() = runTest {
        val sent = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val timeline = FakeTimeline().apply {
            sendMessageLambda = sent
        }
        val client = FakeMatrixClient().apply {
            getUrlPreviewLambda = { Result.success("""{"og:title":"A walk along the harbour"}""") }
        }
        val presenter = createPresenter(
            isRichTextEditorEnabled = false,
            room = FakeJoinedRoom(liveTimeline = timeline, typingNoticeResult = { Result.success(Unit) }),
            slashCommandService = FakeSlashCommandService(parseResult = { _, _, _ -> SlashCommand.NotACommand }),
            linkPreviewBundler = DefaultLinkPreviewBundler(
                matrixClient = client,
                repository = LinkPreviewRepository(client, InMemorySessionPreferencesStore(), backgroundScope),
                dispatchers = testCoroutineDispatchers(),
            ),
        )
        presenter.test {
            val initialState = awaitFirstItem()
            // Pasted and sent straight away
            initialState.textEditorState.setMarkdown("Look: https://example.org/")
            runCurrent()
            initialState.eventSink(MessageComposerEvent.SendMessage)
            advanceTimeBy(50.milliseconds)
            sent.assertions().isCalledOnce().with(value("Look: https://example.org/"), any(), any(), any(), any())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - in a thread, a message is sent without previews`() = runTest {
        val sent = lambdaRecorder<String, String?, List<IntentionalMention>, MsgType, Boolean, Result<Unit>> { _, _, _, _, _ -> Result.success(Unit) }
        val timeline = FakeTimeline().apply {
            sendMessageLambda = sent
        }
        val presenter = createPresenter(
            isRichTextEditorEnabled = false,
            room = FakeJoinedRoom(liveTimeline = timeline, typingNoticeResult = { Result.success(Unit) }),
            timeline = timeline,
            threadRoot = A_THREAD_ID,
            slashCommandService = FakeSlashCommandService(parseResult = { _, _, _ -> SlashCommand.NotACommand }),
            linkPreviewBundler = FakeLinkPreviewBundler(
                prepareLambda = { _, _, _ -> error("Not in a thread") },
                readyBundleForLambda = { _, _, _ -> error("Not in a thread") },
            ),
        )
        presenter.test {
            val initialState = awaitFirstItem()
            initialState.textEditorState.setMarkdown("Look: https://example.org/")
            initialState.eventSink(MessageComposerEvent.SendMessage)
            advanceUntilIdle()
            sent.assertions().isCalledOnce()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.createPresenter(
        room: JoinedRoom = FakeJoinedRoom(
            typingNoticeResult = { Result.success(Unit) }
        ),
        timeline: Timeline = room.liveTimeline,
        navigator: MessagesNavigator = FakeMessagesNavigator(),
        pickerProvider: PickerProvider = this@MessageComposerPresenterTest.pickerProvider,
        locationService: LocationService = FakeLocationService(true),
        sessionPreferencesStore: SessionPreferencesStore = InMemorySessionPreferencesStore(),
        mediaPreProcessor: MediaPreProcessor = this@MessageComposerPresenterTest.mediaPreProcessor,
        snackbarDispatcher: SnackbarDispatcher = this@MessageComposerPresenterTest.snackbarDispatcher,
        permissionPresenter: PermissionsPresenter = FakePermissionsPresenter(),
        permalinkBuilder: PermalinkBuilder = FakePermalinkBuilder(),
        permalinkParser: PermalinkParser = FakePermalinkParser(),
        mentionSpanProvider: MentionSpanProvider = MentionSpanProvider(
            permalinkParser = permalinkParser,
            mentionSpanFormatter = FakeMentionSpanFormatter(),
            mentionSpanTheme = MentionSpanTheme(A_USER_ID)
        ),
        textPillificator: TextPillificator = FakeTextPillificator(),
        isRichTextEditorEnabled: Boolean = true,
        draftService: ComposerDraftService = FakeComposerDraftService(),
        mediaOptimizationConfigProvider: FakeMediaOptimizationConfigProvider = FakeMediaOptimizationConfigProvider(),
        threadRoot: ThreadId? = null,
        slashCommandService: SlashCommandService = FakeSlashCommandService(),
        featureFlagService: FakeFeatureFlagService = FakeFeatureFlagService(),
        emojiPickerPresenter: EmojiPickerPresenter = fakeEmojiPickerPresenter(),
        addRecentEmoji: AddRecentEmoji = AddRecentEmoji { Result.success(Unit) },
        mediaSender: MediaSender? = null,
        maxUploadSizeProvider: MaxUploadSizeProvider = MaxUploadSizeProvider { Result.success(Long.MAX_VALUE) },
        temporaryUriDeleter: TemporaryUriDeleter = FakeTemporaryUriDeleter {},
        insertedContentCopier: InsertedContentCopier = InsertedContentCopier { uri -> InsertedContent { InsertedContentCopy(uri, null) } },
        sharedMediaInbox: SharedMediaInbox = FakeSharedMediaInbox(),
        attachmentTrays: ComposerAttachmentTrays = ComposerAttachmentTrays(),
        linkPreviewBundler: LinkPreviewBundler = FakeLinkPreviewBundler(),
    ) = MessageComposerPresenter(
        navigator = navigator,
        sessionCoroutineScope = this,
        threadRoot = threadRoot,
        room = room,
        mediaPickerProvider = pickerProvider,
        sessionPreferencesStore = sessionPreferencesStore,
        localMediaFactory = localMediaFactory,
        mediaSenderFactory = MediaSenderFactory { timelineMode ->
            mediaSender ?: DefaultMediaSender(
                preProcessor = mediaPreProcessor,
                room = room,
                timelineMode = timelineMode,
                mediaOptimizationConfigProvider = {
                    MediaOptimizationConfig(
                        compressImages = true,
                        videoCompressionPreset = VideoCompressionPreset.STANDARD
                    )
                }
            )
        },
        snackbarDispatcher = snackbarDispatcher,
        analyticsService = analyticsService,
        locationService = locationService,
        messageComposerContext = DefaultMessageComposerContext(),
        richTextEditorStateFactory = TestRichTextEditorStateFactory(),
        roomAliasSuggestionsDataSource = FakeRoomAliasSuggestionsDataSource(),
        permissionsPresenterFactory = FakePermissionsPresenterFactory(permissionPresenter),
        permalinkParser = permalinkParser,
        permalinkBuilder = permalinkBuilder,
        timelineController = TimelineController(
            room = room,
            liveTimeline = timeline,
            roomCoroutineScope = backgroundScope,
            dispatchers = testCoroutineDispatchers(),
        ),
        draftService = draftService,
        mentionSpanProvider = mentionSpanProvider,
        pillificationHelper = textPillificator,
        suggestionsProcessor = SuggestionsProcessor(slashCommandService = slashCommandService),
        mediaOptimizationConfigProvider = mediaOptimizationConfigProvider,
        maxUploadSizeProvider = maxUploadSizeProvider,
        temporaryUriDeleter = temporaryUriDeleter,
        notificationConversationService = notificationConversationService,
        slashCommandService = slashCommandService,
        featureFlagService = featureFlagService,
        contentScannerService = { _, _ -> },
        contentValidationCache = InMemoryEventContentValidationCache(),
        dispatchers = testCoroutineDispatchers(useUnconfinedTestDispatcher = true),
        insertedContentCopier = insertedContentCopier,
        sharedMediaInbox = sharedMediaInbox,
        attachmentTrays = attachmentTrays,
        linkPreviewBundler = linkPreviewBundler,
        emojiPickerPresenterFactory = fakeEmojiPickerPresenterFactory(emojiPickerPresenter),
        getRecentEmojis = EmptyGetRecentEmojis,
        addRecentEmoji = addRecentEmoji,
    ).apply {
        isTesting = true
        showTextFormatting = isRichTextEditorEnabled
    }

    private suspend fun <T> ReceiveTurbine<T>.awaitFirstItem(): T {
        skipItems(1)
        return awaitItem()
    }
}

fun anEditMode(
    eventOrTransactionId: EventOrTransactionId = AN_EVENT_ID.toEventOrTransactionId(),
    message: String = A_MESSAGE,
) = MessageComposerMode.Edit(eventOrTransactionId, message)

fun anEditCaptionMode(
    eventOrTransactionId: EventOrTransactionId = AN_EVENT_ID.toEventOrTransactionId(),
    caption: String = A_CAPTION,
) = MessageComposerMode.EditCaption(
    eventOrTransactionId = eventOrTransactionId,
    content = caption,
)

fun aReplyMode() = MessageComposerMode.Reply(
    replyToDetails = InReplyToDetails.Loading(AN_EVENT_ID),
    hideImage = false,
)
