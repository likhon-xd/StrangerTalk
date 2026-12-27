package com.strangertalk.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val StrangerTalkColors = darkColorScheme(
    primary = Signal,
    onPrimary = Midnight,
    secondary = SignalSoft,
    onSecondary = Midnight,
    tertiary = Connected,
    background = Midnight,
    onBackground = Ink,
    surface = Surface,
    onSurface = Ink,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = Muted,
    outline = Outline,
    error = Alert,
    onError = Color.White,
)

@Composable
fun StrangerTalkTheme(
    content: @Composable () -> Unit,
) {
    // The product direction is dark-first on every device.
    isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = StrangerTalkColors,
        typography = StrangerTalkTypography,
        content = content,
    )
}
