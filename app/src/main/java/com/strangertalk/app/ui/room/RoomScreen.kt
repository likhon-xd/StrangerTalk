package com.strangertalk.app.ui.room

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.strangertalk.app.R
import com.strangertalk.app.domain.model.ConnectionState
import com.strangertalk.app.domain.model.ReportReason
import com.strangertalk.app.domain.model.RoomSession
import com.strangertalk.app.domain.model.RoomType
import com.strangertalk.app.ui.components.PushToTalkButton
import com.strangertalk.app.ui.components.SignalRings
import com.strangertalk.app.ui.review.SessionReviewDialog
import com.strangertalk.app.ui.theme.Alert
import com.strangertalk.app.ui.theme.Connected
import com.strangertalk.app.ui.theme.Ink
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SurfaceElevated
import com.strangertalk.app.viewmodel.RoomUiState

@Composable
fun RoomScreen(
    session: RoomSession,
    uiState: RoomUiState,
    microphoneGranted: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onCancel: () -> Unit,
    onToggle: () -> Unit,
    onPermissionResult: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onAudioFocusLost: (Boolean) -> Unit,
    onLifecycleActive: (Boolean) -> Unit,
    onLeave: () -> Unit,
    onBlock: () -> Unit,
    onReportDialog: (Boolean) -> Unit,
    onSubmitReport: (ReportReason, String) -> Unit,
    onSetReviewPromptOpen: (Boolean) -> Unit = {},
    onOpenReviewForm: () -> Unit = {},
    onSetReviewFormOpen: (Boolean) -> Unit = {},
    onSubmitReview: (Int, String?) -> Unit = { _, _ -> },
    onSafetyInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(microphoneGranted) {
        if (microphoneGranted) onPermissionResult(true)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> onLifecycleActive(true)
                Lifecycle.Event.ON_STOP -> onLifecycleActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onLifecycleActive(false)
        }
    }

    val audioManager = remember {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as? AudioManager
    }
    DisposableEffect(uiState.transmitting) {
        if (!uiState.transmitting || audioManager == null) return@DisposableEffect onDispose { }
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener { focusChange ->
                if (focusChange in setOf(
                        AudioManager.AUDIOFOCUS_LOSS,
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                    )
                ) {
                    onAudioFocusLost(true)
                }
            }
            .build()
        audioManager.requestAudioFocus(request)
        onDispose { audioManager.abandonAudioFocusRequest(request) }
    }

    val (stateTitle, stateDetail, stateColor) = statePresentation(uiState.connectionState)
    val canSpeak = uiState.connectionState in setOf(
        ConnectionState.LISTENING,
        ConnectionState.TRANSMITTING,
        ConnectionState.REMOTE_SPEAKING,
    ) && !uiState.blocked
    val buttonLabel = when (uiState.connectionState) {
        ConnectionState.TRANSMITTING -> "TRANSMITTING"
        ConnectionState.REMOTE_SPEAKING -> "LISTENING"
        ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> "CONNECTING"
        ConnectionState.WAITING_FOR_PARTICIPANT -> "WAITING"
        else -> "HOLD TO TALK"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Midnight)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = if (session.type == RoomType.MODERATED) "Moderated room" else "Invite-only connection",
                    style = MaterialTheme.typography.labelMedium,
                    color = Signal,
                )
                Text("Anonymous", style = MaterialTheme.typography.titleLarge, color = Ink)
                if (session.type == RoomType.INVITE_ONLY && session.inviteCode != null) {
                    Text("Invite code: ${session.inviteCode}", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
            }
            IconButton(onClick = onLeave) {
                Icon(Icons.Rounded.CallEnd, contentDescription = stringResource(R.string.leave_room), tint = Alert)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceElevated, RoundedCornerShape(18.dp))
                .padding(vertical = 16.dp, horizontal = 16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(8.dp).background(stateColor, CircleShape))
                Text(stateTitle, style = MaterialTheme.typography.titleMedium, color = Ink)
            }
            Text(
                stateDetail,
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.weight(1f))

        SignalRings(
            active = uiState.transmitting || uiState.connectionState == ConnectionState.REMOTE_SPEAKING,
            color = if (uiState.connectionState == ConnectionState.REMOTE_SPEAKING) Connected else Signal,
            muted = uiState.connectionState == ConnectionState.DISCONNECTED,
        )

        PushToTalkButton(
            transmitting = uiState.transmitting,
            enabled = canSpeak,
            label = buttonLabel,
            onPress = onPress,
            onRelease = onRelease,
            onToggle = onToggle,
        )

        Text(
            text = "Press to talk. Release to listen.",
            style = MaterialTheme.typography.labelMedium,
            color = Muted,
        )

        Spacer(Modifier.weight(1f))

        uiState.notice?.let { notice ->
            Text(
                text = notice,
                style = MaterialTheme.typography.bodyMedium,
                color = Signal,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            )
        }

        if (uiState.strangerLeft && !uiState.reviewSubmitted && !uiState.reviewFormOpen) {
            TextButton(
                onClick = onOpenReviewForm,
                enabled = !uiState.reviewSubmitting,
            ) {
                Text(stringResource(R.string.review_leave_review))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TextButton(onClick = onBlock, enabled = !uiState.blocked) {
                Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text(stringResource(R.string.block_connection))
            }
            TextButton(onClick = { onReportDialog(true) }) {
                Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text(stringResource(R.string.report))
            }
            TextButton(onClick = onSafetyInfo) {
                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text("Safety")
            }
        }
    }

    if (uiState.showPermissionRationale) {
        AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(stringResource(R.string.permission_rationale_title)) },
            text = { Text(stringResource(R.string.permission_rationale_body)) },
            confirmButton = {
                TextButton(onClick = onRequestMicPermission) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { onPermissionResult(false) }) { Text("Not now") }
            },
        )
    }

    if (uiState.reportDialogOpen) {
        ReportDialog(
            onDismiss = { onReportDialog(false) },
            onSubmit = onSubmitReport,
        )
    }
    if (uiState.reviewPromptOpen) {
        AlertDialog(
            onDismissRequest = { onSetReviewPromptOpen(false) },
            title = { Text(stringResource(R.string.review_stranger_left_title)) },
            text = { Text(stringResource(R.string.review_stranger_left_body)) },
            confirmButton = {
                TextButton(onClick = onOpenReviewForm) {
                    Text(stringResource(R.string.review_leave_review))
                }
            },
            dismissButton = {
                TextButton(onClick = { onSetReviewPromptOpen(false) }) {
                    Text(stringResource(R.string.review_not_now))
                }
            },
        )
    }
    if (uiState.reviewFormOpen) {
        SessionReviewDialog(
            submitting = uiState.reviewSubmitting,
            errorMessage = uiState.reviewError,
            onDismiss = { onSetReviewFormOpen(false) },
            onSubmit = onSubmitReview,
        )
    }
}

