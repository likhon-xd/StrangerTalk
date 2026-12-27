package com.strangertalk.app.ui.safety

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.HearingDisabled
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.strangertalk.app.ui.theme.Ink
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SurfaceElevated
import com.strangertalk.app.ui.components.ThemeToggleButton

@Composable
fun SafetyScreen(
    onBack: () -> Unit,
    darkTheme: Boolean = true,
    onToggleTheme: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Midnight)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Text("Safety & privacy", style = MaterialTheme.typography.titleLarge, color = Ink)
            Spacer(Modifier.weight(1f))
            ThemeToggleButton(darkTheme = darkTheme, onToggle = onToggleTheme)
        }

        Text(
            "StrangerTalk connects you with a random stranger for anonymous, real-time voice chat. " +
                "You must be 18 or older. Anonymous sign-in does not verify your age or identity. " +
                "No public profile or invite code is needed.",
            style = MaterialTheme.typography.bodyLarge,
            color = Muted,
        )

        SafetyItem(Icons.Rounded.Lock, "No public profiles", "No names or public profiles are shown. Anonymous session IDs are used internally and do not verify who someone is.")
        SafetyItem(Icons.Rounded.HearingDisabled, "Press. Talk. Release. Listen.", "Your microphone is active only while you hold the talk button. The app does not record conversations.")
        SafetyItem(Icons.Rounded.Flag, "Report", "Send a reason and optional note to the report queue. Audio is never stored; review may not be immediate.")
        SafetyItem(Icons.Rounded.Block, "Block & leave", "Blocking ends your connection and prevents matching with the same person again. Leaving disconnects immediately.")
        SafetyItem(Icons.Rounded.Lock, "Aggregate count only", "The online number is a server-maintained total. There is no list of who is online.")

        Spacer(Modifier.height(12.dp))
        Text(
            "If you are in immediate danger, contact local emergency services.",
            style = MaterialTheme.typography.bodyMedium,
            color = Signal,
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceElevated, RoundedCornerShape(12.dp))
                .padding(14.dp),
        )
    }
}

@Composable
private fun SafetyItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceElevated, RoundedCornerShape(16.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Signal)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Ink)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = Muted)
        }
    }
}
