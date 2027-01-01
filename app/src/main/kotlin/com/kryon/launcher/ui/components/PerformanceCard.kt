package com.kryon.launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.runtime.BenchmarkVerdict
import com.kryon.launcher.core.runtime.PerformanceAdvisor
import com.kryon.launcher.core.runtime.SessionPerformanceReport
import com.kryon.launcher.ui.theme.tabular
import com.kryon.launcher.ui.theme.KryonStatus
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * "How fast is it actually running?" — the launcher's own measurement, on the
 * Play screen.
 *
 * The auto-benchmark has existed since v1.0.2 but only ever wrote a JSON file
 * nothing displayed, so the only performance signal a user had was the in-game
 * FPS chip (which they had to remember). This shows the last real run —
 * average, worst second, 95th percentile, stutter seconds — plus one concrete
 * next step, and a re-measure button that schedules a fresh 60-second run.
 *
 * Everything here comes from measured samples. No estimates are rendered.
 */
@Composable
fun PerformanceCard(
    report: SessionPerformanceReport?,
    advice: PerformanceAdvisor.Advice?,
    onApplyAdvice: () -> Unit,
    onRerun: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * The measured-FPS auto ladder's current level (quality_ladder.txt), shown
     * so "it got faster by itself" is visible instead of mysterious.
     */
    autoQualityLine: String? = null,
) {
    KryonCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PERFORMANCE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = when {
                        report == null -> "Not measured yet"
                        report.partialSession -> "Latest session: ${verdictLabel(report.verdict)}"
                        else -> verdictLabel(report.verdict)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            if (report != null) {
                VerdictPill(report.verdict)
            }
        }

        if (report == null) {
            Text(
                text = "Kryon measures your real FPS during your first minute in a world — then this card " +
                    "tells you exactly what to change if it is slow.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onRerun, modifier = Modifier.fillMaxWidth()) {
                Text("Measure on next launch")
            }
            return@KryonCard
        }

        // Headline number + sparkline of the actual per-second samples.
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = report.averageFps.roundToInt().toString(),
                // Tabular figures: an FPS readout that changes every second must
                // not shove its own label sideways.
                style = MaterialTheme.typography.displaySmall.tabular,
                fontWeight = FontWeight.Bold,
                color = verdictColor(report.verdict)
            )
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.padding(bottom = 6.dp)) {
                Text(
                    "avg FPS",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (report.durationSeconds > 0) {
                    Text(
                        "over ${report.durationSeconds}s of play",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (report.hasSparkline) {
                FpsSparkline(
                    samples = report.samples,
                    lineColor = verdictColor(report.verdict),
                    modifier = Modifier
                        .width(110.dp)
                        .height(38.dp)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Metric(label = "Worst sec", value = if (report.p1LowFps > 0) "${report.p1LowFps}" else "—")
            if (!report.partialSession) {
                Metric(label = "95th", value = if (report.p95Fps > 0) "${report.p95Fps}" else "—")
                Metric(label = "Stutter", value = "${report.stutterSeconds}s")
            }
            if (report.scalePercent > 0) Metric(label = "Scale", value = "${report.scalePercent}%")
        }

        autoQualityLine?.let { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (report.renderer.isNotBlank()) {
            Text(
                text = "Renderer: ${rendererLabel(report.renderer)}" +
                    if (report.minecraftVersion.isNotBlank()) " · MC ${report.minecraftVersion}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        advice?.let { shown ->
            if (shown.lever != PerformanceAdvisor.Lever.NONE || shown.detail.isNotBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = shown.headline,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = shown.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (advice != null && advice.lever != PerformanceAdvisor.Lever.NONE) {
                KryonPrimaryButton(
                    onClick = onApplyAdvice,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(actionLabel(advice.lever), fontWeight = FontWeight.Bold)
                }
            }
            OutlinedButton(onClick = onRerun, modifier = Modifier.weight(if (advice?.lever == PerformanceAdvisor.Lever.NONE || advice == null) 1f else 0.7f)) {
                Text("Re-measure")
            }
        }

        // I-44: the "Send Performance Feedback" button and its dialog used to live here as
        // well as in Settings, with different copy and a different set of states. There is
        // one opt-in surface now — the Settings card, which shows the payload before the
        // button — so this card only points at it.
        Text(
            text = "Opt-in performance feedback lives in Settings → Performance feedback.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.tabular,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun VerdictPill(verdict: BenchmarkVerdict) {
    val color = verdictColor(verdict)
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.16f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = verdict.name.lowercase().replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

/**
 * Per-second FPS as an area chart with a dashed panel-rate reference line.
 * Only real samples are drawn; a flat run draws a flat line, which is the
 * honest picture of a stable frame rate.
 */
@Composable
private fun FpsSparkline(samples: List<Int>, lineColor: Color, modifier: Modifier = Modifier) {
    if (samples.size < 3) return
    val maxSample = max(samples.maxOrNull() ?: 1, 1)
    val fill = lineColor.copy(alpha = 0.18f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stepX = if (samples.size > 1) w / (samples.size - 1) else w
        fun y(value: Int): Float = h - (value.toFloat() / maxSample) * h

        // 60 FPS reference: what the panel can actually show.
        val refY = y(60)
        if (refY > 0f && refY < h) {
            drawLine(
                color = lineColor.copy(alpha = 0.35f),
                start = Offset(0f, refY),
                end = Offset(w, refY),
                strokeWidth = 1f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )
        }

        val line = Path()
        val area = Path()
        samples.forEachIndexed { index, sample ->
            val x = index * stepX
            val yy = y(sample)
            if (index == 0) {
                line.moveTo(x, yy)
                area.moveTo(x, h)
                area.lineTo(x, yy)
            } else {
                line.lineTo(x, yy)
                area.lineTo(x, yy)
            }
        }
        area.lineTo(w, h)
        area.close()
        drawPath(area, brush = Brush.verticalGradient(listOf(fill, Color.Transparent)))
        drawPath(line, color = lineColor, style = Stroke(width = 2.5f))
    }
}

private fun verdictLabel(verdict: BenchmarkVerdict): String = when (verdict) {
    BenchmarkVerdict.SMOOTH -> "Running smooth"
    BenchmarkVerdict.PLAYABLE -> "Playable"
    BenchmarkVerdict.POOR -> "Struggling"
}

@Composable
private fun verdictColor(verdict: BenchmarkVerdict): Color = when (verdict) {
    BenchmarkVerdict.SMOOTH -> KryonStatus.success
    BenchmarkVerdict.PLAYABLE -> KryonStatus.warning
    BenchmarkVerdict.POOR -> MaterialTheme.colorScheme.error
}

private fun actionLabel(lever: PerformanceAdvisor.Lever): String = when (lever) {
    PerformanceAdvisor.Lever.INSTALL_FPS_BOOST -> "Install FPS Boost"
    PerformanceAdvisor.Lever.TRY_OTHER_RENDERER -> "Switch renderer"
    PerformanceAdvisor.Lever.LOWER_RENDER_SCALE -> "Lower scale"
    PerformanceAdvisor.Lever.LOWER_RENDER_DISTANCE -> "Lower distance"
    PerformanceAdvisor.Lever.NONE -> "Fix it"
}

private fun rendererLabel(id: String): String = when (id.lowercase()) {
    "mobileglues" -> "MobileGlues"
    "nggl4es" -> "NG-GL4ES"
    "gl4es" -> "GL4ES"
    "zink" -> "Kopper Zink"
    "auto" -> "Auto"
    else -> id
}
