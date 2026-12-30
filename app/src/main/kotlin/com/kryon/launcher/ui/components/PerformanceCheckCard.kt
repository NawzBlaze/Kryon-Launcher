package com.kryon.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.performance.PerformanceDiagnosis
import com.kryon.launcher.ui.theme.KryonStatus

/**
 * The "max speed" action as the card needs it: the numbers it would write, and whether the
 * last application can still be undone in this session.
 */
data class MaxSpeedOffer(
    val scalePercent: Int,
    val renderDistance: Int,
    val canUndo: Boolean
)

/**
 * "Why is my FPS low" — the findings from [PerformanceDiagnosis], in the player's Settings.
 *
 * It exists because "FPS kam aa raha hai" is not a bug report: on entry-level phones the
 * answer is sometimes physics (the GPU cannot fill the panel) and sometimes a stale
 * `maxFps:30` in `options.txt`. The card separates the two with the device's own numbers,
 * and it says nothing the launcher has not measured.
 *
 * The max-speed action lives *inside* the card rather than as a button floating under it:
 * it is the answer to a finding, not a separate feature, and a lone "Apply" button next to
 * a list of problems read like an advert. Applying it is reversible for the rest of the
 * session (undo), so the tap is not a one-way door.
 */
@Composable
fun PerformanceCheckCard(
    findings: List<PerformanceDiagnosis.Finding>,
    maxSpeedOffer: MaxSpeedOffer? = null,
    onApplyMaxSpeed: () -> Unit = {},
    onUndoMaxSpeed: () -> Unit = {},
    sharpOffer: MaxSpeedOffer? = null,
    onApplySharp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (findings.isEmpty() && maxSpeedOffer == null && sharpOffer == null) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Performance check",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Built from this profile: the panel rate, the session it last measured, " +
                    "the options.txt it will launch with, the renderer and the mods that are " +
                    "actually installed.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            findings.forEach { finding ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .size(7.dp)
                            .background(severityColor(finding.severity), CircleShape)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = finding.title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = finding.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (finding.action.isNotBlank()) {
                            Text(
                                text = finding.action,
                                style = MaterialTheme.typography.labelSmall,
                                color = severityColor(finding.severity)
                            )
                        }
                    }
                }
            }

            if (maxSpeedOffer != null) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                )
                Text(
                    text = "Max speed mode",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${maxSpeedOffer.scalePercent}% render scale and " +
                        "${maxSpeedOffer.renderDistance} chunks for this profile. Your FPS cap " +
                        "stays at the screen's rate — this cuts the work, it does not lower a " +
                        "ceiling. What the phone actually holds is measured after you play.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = onApplyMaxSpeed) { Text("Apply") }
                    if (maxSpeedOffer.canUndo) {
                        TextButton(onClick = onUndoMaxSpeed) { Text("Undo") }
                    }
                }
            }

            if (sharpOffer != null) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                )
                Text(
                    text = "Sharp mode (CPU-bound phones)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${sharpOffer.scalePercent}% render scale and " +
                        "${sharpOffer.renderDistance} chunks for this profile. On a phone whose " +
                        "CPU is the limit, pixels are cheap and chunks are expensive — so this " +
                        "trades view distance for a sharper image instead of shrinking the " +
                        "picture for the same frame rate. Your FPS cap stays at the screen's rate.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(onClick = onApplySharp) { Text("Apply") }
                    if (sharpOffer.canUndo) {
                        TextButton(onClick = onUndoMaxSpeed) { Text("Undo") }
                    }
                }
            }
        }
    }
}

/** Blocker = error red, warning = amber, note = muted. No fourth colour for "fine". */
@Composable
private fun severityColor(severity: PerformanceDiagnosis.Severity): Color = when (severity) {
    PerformanceDiagnosis.Severity.BLOCKER -> MaterialTheme.colorScheme.error
    PerformanceDiagnosis.Severity.WARNING -> KryonStatus.warning
    PerformanceDiagnosis.Severity.INFO -> MaterialTheme.colorScheme.primary
}
