package com.kryon.launcher

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File

/**
 * One-tap diagnostics export.
 *
 * Builds a ZIP inside the app's private files dir, then hands it to the system share sheet through
 * a FileProvider URI. No storage permission is requested and nothing is written outside the app
 * sandbox; the receiving app gets a one-shot read grant.
 */
object DiagnosticsShare {

    /**
     * Wraps [zipFile] in a chooser intent. Returns null if the file is missing, so the caller can
     * show a real error instead of opening an empty sheet.
     */
    fun intentFor(context: Context, zipFile: File): Intent? {
        if (!zipFile.isFile) return null
        val authority = "${context.packageName}.fileprovider"
        val uri: Uri = runCatching {
            FileProvider.getUriForFile(context, authority, zipFile)
        }.getOrElse { return null }

        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Kryon Launcher diagnostics")
            putExtra(
                Intent.EXTRA_TEXT,
                "Kryon Launcher diagnostics archive. Contains app/instance facts, the full game log " +
                    "and the launch stage timeline. Session tokens and the account username are redacted."
            )
            clipData = ClipData.newUri(context.contentResolver, "kryon-diagnostics", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        // Target API 33+ needs the explicit grant for the picked receiver.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share Kryon diagnostics").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}

/**
 * Panel shown over the game view once the JVM exits, and available any time from the HUD.
 *
 * Deliberately explicit about what is and is not in the archive so the user knows they are not
 * handing over a token.
 */
@Composable
fun DiagnosticsSharePanel(
    state: DiagnosticsUiState,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xF20B0D14),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth(0.92f)
            .border(1.dp, Color(0x66B794F6), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Share diagnostics",
                color = Color(0xFFF1F5F9),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Builds a ZIP with the complete game log, the launch stage timeline, exit code " +
                    "and its origin, device/JRE/library facts and any JVM crash log. " +
                    "Session tokens and your account name are removed.",
                color = Color(0xFFA8B3CF),
                style = MaterialTheme.typography.bodySmall
            )

            when (state) {
                is DiagnosticsUiState.Idle -> Text(
                    text = "No archive built yet.",
                    color = Color(0xFFA8B3CF),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )

                is DiagnosticsUiState.Working -> Text(
                    text = state.message,
                    color = Color(0xFFFBBF24),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )

                is DiagnosticsUiState.Ready -> Text(
                    text = buildString {
                        appendLine("${state.fileName} (${state.sizeKb} KB)")
                        state.summary.forEach { appendLine("· $it") }
                        if (state.skipped.isNotEmpty()) {
                            state.skipped.forEach { appendLine("! $it") }
                        }
                    }.trim(),
                    color = Color(0xFF86EFAC),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )

                is DiagnosticsUiState.Failed -> Text(
                    text = state.message,
                    color = Color(0xFFFB7185),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // While an export runs the action is disabled: a second tap would start a second
                // writer on the same filename, and the two would race inside the ZIP.
                HudAction(
                    label = when (state) {
                        is DiagnosticsUiState.Ready -> "Rebuild"
                        is DiagnosticsUiState.Working -> "Building..."
                        else -> "Build ZIP"
                    },
                    enabled = state !is DiagnosticsUiState.Working,
                    onClick = onExport
                )
                if (state is DiagnosticsUiState.Ready) {
                    HudAction(label = "Share ZIP", highlight = true, onClick = onShare)
                }
                HudAction(label = "Close", onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun HudAction(
    label: String,
    highlight: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = when {
            !enabled -> Color(0x55131724)
            highlight -> Color(0xCCB794F6)
            else -> Color(0x99131724)
        },
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, Color(0x5564748B), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> Color(0x99F1F5F9)
                highlight -> Color.Black
                else -> Color(0xFFF1F5F9)
            },
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/** State machine for the export UI, kept free of Android types so it can be reasoned about. */
sealed interface DiagnosticsUiState {
    data object Idle : DiagnosticsUiState
    data class Working(val message: String) : DiagnosticsUiState
    data class Ready(
        val fileName: String,
        val sizeKb: Long,
        val summary: List<String>,
        val skipped: List<String>
    ) : DiagnosticsUiState
    data class Failed(val message: String) : DiagnosticsUiState
}
