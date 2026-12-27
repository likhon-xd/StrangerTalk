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
import com.strangertalk.app.ui.community.CommunityLinks
import com.strangertalk.app.ui.theme.StrangerTalkTheme
import com.strangertalk.app.viewmodel.HomeUiState
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersHeadlineCountAndStartButton() {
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
    fun showsUnavailableCountAndDisabledStartWhenSignedOut() {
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
    fun safetyEntryTriggersCallback() {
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
        composeRule.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun communityPromptOffersTelegramFeedbackAndContinueActions() {
        var openedUrl: String? = null
        var startedTalking = false
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(authState = AuthState.SignedIn("uid-1")),
                    busy = false,
                    onStartTalking = { startedTalking = true },
                    onSafety = {},
                    onResetSession = {},
                    onRetrySignIn = {},
                    onOpenExternalUrl = { openedUrl = it },
                )
            }
        }

        composeRule.onNodeWithText("Community & feedback").performClick()
        composeRule.onNodeWithText("Join us on Telegram").assertIsDisplayed()
        composeRule.onNodeWithText("Suggest a feature").assertIsDisplayed()
        composeRule.onNodeWithText("Report a bug").assertIsDisplayed()
        composeRule.onNodeWithText("Contribute on GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Join us on Telegram").performClick()
        composeRule.runOnIdle { assertEquals(CommunityLinks.TELEGRAM, openedUrl) }

        composeRule.onNodeWithText("Start Talking").performClick()
        composeRule.runOnIdle { assertTrue(startedTalking) }
    }

    @Test
    fun communityPromptCanContinueDirectlyToRoomEntry() {
        var startedTalking = false
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(authState = AuthState.SignedIn("uid-1")),
                    busy = false,
                    onStartTalking = { startedTalking = true },
                    onSafety = {},
                    onResetSession = {},
                    onRetrySignIn = {},
                )
            }
        }

        composeRule.onNodeWithText("Community & feedback").performClick()
        composeRule.onNodeWithText("Continue to Start Talking").performClick()
        composeRule.runOnIdle { assertTrue(startedTalking) }
    }

    @Test
    fun pendingConversationCanBeReviewedFromHome() {
        var submittedRating: Int? = null
        var submittedComment: String? = null
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        authState = AuthState.SignedIn("uid-1"),
                        pendingReviewRoomId = "room-1",
                    ),
                    busy = false,
                    onStartTalking = {},
                    onSafety = {},
                    onResetSession = {},
                    onRetrySignIn = {},
                    onSubmitPendingReview = { rating, comment ->
                        submittedRating = rating
                        submittedComment = comment
                    },
                )
            }
        }

        composeRule.onNodeWithText("Review your last conversation").performClick()
        composeRule.onNodeWithText("Review this conversation").assertIsDisplayed()
        composeRule.onNodeWithText("3").performClick()
        composeRule.onNodeWithText("Submit review").performClick()

        composeRule.runOnIdle {
            assertEquals(3, submittedRating)
            assertEquals(null, submittedComment)
        }
    }
}
