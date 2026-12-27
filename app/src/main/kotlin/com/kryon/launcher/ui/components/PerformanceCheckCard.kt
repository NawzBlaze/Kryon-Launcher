package com.kryon.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.performance.PerformanceDiagnosis

/**
 * "Why is my FPS low" — the findings from [PerformanceDiagnosis], in the player's Settings.
 *
 * It exists because "FPS kam aa raha hai" is not a bug report: on entry-level phones the
 * answer is sometimes physics (the GPU cannot fill the panel) and sometimes a stale
 * `maxFps:30` in `options.txt`. The card separates the two with the device's own numbers,
 * and it says nothing the launcher has not measured.
 *
 * Ordering matters and comes from the core: blockers first, then warnings, then notes. The
 * card never invents a finding — an empty list renders nothing at all.
 */
@Composable
fun PerformanceCheckCard(
    findings: List<PerformanceDiagnosis.Finding>,
    modifier: Modifier = Modifier
) {
    if (findings.isEmpty()) return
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
        }
    }
}

/** Blocker = error red, warning = amber, note = muted. No fourth colour for "fine". */
@Composable
private fun severityColor(severity: PerformanceDiagnosis.Severity): Color = when (severity) {
    PerformanceDiagnosis.Severity.BLOCKER -> MaterialTheme.colorScheme.error
    PerformanceDiagnosis.Severity.WARNING -> Color(0xFFF5B942)
    PerformanceDiagnosis.Severity.INFO -> MaterialTheme.colorScheme.primary
}
