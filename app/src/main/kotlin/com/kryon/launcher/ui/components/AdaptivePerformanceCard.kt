package com.kryon.launcher.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.performance.AdaptiveProfile

/**
 * Kryon 1.0 — "Adaptive Engine" summary shown in Settings.
 *
 * Surfaces what the adaptive layer actually decided for this phone:
 * GPU class, device score, starting scale, DRS floor and the thermal
 * budget. Before this, the plan was invisible — users only saw the
 * consequences (a slow first frame, a mysteriously capped scale).
 * [profile] is null until the first bootstrap, in which case nothing renders.
 */
@Composable
fun AdaptivePerformanceCard(
    profile: AdaptiveProfile?,
    refreshRateHz: Int? = null,
    modifier: Modifier = Modifier
) {
    if (profile == null) return
    KryonCard(modifier = modifier) {
        SectionHeader("Adaptive Engine")
        Text(
            text = profile.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KryonStatChip(label = "GPU", value = profile.gpuClass.name.lowercase().replaceFirstChar { it.uppercase() })
            KryonStatChip(label = "Score", value = "${profile.deviceScore}/100")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KryonStatChip(label = "Start scale", value = "${profile.initialScalePercent}%")
            KryonStatChip(label = "DRS floor", value = "${profile.minScalePercent}%")
            KryonStatChip(label = "DRS", value = if (profile.enableDynamicResolution) "On" else "Off")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KryonStatChip(label = "Render distance", value = profile.renderDistance.toString())
            // The plan ceiling is 260, but options.txt paces maxFps to the
            // panel's refresh rate — report what the game actually runs at.
            KryonStatChip(
                label = "FPS target",
                value = when {
                    profile.fpsTarget < 260 -> "≤${profile.fpsTarget}"
                    refreshRateHz != null -> "≤$refreshRateHz Hz"
                    else -> "Uncapped"
                }
            )
        }
        Text(
            text = "Thermal: ${profile.thermalBudget.description}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
