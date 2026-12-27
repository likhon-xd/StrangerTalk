package com.strangertalk.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.strangertalk.app.R
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.ui.components.OnlineCountPill
import com.strangertalk.app.ui.components.SignalRings
import com.strangertalk.app.ui.community.CommunityDialog
import com.strangertalk.app.ui.review.SessionReviewDialog
import com.strangertalk.app.ui.theme.Ink
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SurfaceElevated
import com.strangertalk.app.viewmodel.HomeUiState

@Composable
fun HomeScreen(
    uiState: HomeUiState,
    busy: Boolean,
    onStartTalking: () -> Unit,
    onSafety: () -> Unit,
    onResetSession: () -> Unit,
    onRetrySignIn: () -> Unit,
    onOpenUpdate: (String) -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onSubmitPendingReview: (Int, String?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var showCommunityPrompt by remember { mutableStateOf(false) }
    var showReviewDialog by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        entered = true
    }
    LaunchedEffect(uiState.pendingReviewRoomId) {
        if (uiState.pendingReviewRoomId == null) showReviewDialog = false
    }

    val signedIn = uiState.authState is AuthState.SignedIn
    AnimatedVisibility(
        visible = entered,
        modifier = modifier.fillMaxSize(),
        enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 24 },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF151018), Midnight, Midnight),
                    ),
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Spacer(Modifier.height(4.dp))
                SignalRings(active = false, color = Signal, size = 124.dp)
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 3.sp),
                    color = Signal,
                )
                Text(
                    text = stringResource(R.string.headline),
                    style = MaterialTheme.typography.displayLarge,
                    color = Ink,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.home_explanation),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                OnlineCountPill(state = uiState.onlineCount)

                when (val auth = uiState.authState) {
                    is AuthState.Failed -> {
                        Text(
                            text = "Couldn't connect to Firebase: ${auth.message}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = onRetrySignIn) {
                            Text("Try again")
                        }
                    }
                    else -> Unit
                }

                AnimatedVisibility(visible = uiState.update != null) {
                    uiState.update?.let { update ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize()
                                .background(SurfaceElevated, RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(
                                "StrangerTalk ${update.version} is available",
                                style = MaterialTheme.typography.titleSmall,
                                color = Ink,
                            )
                            if (uiState.updateDownloadQueued) {
                                Text(
                                    stringResource(R.string.update_downloading_unmetered),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                            }
                            if (uiState.updateDownloadFailed) {
                                Text(
                                    stringResource(R.string.update_download_failed),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            TextButton(onClick = { onOpenUpdate(update.releaseUrl) }) {
                                Text(stringResource(R.string.open_release_page))
                            }
                        }
                    }
                }
                if (uiState.updateCheckFailed) {
                    Text(
                        "Couldn't check for updates. Check your connection and try again later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                        textAlign = TextAlign.Center,
                    )
                }

                if (uiState.pendingReviewRoomId != null) {
                    OutlinedButton(
                        onClick = { showReviewDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !uiState.reviewSubmitting,
                    ) {
                        Text(stringResource(R.string.review_last_conversation))
                    }
                }
                uiState.reviewMessage?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.pendingReviewRoomId == null) Signal
                        else MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                }

                if (uiState.demoMode) {
                    Text(
                        text = "Demo mode · rooms, users and count are simulated; no live audio",
                        style = MaterialTheme.typography.labelMedium,
                        color = Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceElevated, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    )
                }

                Button(
                    onClick = onStartTalking,
                    enabled = signedIn && !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Signal,
                        contentColor = Midnight,
                        disabledContainerColor = SurfaceElevated,
                        disabledContentColor = Muted,
                    ),
                ) {
                    Text(
                        text = if (busy && !signedIn) "Connecting…" else stringResource(R.string.start_talking),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.padding(horizontal = 6.dp))
                    Icon(Icons.Rounded.ArrowForward, contentDescription = null)
                }

                RowSafetyActions(
                    onSafety = onSafety,
                    onResetSession = onResetSession,
                    onCommunity = { showCommunityPrompt = true },
                    sessionEnabled = signedIn && !busy,
                )
                Text(
                    text = stringResource(R.string.tagline),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF666C80),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (showCommunityPrompt) {
        CommunityDialog(
            onDismiss = { showCommunityPrompt = false },
            onContinueTalking = {
                showCommunityPrompt = false
                onStartTalking()
            },
            onOpenLink = onOpenExternalUrl,
        )
    }
    if (showReviewDialog && uiState.pendingReviewRoomId != null) {
        SessionReviewDialog(
            submitting = uiState.reviewSubmitting,
            errorMessage = uiState.reviewMessage.takeIf { uiState.pendingReviewRoomId != null },
            onDismiss = { showReviewDialog = false },
            onSubmit = onSubmitPendingReview,
        )
    }
}

@Composable
private fun RowSafetyActions(
    onSafety: () -> Unit,
    onResetSession: () -> Unit,
    onCommunity: () -> Unit,
    sessionEnabled: Boolean,
) {
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onSafety) {
            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
            Text(stringResource(R.string.safety_help))
        }
        TextButton(onClick = onResetSession, enabled = sessionEnabled) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
            Text(stringResource(R.string.reset_session))
        }
        TextButton(onClick = onCommunity) {
            Text(stringResource(R.string.community_feedback))
        }
    }
}
