package com.strangertalk.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFF7A4D),
    onPrimary = Color(0xFF0B0C10),
    secondary = Color(0xFFFFB38F),
    onSecondary = Color(0xFF0B0C10),
    tertiary = Color(0xFF5EE0A8),
    background = Color(0xFF0B0C10),
    onBackground = Color(0xFFF4F2EE),
    surface = Color(0xFF14161D),
    onSurface = Color(0xFFF4F2EE),
    surfaceVariant = Color(0xFF1E212B),
    onSurfaceVariant = Color(0xFF9DA3B4),
    outline = Color(0xFF2C303D),
    error = Color(0xFFFF4D6D),
    onError = Color.White,
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB54123),
    onPrimary = Color.White,
    secondary = Color(0xFF8F3418),
    onSecondary = Color.White,
    tertiary = Color(0xFF126B49),
    onTertiary = Color.White,
    background = Color(0xFFF7F5F2),
    onBackground = Color(0xFF201D1B),
    surface = Color(0xFFFFFBF8),
    onSurface = Color(0xFF201D1B),
    surfaceVariant = Color(0xFFECE7E1),
    onSurfaceVariant = Color(0xFF514A45),
    outline = Color(0xFF827872),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

@Composable
fun StrangerTalkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = StrangerTalkTypography,
        content = content,
    )
}
