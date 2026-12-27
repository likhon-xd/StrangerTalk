package com.strangertalk.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.strangertalk.app.R
import com.strangertalk.app.domain.model.AuthState
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.domain.repository.UpdateDownloadStatus
import com.strangertalk.app.ui.community.CommunityLinks
import com.strangertalk.app.ui.components.OnlineCountPill
import com.strangertalk.app.ui.components.SignalRings
import com.strangertalk.app.ui.components.ThemeToggleButton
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
    onRetrySignIn: () -> Unit,
    onOpenUpdate: (String) -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onSubmitPendingReview: (Int, String?) -> Unit = { _, _ -> },
    darkTheme: Boolean = true,
    onToggleTheme: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        ThemeToggleButton(darkTheme = darkTheme, onToggle = onToggleTheme)
                    }
                Box(contentAlignment = Alignment.Center) {
                    SignalRings(active = false, color = Signal, size = 124.dp)
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0B0C10)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier
                                .size(48.dp)
                                .graphicsLayer(scaleX = 2f, scaleY = 2f),
                        )
                    }
                }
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
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
                OnlineCountPill(state = uiState.onlineCount)

                when (val auth = uiState.authState) {
                    is AuthState.Failed -> {
                        Text(
                            text = "Couldn't connect: ${auth.message}",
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
                                .background(SurfaceElevated, RoundedCornerShape(14.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.update_available, update.version),
                                style = MaterialTheme.typography.titleSmall,
                                color = Ink,
                            )
                            when (uiState.updateDownloadStatus) {
                                UpdateDownloadStatus.DOWNLOADING -> Text(
                                    stringResource(R.string.update_downloading),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                                UpdateDownloadStatus.READY -> {
                                    Text(
                                        stringResource(R.string.update_ready),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted,
                                    )
                                    Button(
                                        onClick = onInstallUpdate,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Signal,
                                            contentColor = Midnight,
                                        ),
                                    ) {
                                        Text(stringResource(R.string.update_install))
                                    }
                                }
                                UpdateDownloadStatus.FAILED -> Text(
                                    stringResource(R.string.update_download_failed),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                UpdateDownloadStatus.NONE -> Text(
                                    stringResource(R.string.update_available_on_github),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Muted,
                                )
                            }
                            uiState.updateInstallMessage?.let { message ->
                                Text(
                                    text = message,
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
                        stringResource(R.string.update_check_failed),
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
                        Icon(
                            Icons.Rounded.RateReview,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp),
                        )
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
                        text = stringResource(R.string.demo_mode_notice),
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
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                }

                TextButton(onClick = onSafety) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                    Text(stringResource(R.string.safety_help))
                }

                Text(
                    text = stringResource(R.string.community_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = Ink,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SocialLink(
                        icon = Icons.AutoMirrored.Rounded.Send,
                        label = stringResource(R.string.social_telegram),
                        tint = Color(0xFF26A5E4),
                        onClick = { onOpenExternalUrl(CommunityLinks.TELEGRAM) },
                    )
                    SocialLink(
                        icon = Icons.Rounded.Code,
                        label = stringResource(R.string.social_github),
                        tint = Ink,
                        onClick = { onOpenExternalUrl(CommunityLinks.GITHUB) },
                    )
                }

                Text(
                    text = stringResource(R.string.tagline),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF666C80),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    if (showReviewDialog && uiState.pendingReviewRoomId != null) {
        SessionReviewDialog(
            submitting = uiState.reviewSubmitting,
            errorMessage = uiState.reviewMessage?.takeIf { it != "Thanks for your review." },
            onDismiss = { showReviewDialog = false },
            onSubmit = onSubmitPendingReview,
        )
    }
}

@Composable
private fun SocialLink(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = label, tint = tint)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}
