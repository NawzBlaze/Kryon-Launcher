package com.kryon.launcher.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.runtime.UserFeedback

/** Flattened send state so the dialog does not depend on coroutine or HTTP types. */
data class UserFeedbackUi(
    val sending: Boolean = false,
    val sent: Boolean = false,
    val error: String? = null
)

/** Entry point in Settings → Help & feedback. */
@Composable
fun UserFeedbackCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                RoundedCornerShape(18.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Help & feedback",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Report a bug or share a suggestion directly with the Kryon team. " +
                    "Nothing is sent until you review and submit it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onOpen) {
                Text("Bug report / Suggestion")
            }
        }
    }
}

/**
 * Root-owned dialog: keeping it above the animated tabs preserves a half-written report
 * when the player checks another screen. Contact is optional and is never saved to a
 * saved-instance Bundle; it lives only for this dialog's composition.
 */
@Composable
fun UserFeedbackDialog(
    ui: UserFeedbackUi,
    onDismiss: () -> Unit,
    onSend: (UserFeedback.Kind, String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    var kind by remember { mutableStateOf(UserFeedback.Kind.BUG) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    val sending = ui.sending
    val sent = ui.sent
    val titleTooLong = title.length > UserFeedback.MAX_TITLE_CHARS
    val descriptionTooLong = description.length > UserFeedback.MAX_DESCRIPTION_CHARS

    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        title = { Text("Bug report / Suggestion", fontWeight = FontWeight.Bold) },
        modifier = modifier,
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tell us what happened or what you would like to see. " +
                        "We include your app version, Android/device basics and the active " +
                        "Minecraft profile (version, loader and renderer). No account, worlds, " +
                        "server addresses or files are attached. Please do not paste passwords.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = kind == UserFeedback.Kind.BUG,
                        onClick = { kind = UserFeedback.Kind.BUG; localError = null },
                        label = { Text("Bug report") },
                        enabled = !sending && !sent
                    )
                    FilterChip(
                        selected = kind == UserFeedback.Kind.SUGGESTION,
                        onClick = { kind = UserFeedback.Kind.SUGGESTION; localError = null },
                        label = { Text("Suggestion") },
                        enabled = !sending && !sent
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; localError = null },
                    label = { Text("Short title") },
                    singleLine = true,
                    enabled = !sending && !sent,
                    isError = titleTooLong,
                    supportingText = {
                        Text("${title.length}/${UserFeedback.MAX_TITLE_CHARS}")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it; localError = null },
                    label = {
                        Text(if (kind == UserFeedback.Kind.BUG) "What happened?" else "Your suggestion")
                    },
                    placeholder = {
                        Text(if (kind == UserFeedback.Kind.BUG) {
                            "Steps to reproduce, what you expected, and what happened…"
                        } else {
                            "Describe the feature or improvement…"
                        })
                    },
                    minLines = 4,
                    enabled = !sending && !sent,
                    isError = descriptionTooLong,
                    supportingText = {
                        Text("${description.length}/${UserFeedback.MAX_DESCRIPTION_CHARS}")
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = contact,
                    onValueChange = { contact = it },
                    label = { Text("Contact (optional)") },
                    placeholder = { Text("Discord or email, only if you want a reply") },
                    singleLine = true,
                    enabled = !sending && !sent,
                    modifier = Modifier.fillMaxWidth()
                )
                (localError ?: ui.error)?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (sent) {
                    Text(
                        text = "Sent to the Kryon team. Thank you!",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val candidate = UserFeedback.Submission(
                        kind = kind,
                        title = title,
                        description = description,
                        appVersion = "validation-only"
                    )
                    val error = UserFeedback.validationError(candidate)
                    if (error != null) {
                        localError = error
                    } else {
                        localError = null
                        onSend(kind, title, description, contact)
                    }
                },
                enabled = !sending && !sent
            ) {
                Text(
                    when {
                        sending -> "Sending…"
                        sent -> "Sent ✓"
                        else -> "Submit"
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !sending) {
                Text(if (sent) "Close" else "Cancel")
            }
        }
    )
}