private fun statePresentation(state: ConnectionState): Triple<String, String, Color> = when (state) {
    ConnectionState.CONNECTING -> Triple("Connecting", "Setting up an anonymous channel…", Muted)
    ConnectionState.LISTENING -> Triple("Listening", "Hold the button to speak", Connected)
    ConnectionState.TRANSMITTING -> Triple("Your turn to talk", "Release to listen", Signal)
    ConnectionState.REMOTE_SPEAKING -> Triple("Another participant is speaking", "Wait for your turn", Connected)
    ConnectionState.RECONNECTING -> Triple("Reconnecting", "Trying to restore the channel…", Signal)
    ConnectionState.DISCONNECTED -> Triple("Disconnected", "This connection has ended", Alert)
    ConnectionState.IDLE -> Triple("Idle", "", Muted)
    ConnectionState.WAITING_FOR_PARTICIPANT ->
        Triple("Waiting for a participant", "This room is open and waiting for someone to join", Muted)
}

@Composable
private fun ReportDialog(
    onDismiss: () -> Unit,
    onSubmit: (ReportReason, String) -> Unit,
) {
    var reason by remember { mutableStateOf(ReportReason.HARASSMENT) }
    var details by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report this connection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Only the reason and optional short note are sent. No audio is stored.", style = MaterialTheme.typography.bodyMedium, color = Muted)
                ReportReason.entries.forEach { entry ->
                    FilterChip(
                        selected = reason == entry,
                        onClick = { reason = entry },
                        label = { Text(entry.label) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(300) },
                    label = { Text("Anything else? (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(reason, details) }) { Text("Send report") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
