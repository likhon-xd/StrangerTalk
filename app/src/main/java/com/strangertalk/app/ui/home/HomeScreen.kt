package com.strangertalk.app.ui.home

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
    modifier: Modifier = Modifier,
) {
    val signedIn = uiState.authState is AuthState.SignedIn
    Box(
        modifier = modifier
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
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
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

            uiState.update?.let { update ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceElevated, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Text(
                        "StrangerTalk ${update.version} is available",
                        style = MaterialTheme.typography.titleSmall,
                        color = Ink,
                    )
                    TextButton(onClick = { onOpenUpdate(update.releaseUrl) }) {
                        Text("Download update from GitHub")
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

            Spacer(Modifier.weight(1f))

            if (uiState.demoMode) {
                Text(
                    text = "Local preview · add google-services.json to connect to Firebase",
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

@Composable
private fun RowSafetyActions(
    onSafety: () -> Unit,
    onResetSession: () -> Unit,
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
    }
}
