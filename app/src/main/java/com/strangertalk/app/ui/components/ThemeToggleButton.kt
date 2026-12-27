package com.strangertalk.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.strangertalk.app.R
import com.strangertalk.app.ui.theme.Signal

@Composable
fun ThemeToggleButton(
    darkTheme: Boolean,
    onToggle: () -> Unit,
) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
            contentDescription = stringResource(
                if (darkTheme) R.string.theme_switch_light else R.string.theme_switch_dark,
            ),
            tint = Signal,
        )
    }
}
