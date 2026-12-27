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
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import com.strangertalk.app.ui.components.PushToTalkButton
import com.strangertalk.app.ui.components.SignalRings
import com.strangertalk.app.ui.components.OnlineCountPill
import com.strangertalk.app.ui.components.ThemeToggleButton
import com.strangertalk.app.ui.review.SessionReviewDialog
import com.strangertalk.app.ui.theme.Alert
import com.strangertalk.app.ui.theme.Connected
import com.strangertalk.app.ui.theme.Ink
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SurfaceElevated
import com.strangertalk.app.viewmodel.RoomUiState
import com.strangertalk.app.domain.model.OnlineCountState
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun RoomScreen(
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
    onlineCount: OnlineCountState = OnlineCountState.Loading,
    darkTheme: Boolean = true,
    onToggleTheme: () -> Unit = {},
    onCaptionConsent: (Boolean) -> Unit = {},
    onLocalCaption: (String, Boolean) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var captionNotice by remember { mutableStateOf<String?>(null) }
    var captionSupportChecking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val latestOnCaption = rememberUpdatedState(onLocalCaption)
    val latestOnCaptionFailure = rememberUpdatedState<() -> Unit>({
        captionNotice = "On-device captions stopped. Voice chat can continue normally."
    })
    val captionRecognizer = remember(context) {
        OnDeviceCaptionRecognizer(
            context = context,
            onCaption = { text, isFinal -> latestOnCaption.value(text, isFinal) },
            onFailure = { latestOnCaptionFailure.value() },
        )
    }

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

    val recognizeCaptions = CaptionConsentGate.shouldRecognize(
        localConsent = uiState.localCaptionConsent,
        remoteConsent = uiState.remoteCaptionConsent,
        transmitting = uiState.transmitting && !uiState.blocked,
    )
    LaunchedEffect(recognizeCaptions) {
        if (recognizeCaptions) {
            captionRecognizer.start(Locale.getDefault().toLanguageTag())
        } else {
            captionRecognizer.stop()
        }
    }
    DisposableEffect(captionRecognizer) {
        onDispose { captionRecognizer.stop() }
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
        ConnectionState.TRANSMITTING -> "TALKING"
        ConnectionState.REMOTE_SPEAKING -> "LISTENING"
        ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> "CONNECTING"
        ConnectionState.WAITING_FOR_PARTICIPANT -> "WAITING"
        else -> "PRESS TO TALK"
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PRIVATE VOICE SESSION",
                    style = MaterialTheme.typography.labelMedium,
                    color = Signal,
                )
                Text(
                    text = if (uiState.strangerLeft) "Stranger left" else headerStatus(uiState.connectionState),
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
            }
            ThemeToggleButton(darkTheme = darkTheme, onToggle = onToggleTheme)
            IconButton(onClick = {
                captionRecognizer.stop()
                onCaptionConsent(false)
                onLeave()
            }) {
                Icon(Icons.Rounded.CallEnd, contentDescription = stringResource(R.string.leave_room), tint = Alert)
            }
        }

        OnlineCountPill(state = onlineCount)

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
            onRelease = {
                captionRecognizer.stop()
                onRelease()
            },
            onToggle = {
                if (uiState.transmitting) captionRecognizer.stop()
                onToggle()
            },
        )

        Text(
            text = "Press to talk. Release to listen.",
            style = MaterialTheme.typography.labelMedium,
            color = Muted,
        )

        Button(
            onClick = {
                if (uiState.localCaptionConsent) {
                    captionRecognizer.stop()
                    captionNotice = null
                    onCaptionConsent(false)
                } else if (!captionSupportChecking) {
                    scope.launch {
                        captionSupportChecking = true
                        captionNotice = "Checking on-device speech support…"
                        val supported = captionRecognizer.isSupported(Locale.getDefault().toLanguageTag())
                        captionSupportChecking = false
                        if (supported) {
                            captionNotice = null
                            onCaptionConsent(true)
                        } else {
                            captionNotice = "On-device captions aren't supported on this device or for this language."
                        }
                    }
                }
            },
            enabled = !captionSupportChecking && uiState.connectionState != ConnectionState.DISCONNECTED,
        ) {
            Text(
                when {
                    captionSupportChecking -> "Checking support…"
                    uiState.localCaptionConsent -> "Turn captions off"
                    uiState.remoteCaptionConsent -> "Agree to captions"
                    else -> "Enable on-device captions"
                },
            )
        }
        Text(
            text = captionNotice ?: when {
                uiState.localCaptionConsent && uiState.remoteCaptionConsent ->
                    "Both people agreed. Recognition stays on this device; captions are not saved."
                uiState.remoteCaptionConsent ->
                    "The stranger agreed. Enable captions to consent too; recognition stays off until then."
                uiState.localCaptionConsent ->
                    "Waiting for the stranger to agree. Captions stay off until both people opt in."
                else -> "Optional. Both people must agree. On-device only; unsupported devices won't transcribe."
            },
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            textAlign = TextAlign.Center,
        )
        if (uiState.localCaptionConsent && uiState.remoteCaptionConsent) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("You: ${uiState.localCaption}", style = MaterialTheme.typography.bodyMedium, color = Ink)
                Text("Stranger: ${uiState.remoteCaption}", style = MaterialTheme.typography.bodyMedium, color = Ink)
            }
        }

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

        if (
            uiState.pendingReviewRoomId != null &&
            !uiState.reviewFormOpen &&
            !uiState.reviewPromptOpen
        ) {
            TextButton(
                onClick = onOpenReviewForm,
                enabled = !uiState.reviewSubmitting,
            ) {
                Icon(Icons.Rounded.RateReview, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text(
                    stringResource(
                        if (uiState.strangerLeft) R.string.review_leave_review
                        else R.string.review_last_conversation,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            if (uiState.hasPeerInRoom) {
                TextButton(
                    onClick = {
                        captionRecognizer.stop()
                        onCaptionConsent(false)
                        onBlock()
                    },
                    enabled = !uiState.blocked,
                ) {
                    Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text(stringResource(R.string.block_connection))
                }
                TextButton(onClick = { onReportDialog(true) }) {
                    Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text(stringResource(R.string.report))
                }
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

@Composable
private fun statePresentation(state: ConnectionState): Triple<String, String, Color> = when (state) {
    ConnectionState.CONNECTING -> Triple("Connecting", "Setting up a private voice channel…", Muted)
    ConnectionState.LISTENING -> Triple("Listening", "Press the button to talk, release to listen", Connected)
    ConnectionState.TRANSMITTING -> Triple("You're talking", "Release the button to listen", Signal)
    ConnectionState.REMOTE_SPEAKING -> Triple("Stranger is talking", "Wait for your turn", Connected)
    ConnectionState.RECONNECTING -> Triple("Reconnecting", "Trying to restore the channel…", Signal)
    ConnectionState.DISCONNECTED -> Triple("Disconnected", "This conversation has ended", Alert)
    ConnectionState.IDLE -> Triple("Idle", "", Muted)
    ConnectionState.WAITING_FOR_PARTICIPANT ->
        Triple("Finding a stranger", "Hang tight — you'll connect as soon as someone joins", Muted)
}

private fun headerStatus(state: ConnectionState): String = when (state) {
    ConnectionState.REMOTE_SPEAKING -> "Stranger is talking"
    ConnectionState.TRANSMITTING -> "You're talking"
    ConnectionState.LISTENING -> "Connected"
    ConnectionState.RECONNECTING -> "Reconnecting"
    ConnectionState.DISCONNECTED -> "Stranger left"
    ConnectionState.IDLE -> "Starting voice"
    ConnectionState.CONNECTING -> "Connecting"
    ConnectionState.WAITING_FOR_PARTICIPANT -> "Finding a stranger"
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
