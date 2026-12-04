package com.kryon.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.ui.theme.KryonTokens

/**
 * The shared layout vocabulary for every Kryon screen.
 *
 * The five screens previously each invented their own header, their own section spacing and their
 * own row treatment, which is why the app read as five unrelated dashboards. Everything below is
 * deliberately plain: type and space carry the hierarchy, and there is exactly one emphasis
 * mechanism (weight + size), not a stack of pills, borders, gradients and shadows.
 *
 * Principles, and where they come from:
 *  - One dominant action per screen (PS5 home screen: a single focused tile, everything else
 *    secondary). [KryonScreenHeader] never competes with the primary action because it carries no
 *    colour and no container.
 *  - Section labels are uppercase eyebrows with generous tracking. This is the cheapest way to make
 *    a dense settings surface scannable and it is what makes the screens feel like one product.
 *  - No cards-for-everything. A group is separated by space and a single hairline, never by a
 *    rounded rectangle with a shadow, which is the single most recognisable "AI dashboard" cue.
 */

/**
 * Standard screen title block: optional eyebrow, a big title, one supporting line.
 *
 * Replacements are opt-in so a screen can put an action on the same line without a second layout.
 */
@Composable
fun KryonScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    supporting: String? = null,
    supportingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (eyebrow != null) {
            Text(
                text = eyebrow.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(KryonTokens.GutterXs))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() }
            )
            if (trailing != null) {
                Spacer(Modifier.width(KryonTokens.GutterSm))
                trailing()
            }
        }
        if (supporting != null) {
            Spacer(Modifier.height(KryonTokens.GutterXs))
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = supportingColor,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Uppercase section label, with an optional right-aligned action.
 *
 * Used instead of a card header so a long settings page reads as a list of named groups rather than
 * a stack of boxes.
 */
@Composable
fun KryonSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) trailing()
    }
}

/**
 * A grouped block of related rows.
 *
 * One hairline on top, no fill, no shadow. On long-press-capable surfaces this is the difference
 * between a readable page and a wall of tiles, and it costs nothing to draw.
 */
@Composable
fun KryonGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(KryonTokens.GutterSm)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(KryonTokens.HairlineDp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
        )
        Spacer(Modifier.height(KryonTokens.GutterXs))
        content()
    }
}

/**
 * Key/value fact line: quiet label on the left, monospace value on the right.
 *
 * This replaces the run of rounded "status pills" that the Play and Instances screens were covered
 * in. A launcher only has three or four facts worth showing, and a list is more scannable than a
 * strip of badges - and it cannot be mistaken for live telemetry, which the launcher does not have.
 */
@Composable
fun KryonFactRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    emphasize: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.width(KryonTokens.GutterMd))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * The one primary action on a screen.
 *
 * Flat fill, one line of text, no icon stacking, no gradient, no glow. Height is fixed so the touch
 * target never depends on the label's font scale, and disabled state is a real visual state rather
 * than reduced alpha on a coloured pill.
 */
@Composable
fun KryonPrimaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supporting: String? = null
) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        else -> MaterialTheme.colorScheme.primary
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.onPrimary
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(KryonTokens.PrimaryActionHeight)
                .clip(RoundedCornerShape(KryonTokens.CornerMd))
                .background(bg)
                .then(
                    if (enabled) {
                        Modifier.clickable(enabled = true, onClickLabel = label, onClick = onClick)
                    } else {
                        Modifier
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (supporting != null) {
            Spacer(Modifier.height(KryonTokens.GutterXs))
            Text(
                text = supporting,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Quiet secondary action: text plus a chevron, no fill. */
@Composable
fun KryonTextAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = if (enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .clickable(enabled = enabled, onClickLabel = label, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp)
    )
}
