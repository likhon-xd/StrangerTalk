package com.strangertalk.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.strangertalk.app.domain.model.ConnectionState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomSnapshot
import com.strangertalk.app.domain.model.RoomStatus
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.domain.model.Speaker
import com.strangertalk.app.ui.room.RoomScreen
import com.strangertalk.app.ui.theme.StrangerTalkTheme
import com.strangertalk.app.viewmodel.RoomUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun render(
        state: RoomUiState,
        onSubmitReport: (ReportReason, String) -> Unit = { _, _ -> },
        onSubmitReview: (Int, String?) -> Unit = { _, _ -> },
    ) {
        composeRule.setContent {
            StrangerTalkTheme {
                RoomScreen(
                    uiState = state,
                    microphoneGranted = false,
                    onPress = {},
                    onRelease = {},
                    onCancel = {},
                    onToggle = {},
                    onPermissionResult = {},
                    onRequestMicPermission = {},
                    onAudioFocusLost = {},
                    onLifecycleActive = {},
                    onLeave = {},
                    onBlock = {},
                    onReportDialog = {},
                    onSubmitReport = onSubmitReport,
                    onSafetyInfo = {},
                    onSubmitReview = onSubmitReview,
                )
            }
        }
    }

    private fun snapshot(status: RoomStatus, peerUid: String?) = RoomSnapshot(
        roomId = "room-1",
        status = status,
        type = RoomType.RANDOM,
        participantCount = if (peerUid == null) 1 else 2,
        capacity = 2,
        speaker = Speaker.NONE,
        peerUid = peerUid,
    )

    @Test
    fun showsListeningStateAndSafetyControls() {
        render(
            RoomUiState(
                connectionState = ConnectionState.LISTENING,
                snapshot = snapshot(RoomStatus.ACTIVE, "peer-1"),
            ),
        )
        composeRule.onNodeWithText("Listening").assertIsDisplayed()
        composeRule.onNodeWithText("Press to talk. Release to listen.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("PRESS TO TALK").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Leave room").assertIsDisplayed()
        composeRule.onNodeWithText("Block connection").assertIsDisplayed()
        composeRule.onNodeWithText("Report").assertIsDisplayed()
    }

    @Test
    fun blockAndReportRequireAnActiveRoomWithAPeerUid() {
        render(
            RoomUiState(
                connectionState = ConnectionState.WAITING_FOR_PARTICIPANT,
                snapshot = snapshot(RoomStatus.PENDING, null),
            ),
        )
        composeRule.onAllNodesWithText("Block connection").assertCountEquals(0)
        composeRule.onAllNodesWithText("Report").assertCountEquals(0)
        composeRule.onNodeWithText("Safety").assertIsDisplayed()

        render(
            RoomUiState(
                connectionState = ConnectionState.LISTENING,
                snapshot = snapshot(RoomStatus.ACTIVE, null),
            ),
        )
        composeRule.onAllNodesWithText("Block connection").assertCountEquals(0)
        composeRule.onAllNodesWithText("Report").assertCountEquals(0)

        render(
            RoomUiState(
                connectionState = ConnectionState.LISTENING,
                snapshot = snapshot(RoomStatus.ACTIVE, "peer-1"),
            ),
        )
        composeRule.onNodeWithText("Block connection").assertIsDisplayed()
        composeRule.onNodeWithText("Report").assertIsDisplayed()

        render(
            RoomUiState(
                connectionState = ConnectionState.DISCONNECTED,
                snapshot = snapshot(RoomStatus.CLOSED, "peer-1"),
            ),
        )
        composeRule.onAllNodesWithText("Block connection").assertCountEquals(0)
        composeRule.onAllNodesWithText("Report").assertCountEquals(0)
    }

    @Test
    fun showsTransmittingState() {
        render(RoomUiState(connectionState = ConnectionState.TRANSMITTING, transmitting = true))
        composeRule.onNodeWithText("You're talking").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("TALKING").assertIsDisplayed()
    }

    @Test
    fun showsRemoteSpeakingState() {
        render(RoomUiState(connectionState = ConnectionState.REMOTE_SPEAKING))
        composeRule.onNodeWithText("Stranger is talking").assertIsDisplayed()
    }

    @Test
    fun showsWaitingState() {
        render(RoomUiState(connectionState = ConnectionState.WAITING_FOR_PARTICIPANT))
        composeRule.onNodeWithText("Finding a stranger").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("WAITING").assertIsDisplayed()
    }

    @Test
    fun showsDisconnectedState() {
        render(RoomUiState(connectionState = ConnectionState.DISCONNECTED))
        composeRule.onNodeWithText("Disconnected").assertIsDisplayed()
    }

    @Test
    fun captionsRequireBothPeopleToOptIn() {
        render(RoomUiState(remoteCaptionConsent = true, remoteCaption = "hello"))
        composeRule.onNodeWithText("The stranger agreed. Enable captions to consent too; recognition stays off until then.")
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("Stranger: hello").assertCountEquals(0)

        render(
            RoomUiState(
                localCaptionConsent = true,
                remoteCaptionConsent = true,
                localCaption = "Hi there",
                remoteCaption = "Hello",
            ),
        )
        composeRule.onNodeWithText("You: Hi there").assertIsDisplayed()
        composeRule.onNodeWithText("Stranger: Hello").assertIsDisplayed()
        composeRule.onNodeWithText("Both people agreed. Recognition stays on this device; captions are not saved.")
            .assertIsDisplayed()
    }

    @Test
    fun promptsForReviewWhenStrangerLeaves() {
        render(
            RoomUiState(
                connectionState = ConnectionState.DISCONNECTED,
                strangerLeft = true,
                reviewPromptOpen = true,
                pendingReviewRoomId = "room-1",
            ),
        )
        composeRule.onNodeWithText("Stranger left the chat").assertIsDisplayed()
        composeRule.onNodeWithText("Leave a review").assertIsDisplayed()
    }

    @Test
    fun showsPendingReviewButtonFromEarlierSession() {
        var openReview = false
        composeRule.setContent {
            StrangerTalkTheme {
                RoomScreen(
                    uiState = RoomUiState(
                        connectionState = ConnectionState.WAITING_FOR_PARTICIPANT,
                        pendingReviewRoomId = "old-room",
                    ),
                    microphoneGranted = false,
                    onPress = {},
                    onRelease = {},
                    onCancel = {},
                    onToggle = {},
                    onPermissionResult = {},
                    onRequestMicPermission = {},
                    onAudioFocusLost = {},
                    onLifecycleActive = {},
                    onLeave = {},
                    onBlock = {},
                    onReportDialog = {},
                    onSubmitReport = { _, _ -> },
                    onOpenReviewForm = { openReview = true },
                    onSafetyInfo = {},
                )
            }
        }
        composeRule.onNodeWithText("Review your last conversation").performClick()
        composeRule.runOnIdle { assertEquals(true, openReview) }
    }

    @Test
    fun submitsSelectedConversationRating() {
        var submittedRating: Int? = null
        render(
            RoomUiState(
                connectionState = ConnectionState.DISCONNECTED,
                strangerLeft = true,
                reviewFormOpen = true,
            ),
            onSubmitReview = { rating, _ -> submittedRating = rating },
        )

        composeRule.onNodeWithText("Review this conversation").assertIsDisplayed()
        composeRule.onNodeWithText("2").performClick()
        composeRule.onNodeWithText("Submit review").performClick()

        composeRule.runOnIdle { assertEquals(2, submittedRating) }
    }

    @Test
    fun reportDialogSubmitsSelectedReason() {
        var submitted: ReportReason? = null
        render(
            RoomUiState(connectionState = ConnectionState.LISTENING, reportDialogOpen = true),
            onSubmitReport = { reason, _ -> submitted = reason },
        )
        composeRule.onNodeWithText("Threats or safety concern").performClick()
        composeRule.onNodeWithText("Send report").performClick()
        composeRule.runOnIdle { assertEquals(ReportReason.THREATS, submitted) }
    }
}
