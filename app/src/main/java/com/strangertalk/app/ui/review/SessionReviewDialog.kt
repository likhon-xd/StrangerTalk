package com.strangertalk.app.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.strangertalk.app.R

@Composable
fun SessionReviewDialog(
    submitting: Boolean,
    errorMessage: String? = null,
    onDismiss: () -> Unit,
    onSubmit: (rating: Int, comment: String?) -> Unit,
) {
    var rating by remember { mutableIntStateOf(5) }
    var comment by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.review_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.review_prompt))
                errorMessage?.let { message ->
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    (1..5).forEachIndexed { index, value ->
                        SegmentedButton(
                            selected = rating == value,
                            onClick = { rating = value },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = 5),
                        ) {
                            Text(value.toString())
                        }
                    }
                }
                OutlinedTextField(
                    value = comment,
                    onValueChange = { comment = it.take(300) },
                    label = { Text(stringResource(R.string.review_comment_label)) },
                    supportingText = { Text("${comment.length}/300") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !submitting,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(rating, comment.trim().takeIf(String::isNotEmpty)) },
                enabled = !submitting,
            ) {
                Text(stringResource(R.string.review_submit))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text(stringResource(R.string.review_not_now))
            }
        },
    )
}
