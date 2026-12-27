package com.strangertalk.app.ui.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.strangertalk.app.R

@Composable
fun CommunityDialog(
    onDismiss: () -> Unit,
    onContinueTalking: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.community_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.community_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                CommunityAction(
                    R.string.community_telegram,
                    Icons.AutoMirrored.Rounded.Send,
                    iconTint = Color(0xFF26A5E4),
                ) {
                    onOpenLink(CommunityLinks.TELEGRAM)
                    onDismiss()
                }
                CommunityAction(R.string.community_suggest, Icons.Rounded.Lightbulb) {
                    onOpenLink(CommunityLinks.FEATURE_SUGGESTION)
                    onDismiss()
                }
                CommunityAction(R.string.community_report_bug, Icons.Rounded.BugReport) {
                    onOpenLink(CommunityLinks.BUG_REPORT)
                    onDismiss()
                }
                CommunityAction(R.string.community_contribute, Icons.Rounded.Code) {
                    onOpenLink(CommunityLinks.CONTRIBUTE)
                    onDismiss()
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(
                    onClick = onContinueTalking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.community_continue))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.community_not_now))
                }
            }
        },
    )
}

@Composable
private fun CommunityAction(
    label: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color? = null,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        if (iconTint == null) {
            Icon(icon, contentDescription = null)
        } else {
            Icon(icon, contentDescription = null, tint = iconTint)
        }
        Spacer(Modifier.weight(1f))
        Text(stringResource(label))
        Spacer(Modifier.weight(1f))
    }
}
