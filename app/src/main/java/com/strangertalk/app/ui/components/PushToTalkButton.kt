package com.strangertalk.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.strangertalk.app.ui.theme.Ink
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SignalSoft

/**
 * Hold-to-talk control. Releases transmission on pointer up, pointer cancellation,
 * and composition disposal. When a screen reader is active, a tap toggles instead.
 */
@Composable
fun PushToTalkButton(
    transmitting: Boolean,
    enabled: Boolean,
    label: String,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accessibilityManager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    val accessibilityEnabled = accessibilityManager?.isTouchExplorationEnabled == true
    val currentPress by rememberUpdatedState(onPress)
    val currentRelease by rememberUpdatedState(onRelease)
    val currentToggle by rememberUpdatedState(onToggle)
    var held by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (held) currentRelease()
        }
    }

    val containerColor = when {
        transmitting -> MaterialTheme.colorScheme.primary
        !enabled -> Color(0xFF181A22)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val borderColor = when {
        transmitting -> SignalSoft
        !enabled -> Color(0xFF262A35)
        else -> Signal.copy(alpha = 0.55f)
    }

    Box(
        modifier = modifier
            .size(188.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(2.dp, borderColor, CircleShape)
            .then(
                if (accessibilityEnabled && enabled) {
                    Modifier.clickable(onClick = currentToggle)
                } else {
                    Modifier
                },
            )
            .pointerInput(enabled, accessibilityEnabled) {
                if (!enabled || accessibilityEnabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    held = true
                    currentPress()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.any { !it.pressed }) break
                        }
                    } finally {
                        held = false
                        currentRelease()
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                stateDescription = if (transmitting) "Transmitting" else "Listening"
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (enabled) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                contentDescription = null,
                tint = if (transmitting) Color(0xFF0B0C10) else if (enabled) Signal else Muted,
                modifier = Modifier.size(42.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (transmitting) Color(0xFF0B0C10) else if (enabled) Ink else Muted,
            )
        }
    }
}
