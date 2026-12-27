package com.strangertalk.app.ui.match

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.strangertalk.app.R
import com.strangertalk.app.ui.components.SignalRings
import com.strangertalk.app.ui.components.ThemeToggleButton
import com.strangertalk.app.ui.theme.Ink
import com.strangertalk.app.ui.theme.Midnight
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.Signal
import com.strangertalk.app.ui.theme.SurfaceElevated
import com.strangertalk.app.viewmodel.MatchUiState

@Composable
fun MatchingScreen(
    uiState: MatchUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    darkTheme: Boolean = true,
    onToggleTheme: () -> Unit = {},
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
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = Ink,
                )
            }
            Text(
                text = stringResource(R.string.match_title),
                style = MaterialTheme.typography.titleLarge,
                color = Ink,
            )
            Spacer(Modifier.weight(1f))
            ThemeToggleButton(darkTheme = darkTheme, onToggle = onToggleTheme)
        }

        Text(
            text = stringResource(R.string.match_explanation),
            style = MaterialTheme.typography.bodyLarge,
            color = Muted,
        )

        SignalRings(
            active = uiState.searching,
            color = Signal,
            size = 120.dp,
            muted = !uiState.searching,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceElevated, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.searching) {
                CircularProgressIndicator(color = Signal, strokeWidth = 2.dp)
                Text(stringResource(R.string.match_searching), color = Ink)
            } else {
                Text(
                    text = stringResource(
                        if (uiState.error != null) R.string.match_failed else R.string.match_ready,
                    ),
                    color = Muted,
                )
            }
        }

        uiState.error?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.weight(1f))

        Button(
            onClick = onRetry,
            enabled = !uiState.searching,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Signal,
                contentColor = Midnight,
                disabledContainerColor = SurfaceElevated,
                disabledContentColor = Muted,
            ),
        ) {
            Text(
                text = stringResource(
                    if (uiState.searching) R.string.match_searching_button else R.string.match_find_button,
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}
