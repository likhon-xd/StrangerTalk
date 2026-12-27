package com.strangertalk.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.strangertalk.app.domain.model.AppUpdate
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.repository.UpdateDownloadStatus
import com.strangertalk.app.ui.community.CommunityLinks
import com.strangertalk.app.ui.home.HomeScreen
import com.strangertalk.app.ui.theme.StrangerTalkTheme
import com.strangertalk.app.viewmodel.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
                    onRetrySignIn = {},
                )
            }
        }
        composeRule.onNodeWithText("Talk to a random stranger.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("7 people online").assertIsDisplayed()
        composeRule.onNodeWithText("Start Talking").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun onlineCountUsesSingularForOnePerson() {
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        authState = AuthState.SignedIn("uid-1"),
                        onlineCount = OnlineCountState.Available(1),
                    ),
                    busy = false,
                    onStartTalking = {},
                    onSafety = {},
                    onRetrySignIn = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("1 person online").assertIsDisplayed()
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
                    onRetrySignIn = {},
                )
            }
        }
        composeRule.onNodeWithText("Safety & help").performClick()
        composeRule.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun socialIconsOpenCommunityLinks() {
        var openedUrl: String? = null
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(authState = AuthState.SignedIn("uid-1")),
                    busy = false,
                    onStartTalking = {},
                    onSafety = {},
                    onRetrySignIn = {},
                    onOpenExternalUrl = { openedUrl = it },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Telegram").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(CommunityLinks.TELEGRAM, openedUrl) }
        composeRule.onNodeWithContentDescription("Website").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("GitHub").assertIsDisplayed()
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

    @Test
    fun readyUpdateOffersInstallAction() {
        var installed = false
        composeRule.setContent {
            StrangerTalkTheme {
                HomeScreen(
                    uiState = HomeUiState(
                        authState = AuthState.SignedIn("uid-1"),
                        update = AppUpdate(
                            "9.9.9",
                            "https://github.com/likhon-oss/StrangerTalk/releases/tag/v9.9.9",
                        ),
                        updateDownloadStatus = UpdateDownloadStatus.READY,
                    ),
                    busy = false,
                    onStartTalking = {},
                    onSafety = {},
                    onRetrySignIn = {},
                    onInstallUpdate = { installed = true },
                )
            }
        }
        composeRule.onNodeWithText("Install update").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(installed) }
    }
}
