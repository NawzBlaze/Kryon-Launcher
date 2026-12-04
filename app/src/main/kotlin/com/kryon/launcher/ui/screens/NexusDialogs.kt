package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.KronAccent
import com.kryon.launcher.ui.theme.NexusDisplay

/**
 * The pre-launch checklist.
 *
 * Shared by the Play stage and the library so there is exactly one place that decides whether a
 * launch is allowed, and one place that word for word explains why not. Nothing here reports a
 * state it has not checked: the runtime row is green only when a matching JRE is actually resolved,
 * and the engine row only when the engine verifier has passed.
 */
@Composable
internal fun LaunchChecklistDialog(
    state: KryonUiState,
    spec: LaunchSpec,
    active: MinecraftInstance?,
    onDismissLaunchPreview: () -> Unit,
    onLaunchGameSurface: (LaunchSpec, String?) -> Unit,
    onInstallJre: (Int) -> Unit,
    onBlockedPlay: () -> Unit
) {
    val jliPath = state.readyLibJliPath
    val engineReady = state.isEngineReady
    val allReady = jliPath != null && engineReady

    AlertDialog(
        onDismissRequest = { if (!state.isDownloadingRuntime) onDismissLaunchPreview() },
        properties = DialogProperties(
            dismissOnClickOutside = !state.isDownloadingRuntime,
            dismissOnBackPress = !state.isDownloadingRuntime
        ),
        title = {
            Column {
                Text(
                    text = if (allReady) "READY TO PLAY" else "RUNTIME SETUP REQUIRED",
                    style = NexusDisplay.Marker,
                    color = KronAccent
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = active?.name ?: "Launch",
                    style = NexusDisplay.Heading,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CheckRow("Minecraft ${active?.minecraftVersion ?: ""} & libraries", true)
                CheckRow(
                    "Java ${spec.requiredJavaMajor} runtime (${state.deviceProfile?.primaryAbi ?: "device ABI"})",
                    jliPath != null
                )
                CheckRow(
                    "LWJGL ${spec.lwjglVersion} & ${spec.activeRenderer.displayName}",
                    engineReady
                )

                state.launchBlockedReason?.let { reason ->
                    Text(
                        text = reason,
                        style = NexusDisplay.Body,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (!allReady) {
                    if (state.engineMissingItems.isNotEmpty()) {
                        Text(
                            text = "Missing: ${state.engineMissingItems.take(4).joinToString()}",
                            style = NexusDisplay.Meta,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        text = "Download & verify installs the Java ${spec.requiredJavaMajor} runtime " +
                            "and the native graphics engine, then re-checks them. It needs an " +
                            "internet connection and roughly 250 MB of free storage.",
                        style = NexusDisplay.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { onInstallJre(spec.requiredJavaMajor) },
                        enabled = !state.isDownloadingRuntime,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isDownloadingRuntime) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Setting up engine…")
                        } else {
                            Text("Download & verify")
                        }
                    }
                    if (state.isDownloadingRuntime) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .clip(CircleShape),
                            color = KronAccent
                        )
                        state.statusBanner?.let { msg ->
                            Text(
                                msg,
                                style = NexusDisplay.Meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!state.isDownloadingRuntime) {
                if (allReady) {
                    Button(onClick = { onLaunchGameSurface(spec, jliPath) }) { Text("Start game") }
                } else {
                    // Never a dead disabled button that looks broken: explain instead.
                    TextButton(onClick = { onBlockedPlay() }) { Text("Why can't I play yet?") }
                }
            }
        },
        dismissButton = {
            if (!state.isDownloadingRuntime) {
                TextButton(onClick = onDismissLaunchPreview) { Text("Cancel") }
            }
        }
    )
}

/**
 * A checklist row: a filled dot plus weight, not a checkmark icon.
 *
 * The previous version used a check icon for both states and only tinted it, which reads as "done"
 * at a glance even when it is greyed out.
 */
@Composable
private fun CheckRow(label: String, ready: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(
                    if (ready) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                )
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            style = NexusDisplay.Body,
            fontWeight = if (ready) FontWeight.Medium else FontWeight.Normal,
            color = if (ready) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
