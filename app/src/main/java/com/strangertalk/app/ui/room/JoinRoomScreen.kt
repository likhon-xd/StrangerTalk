package com.strangertalk.app.ui.room

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.strangertalk.app.domain.model.EntryType
import com.strangertalk.app.ui.theme.Ink
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SurfaceElevated
import com.strangertalk.app.viewmodel.JoinRoomUiState

@Composable
fun JoinRoomScreen(
    uiState: JoinRoomUiState,
    demoMode: Boolean,
    onBack: () -> Unit,
    onEntryTypeChange: (EntryType) -> Unit,
    onCodeChange: (String) -> Unit,
    onJoin: () -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Midnight)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Join a connection", style = MaterialTheme.typography.titleLarge, color = Ink)
        }

        val explanation = when (uiState.entryType) {
            EntryType.INVITE_ONLY ->
                "Invite-only rooms connect two people who share a one-time code. " +
                    "The code is verified on our server before you enter."
            EntryType.MODERATED ->
                "Moderated rooms are opened and overseen by a trusted host. " +
                    "Your code is checked on our server before you enter."
        }
        Text(explanation, style = MaterialTheme.typography.bodyLarge, color = Muted)

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = uiState.entryType == EntryType.INVITE_ONLY,
                onClick = { onEntryTypeChange(EntryType.INVITE_ONLY) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            ) { Text("Invite-only") }
            SegmentedButton(
                selected = uiState.entryType == EntryType.MODERATED,
                onClick = { onEntryTypeChange(EntryType.MODERATED) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            ) { Text("Moderated") }
        }

        OutlinedTextField(
            value = uiState.code,
            onValueChange = onCodeChange,
            label = { Text("Invite code") },
            placeholder = { Text("e.g. HELLO42") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = Muted, modifier = Modifier.padding(end = 8.dp))
            Text(
                "No room lists or profiles. Codes are never used as identities.",
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
            )
        }

        if (demoMode) {
            Text(
                "Local preview: any code with 4+ characters opens a simulated room.",
                style = MaterialTheme.typography.bodyMedium,
                color = Signal,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated, RoundedCornerShape(12.dp))
                    .padding(14.dp),
            )
        }

        uiState.error?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.weight(1f))

        OutlinedButton(
            onClick = onCreate,
            enabled = !uiState.creating && !uiState.joining,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            if (uiState.creating) {
                CircularProgressIndicator(
                    color = Signal,
                    strokeWidth = 2.dp,
                    modifier = Modifier.height(20.dp),
                )
            } else {
                Text("Open room & wait")
            }
        }

        Button(
            onClick = onJoin,
            enabled = !uiState.joining,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Signal, contentColor = Midnight),
        ) {
            if (uiState.joining) {
                CircularProgressIndicator(
                    color = Midnight,
                    strokeWidth = 2.dp,
                    modifier = Modifier.height(20.dp),
                )
            } else {
                Text("Enter connection", style = MaterialTheme.typography.labelLarge)
            }
        }

    }
}

@Composable
fun AutoJoinScreen(
    joining: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onUseInvite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Midnight)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Finding a moderated room", style = MaterialTheme.typography.titleLarge, color = Ink)
        }

        Text(
            "Start Talking connects you to a room opened by a moderator. No invite code is needed.",
            style = MaterialTheme.typography.bodyLarge,
            color = Muted,
        )

        if (joining) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceElevated, RoundedCornerShape(12.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(color = Signal, strokeWidth = 2.dp)
                Text("Looking for an available room…", color = Ink)
            }
        }

        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = onRetry,
            enabled = !joining,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Signal, contentColor = Midnight),
        ) {
            Text(
                when {
                    joining -> "Finding room…"
                    error != null -> "Try again"
                    else -> "Find a room"
                },
            )
        }

        OutlinedButton(
            onClick = onUseInvite,
            enabled = !joining,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text("Use an invite code instead")
        }
    }
}
