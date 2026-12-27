package com.strangertalk.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Midnight: Color
    @Composable get() = MaterialTheme.colorScheme.background
val Surface: Color
    @Composable get() = MaterialTheme.colorScheme.surface
val SurfaceElevated: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val Outline: Color
    @Composable get() = MaterialTheme.colorScheme.outline
val Ink: Color
    @Composable get() = MaterialTheme.colorScheme.onBackground
val Muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Signal: Color
    @Composable get() = MaterialTheme.colorScheme.primary
val SignalSoft: Color
    @Composable get() = MaterialTheme.colorScheme.secondary
val Alert: Color
    @Composable get() = MaterialTheme.colorScheme.error
val Connected: Color
    @Composable get() = MaterialTheme.colorScheme.tertiary
