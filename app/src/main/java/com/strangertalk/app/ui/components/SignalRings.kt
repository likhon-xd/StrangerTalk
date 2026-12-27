package com.strangertalk.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SurfaceElevated

@Composable
fun SignalRings(
    active: Boolean,
    color: Color = Signal,
    modifier: Modifier = Modifier,
    size: Dp = 240.dp,
    muted: Boolean = false,
) {
    val surfaceElevated = SurfaceElevated
    val transition = rememberInfiniteTransition(label = "signal-rings")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring-progress",
    )

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val center = this.center
            val maxRadius = size.toPx() / 2f
            if (active) {
                repeat(3) { index ->
                    val phase = (progress + index / 3f) % 1f
                    val radius = maxRadius * (0.28f + 0.72f * phase)
                    val alpha = (1f - phase) * 0.55f
                    drawCircle(
                        color = color.copy(alpha = alpha),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            } else {
                drawCircle(
                    color = surfaceElevated,
                    radius = maxRadius * 0.72f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawCircle(
                    color = color.copy(alpha = 0.18f),
                    radius = maxRadius * 0.45f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }
        Icon(
            imageVector = if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
            contentDescription = null,
            tint = if (active) color else Color(0xFF6B7285),
            modifier = Modifier.size(size * 0.26f),
        )
    }
}
