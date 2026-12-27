package com.strangertalk.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.strangertalk.app.domain.model.ConnectionState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.ui.room.RoomScreen
import com.strangertalk.app.ui.theme.StrangerTalkTheme
import com.strangertalk.app.viewmodel.RoomUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class RoomScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val session = RoomSession("room-1", RoomType.INVITE_ONLY, 2, null)

    private fun render(state: RoomUiState, onSubmitReport: (ReportReason, String) -> Unit = { _, _ -> }) {
        composeRule.setContent {
            StrangerTalkTheme {
                RoomScreen(
                    session = session,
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
                )
            }
        }
    }

    @Test
    fun showsListeningStateAndSafetyControls() {
        render(RoomUiState(connectionState = ConnectionState.LISTENING))
        composeRule.onNodeWithText("Listening").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("HOLD TO TALK").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Leave room").assertIsDisplayed()
        composeRule.onNodeWithText("Block connection").assertIsDisplayed()
        composeRule.onNodeWithText("Report").assertIsDisplayed()
    }

    @Test
    fun showsTransmittingState() {
        render(RoomUiState(connectionState = ConnectionState.TRANSMITTING, transmitting = true))
        composeRule.onNodeWithText("Your turn to talk").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("TRANSMITTING").assertIsDisplayed()
    }

    @Test
    fun showsRemoteSpeakingState() {
        render(RoomUiState(connectionState = ConnectionState.REMOTE_SPEAKING))
        composeRule.onNodeWithText("Another participant is speaking").assertIsDisplayed()
    }

    @Test
    fun showsDisconnectedState() {
        render(RoomUiState(connectionState = ConnectionState.DISCONNECTED))
        composeRule.onNodeWithText("Disconnected").assertIsDisplayed()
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
