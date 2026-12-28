package com.kryon.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * What the feedback card needs to draw, flattened from the ViewModel's send state.
 *
 * A flat snapshot rather than the sealed state class: a screen should not have to know
 * about dispatchers, HTTP or `session_perf.txt` to render three buttons and a line of text.
 */
data class PerformanceFeedbackUi(
    /** Exactly what would be uploaded, or null while nothing has been measured. */
    val preview: String? = null,
    val sending: Boolean = false,
    val sent: Boolean = false,
    val nothingMeasured: Boolean = false,
    val error: String? = null
)

/**
 * The opt-in performance report card.
 *
 * The design problem was trust: a "send us your data" button in a launcher is exactly the
 * thing players (rightly) ignore. So the card shows the payload *before* the button — the
 * numbers the phone already measured, in the same words the report uses — and says what is
 * not in it. Nothing is uploaded until the player taps, there is no consent screen at first
 * launch, and "Share instead" works when the server does not.
 */
@Composable
fun PerformanceFeedbackCard(
    ui: PerformanceFeedbackUi,
    onRefresh: () -> Unit,
    onSend: (note: String) -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    // I-44: this is now the only feedback surface, so it also owns the optional note the
    // old Play-screen dialog offered (free-text notes are the most useful part of a report).
    var note by remember { mutableStateOf("") }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Performance feedback",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Your phone already measured how the last session ran. Send those numbers " +
                    "to the Kryon team so the next release is tuned on real devices instead of guesses. " +
                    "It happens only when you tap — no timer, no account, no first-launch prompt.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when {
                ui.sent -> StatusRow(
                    text = "Report sent. Thank you — this is the data that shapes the next build.",
                    tint = MaterialTheme.colorScheme.primary
                )
                ui.sending -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Sending…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                !ui.error.isNullOrBlank() -> StatusRow(
                    text = ui.error,
                    tint = MaterialTheme.colorScheme.error
                )
                else -> Unit
            }

            val preview = ui.preview
            if (preview != null) {
                // The payload, shown as the team will read it: model, sustained FPS against
                // the panel rate, then the profile line.
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else if (!ui.sending && !ui.sent && ui.error.isNullOrBlank()) {
                Text(
                    // Not a failure: a fresh install genuinely has nothing measured yet, and
                    // saying "nothing yet, here is how to get it" beats a disabled button.
                    text = "Nothing measured yet — play a world for a minute and this fills in with " +
                        "that session's FPS, panel rate and settings.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (preview != null) {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    placeholder = { Text("e.g. Smooth after 30s, stutters in the Nether…") },
                    singleLine = true,
                    enabled = !ui.sending && !ui.sent,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(
                    onClick = { onSend(note) },
                    enabled = preview != null && !ui.sending && !ui.sent,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(if (ui.sent) "Sent" else "Send report")
                }
                TextButton(
                    onClick = onShare,
                    enabled = preview != null && !ui.sending
                ) {
                    Text("Share instead")
                }
                // Refresh only where it means something: with a payload on screen the card
                // already rebuilt itself when Settings opened, so a third button was noise.
                if (preview == null) {
                    TextButton(onClick = onRefresh) {
                        Text("Check again")
                    }
                }
            }
            Text(
                text = "Includes: phone model, Android version, RAM, panel Hz, sustained/average/worst FPS, " +
                    "tier, renderer, mod count and the profile's settings. Never your worlds, your account " +
                    "or your files.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            )
        }
    }
}

@Composable
private fun StatusRow(text: String, tint: androidx.compose.ui.graphics.Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Check,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = tint
        )
    }
}
