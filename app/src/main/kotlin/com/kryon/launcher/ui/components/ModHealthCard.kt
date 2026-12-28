package com.kryon.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.modplatform.ModHealthScanner
import com.kryon.launcher.ui.theme.KryonStatus

/**
 * "This will crash before you launch it" — the mod problems that are visible
 * from the file names alone, shown on the Play screen where they are still
 * cheap to fix.
 *
 * The card is deliberately quiet when the folder is healthy: nothing is
 * rendered. When there are issues it shows the worst one, its consequence and
 * the single safe fix (disable the duplicate/foreign jar), with the rest folded
 * into a count so the screen never becomes a wall of warnings.
 */
@Composable
fun ModHealthCard(
    issues: List<ModHealthScanner.Issue>,
    onFix: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (issues.isEmpty()) return
    val worst = issues.first()
    // An issue is fixable when there is something to *do*: disable a jar, or
    // install the dependency it is asking for. The Fabric API warning used to ship
    // without either, so the card explained a crash that could actually — see the
    // Play flow — be repaired in one tap, and offered no button at all.
    val fixable = issues.any { it.disableFileNames.isNotEmpty() || it.installSlugs.isNotEmpty() }
    var confirmFix by remember { mutableStateOf(false) }
    val accent = when (worst.severity) {
        ModHealthScanner.Severity.BLOCKER -> MaterialTheme.colorScheme.error
        ModHealthScanner.Severity.WARNING -> KryonStatus.warning
        ModHealthScanner.Severity.INFO -> MaterialTheme.colorScheme.secondary
    }

    KryonCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = when (worst.severity) {
                        ModHealthScanner.Severity.BLOCKER -> "WILL CRASH"
                        ModHealthScanner.Severity.WARNING -> "WARNING"
                        ModHealthScanner.Severity.INFO -> "NOTE"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
        }
        Text(
            text = worst.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = worst.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (issues.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                issues.drop(1).take(3).forEach { issue ->
                    Text(
                        text = "• ${issue.title}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // I-43: six issues used to read as four. Say how many are folded away
                // instead of letting the card quietly under-report the folder.
                val hidden = issues.size - 4
                if (hidden > 0) {
                    Text(
                        text = "and $hidden more issue${if (hidden == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (fixable) {
            // See the confirm matrix in docs/INTERFACE_AUDIT_2026-12.md §9: this button
            // disables jars, so it says which ones first and the Play screen offers an undo.
            OutlinedButton(onClick = { confirmFix = true }) {
                Text(worst.actionLabel ?: "Fix it")
            }
        }
    }

    if (confirmFix) {
        val disableTargets = issues.flatMap { it.disableFileNames }.distinct()
        val installTargets = issues.flatMap { it.installSlugs }.distinct()
        AlertDialog(
            onDismissRequest = { confirmFix = false },
            title = { Text("Fix these mod problems?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (disableTargets.isNotEmpty()) {
                        Text(
                            text = "Disables ${disableTargets.size} file" +
                                (if (disableTargets.size == 1) "" else "s") + ":\n" +
                                disableTargets.joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (installTargets.isNotEmpty()) {
                        Text(
                            text = "Installs: " + installTargets.joinToString(),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        text = "Disabled files stay on disk — Undo on this screen turns them back on.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmFix = false
                    onFix()
                }) { Text("Fix now") }
            },
            dismissButton = {
                TextButton(onClick = { confirmFix = false }) { Text("Cancel") }
            }
        )
    }
}
