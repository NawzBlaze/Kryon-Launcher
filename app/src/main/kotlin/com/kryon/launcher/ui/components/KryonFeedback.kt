package com.kryon.launcher.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.model.StatusClassifier
import com.kryon.launcher.core.model.StatusTone
import com.kryon.launcher.ui.theme.LocalKryonMotion
import com.kryon.launcher.ui.theme.LocalReducedAnimations

/**
 * Kryon's status language lives in `core/model` as [StatusTone] +
 * [StatusClassifier] so the rule that picks a tone is unit-tested; this file
 * only draws it.
 */
/**
 * The single banner at the top of the launcher.
 *
 * It animates in and out instead of popping, carries a severity icon and colour
 * that match what actually happened, and keeps its text visible while it slides
 * away (an `AnimatedVisibility` with a null message would blank the line mid
 * exit).
 */
@Composable
fun KryonStatusHost(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = LocalKryonMotion.current
    // Keep the last real sentence so the exit animation still has something to
    // show; without this the banner collapses as an empty coloured strip. The
    // holder is a plain array on purpose: writing Compose state during
    // composition would schedule another recomposition for a value we already
    // know.
    val holder = remember { arrayOf("") }
    val text = if (!message.isNullOrBlank()) {
        holder[0] = message
        message
    } else {
        holder[0]
    }

    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(motion.tween(motion.standardMillis)) +
            expandVertically(motion.tween(motion.standardMillis)),
        exit = fadeOut(motion.tween(motion.fastMillis)) +
            shrinkVertically(motion.tween(motion.fastMillis)),
        modifier = modifier
    ) {
        val kind = remember(text) { StatusClassifier.classify(text) }
        val accent = when (kind) {
            StatusTone.SUCCESS -> MaterialTheme.colorScheme.primary
            StatusTone.INFO -> MaterialTheme.colorScheme.secondary
            StatusTone.WARNING -> MaterialTheme.colorScheme.tertiary
            StatusTone.ERROR -> MaterialTheme.colorScheme.error
        }
        val icon: ImageVector = when (kind) {
            StatusTone.SUCCESS -> Icons.Default.CheckCircle
            StatusTone.INFO -> Icons.Default.Info
            StatusTone.WARNING -> Icons.Default.WarningAmber
            StatusTone.ERROR -> Icons.Default.ErrorOutline
        }
        val container = lerp(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            accent,
            if (kind == StatusTone.ERROR) 0.18f else 0.10f
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(container)
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            // A failure is the one message a user may need to send to someone
            // else. Copying beats retyping an error off a screenshot.
            if (kind == StatusTone.ERROR) {
                val context = LocalContext.current
                val haptics = LocalHapticFeedback.current
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Kryon", text)
                        )
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "Copy message",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss message",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Shimmer placeholder used while real content is on its way.
 *
 * A spinner tells the user "something is happening"; a skeleton tells them *what*
 * is coming (three result cards, a mod row) and makes the same wait feel shorter.
 * Respects reduced motion by falling back to a flat tonal block.
 */
@Composable
fun KryonShimmer(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(8.dp)
) {
    val reduced = LocalReducedAnimations.current
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlight = lerp(base, MaterialTheme.colorScheme.primary, 0.16f)
    val brush = if (reduced) {
        Brush.linearGradient(listOf(base, base))
    } else {
        val transition = rememberInfiniteTransition(label = "kryonShimmer")
        val shift by transition.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = 1400,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "kryonShimmerShift"
        )
        Brush.linearGradient(
            colors = listOf(base, highlight, base),
            start = Offset(shift * 900f, 0f),
            end = Offset(shift * 900f + 600f, 600f)
        )
    }
    Box(modifier = modifier.clip(shape).background(brush))
}

/** A single result/mod row placeholder: icon square, title line, detail line. */
@Composable
fun KryonSkeletonRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        KryonShimmer(Modifier.size(44.dp), RoundedCornerShape(12.dp))
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            KryonShimmer(Modifier.fillMaxWidth(0.62f).height(12.dp))
            KryonShimmer(Modifier.fillMaxWidth(0.9f).height(10.dp))
        }
        Spacer(Modifier.width(12.dp))
        KryonShimmer(Modifier.size(width = 62.dp, height = 30.dp), RoundedCornerShape(10.dp))
    }
}

/** [count] skeleton rows with a slight stagger so the list does not pulse in unison. */
@Composable
fun KryonSkeletonList(
    count: Int = 4,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        repeat(count) { index ->
            KryonSkeletonRow(
                modifier = Modifier.padding(start = (index % 3 * 2).dp)
            )
        }
    }
}

/**
 * The empty state for a list that legitimately has nothing to show.
 *
 * One icon, one sentence of what happened, one sentence of what to do, and — when
 * an action exists — a single button. No dead grey text floating in a screen.
 */
@Composable
fun KryonEmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            OutlinedButton(onClick = onAction, modifier = Modifier.padding(top = 4.dp)) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Hairline used between chrome and content, so the split reads as a seam. */
@Composable
fun kryonHairlineColor(): Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
