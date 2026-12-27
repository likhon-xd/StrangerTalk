package com.strangertalk.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.ui.home.HomeScreen
import com.strangertalk.app.ui.theme.StrangerTalkTheme
import com.strangertalk.app.viewmodel.HomeUiState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `renders headline, aggregate count, and start button`() {
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        authState = AuthState.SignedIn("uid-1"),
                        onlineCount = OnlineCountState.Available(7),
                    ),
                    busy = false,
                    onStartTalking = {},
                    onSafety = {},
                    onResetSession = {},
                    onRetrySignIn = {},
                )
            }
        }
        composeRule.onNodeWithText("Talk to a complete stranger.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("7 strangers online now").assertIsDisplayed()
        composeRule.onNodeWithText("Start Talking").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun `shows unavailable count and disabled start when signed out`() {
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        authState = AuthState.Failed("offline"),
                        onlineCount = OnlineCountState.Unavailable,
                    ),
                    busy = false,
                    onStartTalking = {},
                    onSafety = {},
                    onResetSession = {},
                    onRetrySignIn = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("Online count unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Start Talking").assertIsNotEnabled()
        composeRule.onNodeWithText("Try again").assertIsDisplayed()
    }

    @Test
    fun `safety entry triggers callback`() {
        var opened = false
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(authState = AuthState.SignedIn("uid-1")),
                    busy = false,
                    onStartTalking = {},
                    onSafety = { opened = true },
                    onResetSession = {},
                    onRetrySignIn = {},
                )
            }
        }
        composeRule.onNodeWithText("Safety & help").performClick()
        assertTrue(opened)
    }
}
