package com.kryon.launcher.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.ui.theme.NexusDisplay

/**
 * KRYON NEXUS shared parts.
 *
 * These are not a second layout kit. The previous pass had a `KryonLayout` vocabulary that every
 * screen applied identically, which is precisely why all five screens ended up looking like the
 * same settings page. This file contains only the things that *must* be identical for the app to
 * feel like one product: the brand mark, the status rail, the page indicator, and the focus
 * treatment. Everything else - how a stage is composed, how a library is scanned - belongs to the
 * individual screen.
 */

/**
 * The KRYON mark: three stacked chevrons cut by a single vertical seam.
 *
 * Drawn with [drawBehind] rather than an imported asset so it inherits the theme accent, costs no
 * decode, and scales to any density. It is legible at 18dp in the top rail and at 44dp on an empty
 * state, which is the whole reason for the simple geometry.
 */
@Composable
fun NexusMark(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    tint: Color = KronAccent,
    seam: Color = MaterialTheme.colorScheme.surface
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.22f))
            .background(tint)
            .drawBehind {
                val w = this.size.width
                val h = this.size.height
                // Two chevrons, drawn as thick strokes so they stay crisp at 18dp.
                val stroke = h * 0.13f
                val inset = w * 0.26f
                drawLine(
                    color = seam.copy(alpha = 0.92f),
                    start = Offset(inset, h * 0.34f),
                    end = Offset(w / 2f, h * 0.52f),
                    strokeWidth = stroke
                )
                drawLine(
                    color = seam.copy(alpha = 0.92f),
                    start = Offset(w - inset, h * 0.34f),
                    end = Offset(w / 2f, h * 0.52f),
                    strokeWidth = stroke
                )
                drawLine(
                    color = seam.copy(alpha = 0.55f),
                    start = Offset(inset, h * 0.62f),
                    end = Offset(w / 2f, h * 0.80f),
                    strokeWidth = stroke
                )
                drawLine(
                    color = seam.copy(alpha = 0.55f),
                    start = Offset(w - inset, h * 0.62f),
                    end = Offset(w / 2f, h * 0.80f),
                    strokeWidth = stroke
                )
            }
    )
}

/**
 * The one primary accent, resolved for the current surface.
 *
 * Dark presets get the electric cyan; light presets get its darkened counterpart, which measures
 * 3.95:1 on Latte's surface (the original cyan measured 1.37:1 there and effectively disappeared).
 */
val KronAccent: Color
    @Composable get() = KryonTokens.accent(KryonTokens.Accent.ICE)

/**
 * Wordmark + build tag. Uppercase, widely tracked, small - it is a maker's mark on a console, not a
 * page title.
 */
@Composable
fun NexusWordmark(
    version: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onBackground,
    accent: Color = KronAccent
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        NexusMark(size = 20.dp, tint = accent)
        Spacer(Modifier.width(9.dp))
        Column {
            Text(
                text = "KRYON",
                style = NexusDisplay.Marker.copy(letterSpacing = 3.sp),
                color = tint,
                maxLines = 1
            )
            Text(
                text = version,
                style = NexusDisplay.Meta.copy(fontSize = 9.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/**
 * Horizontal page indicator for the instance selector.
 *
 * A console home screen tells you that there are more things to the left and right without a
 * scrollbar and without shrinking the current item. The active pip is wider and accent-coloured;
 * the rest are hairline-width. Animating the width is the only motion here and it is a single
 * [animateFloatAsState] on a 120ms tween, which costs nothing and is snapped entirely when reduced
 * motion is on.
 */
@Composable
fun NexusPageIndicator(
    count: Int,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    accent: Color = KronAccent
) {
    if (count <= 1) return
    Row(
        modifier = modifier.semantics {
            contentDescription = "Instance ${selectedIndex + 1} of $count"
        },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { i ->
            val active = i == selectedIndex
            val width by animateFloatAsState(
                targetValue = if (active) 18f else 5f,
                animationSpec = if (animate) tween(120) else snap(),
                label = "pip-$i"
            )
            Box(
                modifier = Modifier
                    .width(width.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(
                        if (active) accent
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    )
            )
        }
    }
}

/**
 * The "edition" line under a game title: version, loader, and loader version in one monospace run.
 *
 * Kept as a single string with manual separators rather than a Row of chips. Three pills next to
 * each other is the exact "generic dashboard" tell this redesign is trying to remove, and a
 * monospace run keeps version numbers optically aligned between instances.
 */
@Composable
fun NexusEditionLine(
    parts: List<String>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val visible = parts.filter { it.isNotBlank() }
    if (visible.isEmpty()) return
    Text(
        text = visible.joinToString("   ·   "),
        style = NexusDisplay.Edition,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * A status row whose state is carried by a dot, a word and weight - not by a coloured pill.
 *
 * Used for the two facts that actually gate a launch (runtime, engine). "Ready" is not a badge; it
 * is a word that happens to be green. Everything else about the row stays the theme's normal text
 * colour so a screen full of them does not turn into a traffic light.
 */
@Composable
fun NexusStatusRow(
    label: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier,
    warnColor: Color = KryonTokens.accent(KryonTokens.Accent.WARNING),
    okColor: Color = KryonTokens.accent(KryonTokens.Accent.SUCCESS)
) {
    val dot = if (ok) okColor else warnColor
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "$label: $value" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(dot)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = NexusDisplay.Marker,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = value,
            style = NexusDisplay.Meta,
            fontWeight = FontWeight.Medium,
            color = dot,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Full-bleed focus underlay: a single accent hairline along the bottom edge plus a very slight
 * vertical lift of surface colour.
 *
 * This is the console "you are here" cue, and it is the *only* thing in the app that gets a
 * luminous edge. Applying it to everything is what made the previous pass look like a dashboard
 * with every card outlined; it is used on exactly one element per screen - the thing that is
 * selected.
 */
@Composable
fun NexusFocusUnderlay(
    modifier: Modifier = Modifier,
    accent: Color = KronAccent,
    corner: Dp = KryonTokens.CornerMd
) {
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        Color.Transparent
                    )
                )
            )
            .drawBehind {
                val stroke = 2.dp.toPx()
                // Bottom edge: a short accent line centred under the tile, faded at both ends so
                // it does not read as a border.
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, accent, Color.Transparent)
                    ),
                    start = Offset(size.width * 0.12f, size.height),
                    end = Offset(size.width * 0.88f, size.height),
                    strokeWidth = stroke
                )
                // Corner bracket, top-left only. This is the "focused item" mark, and one corner
                // is enough: a full border would be the glowing-frame look this design avoids,
                // while a single bracket reads as a console selection without adding weight.
                val arm = 10.dp.toPx()
                val hair = 1.5.dp.toPx()
                drawLine(
                    color = accent,
                    start = Offset(0f, 0f),
                    end = Offset(arm, 0f),
                    strokeWidth = hair
                )
                drawLine(
                    color = accent,
                    start = Offset(0f, 0f),
                    end = Offset(0f, arm),
                    strokeWidth = hair
                )
            }
    )
}
