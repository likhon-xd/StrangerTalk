package com.strangertalk.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.strangertalk.app.R
import com.strangertalk.app.domain.model.OnlineCountState
import com.strangertalk.app.ui.theme.Connected
import com.strangertalk.app.ui.theme.Muted
import com.strangertalk.app.ui.theme.SurfaceElevated

@Composable
fun OnlineCountPill(
    state: OnlineCountState,
    modifier: Modifier = Modifier,
) {
    val description = when (state) {
        OnlineCountState.Loading -> stringResource(R.string.online_count_loading)
        OnlineCountState.Unavailable -> stringResource(R.string.online_count_unavailable)
        is OnlineCountState.Available -> stringResource(
            if (state.count == 1) R.string.online_count_singular else R.string.online_count_plural,
            state.count,
        )
    }
    Row(
        modifier = modifier
            .background(SurfaceElevated, RoundedCornerShape(999.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val dotColor = when (state) {
            is OnlineCountState.Available -> Connected
            OnlineCountState.Loading, OnlineCountState.Unavailable -> Muted
        }
        Spacer(
            Modifier
                .size(8.dp)
                .background(dotColor, RoundedCornerShape(999.dp)),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.labelMedium,
            color = when (state) {
                is OnlineCountState.Available -> Color(0xFFE7E9EF)
                else -> Muted
            },
        )
    }
}
