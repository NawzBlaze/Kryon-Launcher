package com.kryon.launcher.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.BuildConfig
import com.kryon.launcher.R
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.ui.theme.KryonTokens

/**
 * The slim floating utility bar from the Stitch "Home & Play Hub" / "Instances" / "Mods" screens:
 * Kryon emblem, "Kryon" wordmark with the build tag, then the active player and runtime status.
 *
 * Everything shown here is real: the build tag comes from [BuildConfig.VERSION_NAME], the player
 * from the selected account, and the right-hand chip from the launcher's own JVM flags
 * ("2400 MB allocated" is the `-Xmx` we pass today, not a measured value).
 */
@Composable
fun KryonHudTopBar(
    activeAccount: Account?,
    /** `-Xmx` in MB actually passed to the game JVM, or null when no plan exists yet. */
    allocatedHeapMb: Int?,
    /** Java major required by the selected instance, or null when unknown. */
    javaMajor: Int?,
    modifier: Modifier = Modifier
) {
    // Same legibility rule as the bottom rail: a fixed dark-surface accent is invisible on the
    // light presets, where this pill also appears.
    val accent = KryonTokens.accentFor(
        darkForm = KryonTokens.AccentIceCyan,
        lightForm = KryonTokens.AccentIceCyanOnLight,
        surface = MaterialTheme.colorScheme.surface
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = KryonTokens.GutterMd, vertical = KryonTokens.GutterSm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BrandMark()

        Spacer(Modifier.width(KryonTokens.GutterSm))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "KRYON",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                maxLines = 1
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(KryonTokens.CornerSm))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                maxLines = 1
            )
        }

        Spacer(Modifier.weight(1f))

        // Telemetry pill: the Java runtime the selected instance needs and the heap we will give it.
        val telemetry = buildList {
            javaMajor?.let { add("Java $it") }
            allocatedHeapMb?.let { add("${it} MB") }
        }.joinToString(" · ")
        if (telemetry.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.padding(end = KryonTokens.GutterSm)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = telemetry,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        PlayerBadge(activeAccount)
    }
}

@Composable
private fun BrandMark() {
    // Decorative hairline: same theme-aware accent, at the same low alpha as before.
    val accent = KryonTokens.accentFor(
        darkForm = KryonTokens.AccentIceCyan,
        lightForm = KryonTokens.AccentIceCyanOnLight,
        surface = MaterialTheme.colorScheme.surface
    )
    Surface(
        shape = RoundedCornerShape(KryonTokens.CornerSm),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .size(32.dp)
            .border(
                KryonTokens.HairlineDp,
                accent.copy(alpha = 0.45f),
                RoundedCornerShape(KryonTokens.CornerSm)
            )
    ) {
        // The bundled emblem is already the finished crystal mark; Image (not Icon) so no
        // tint is applied and no vector tint machinery is needed.
        Image(
            painter = painterResource(id = R.drawable.kryon_brand_logo),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Player avatar with a presence dot. The dot reflects real state only: filled when an account is
 * selected, muted when nobody is signed in. No fabricated "online" controller/session status.
 */
@Composable
private fun PlayerBadge(account: Account?) {
    val label = account?.username?.takeIf { it.isNotBlank() }
    val initials = label?.take(2)?.uppercase() ?: "—"
    Box(
        modifier = Modifier
            .size(32.dp)
            .semantics {
                contentDescription = label?.let { "Player: $it" } ?: "No player account selected"
            }
    ) {
        Surface(
            shape = CircleShape,
            color = if (label != null) {
                KryonTokens.AccentAmethyst.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            modifier = Modifier.size(32.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
        if (label != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(KryonTokens.AccentSuccess)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

/** One destination in the bottom HUD rail. */
data class KryonNavDestination(
    val id: String,
    val label: String,
    val icon: ImageVector
)

val KryonNavDestinations: List<KryonNavDestination> = listOf(
    KryonNavDestination("play", "Play", Icons.Default.PlayArrow),
    KryonNavDestination("instances", "Instances", Icons.Outlined.GridView),
    KryonNavDestination("mods", "Mods", Icons.Outlined.Extension),
    KryonNavDestination("controls", "Controls", Icons.Outlined.Settings),
    KryonNavDestination("skins", "Skins", Icons.Default.Face)
)

/**
 * Bottom navigation styled as the Stitch HUD rail (obsidian trough, cyan active label).
 *
 * Five destinations are rendered because the launcher has five real screens. The Stitch mock shows
 * four (Play/Instances/Mods/Controls); Skins is added so the existing skin library is not buried,
 * and every previous destination keeps a direct, one-tap entry.
 */
@Composable
fun KryonHudBottomBar(
    destinations: List<KryonNavDestination>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * When false (the "Reduced launcher animations" setting), the selection indicator moves
     * without animation. On POTATO/LOW devices this setting defaults to true, so the rail is
     * static there by default.
     */
    animateSelection: Boolean = true
) {
    // The accent must be legible on whatever surface the active preset uses. The fixed dark-surface
    // accents measured 1.37-1.99:1 on the light presets, which made the active indicator vanish.
    val accent = KryonTokens.accentFor(
        darkForm = KryonTokens.AccentIceCyan,
        lightForm = KryonTokens.AccentIceCyanOnLight,
        surface = MaterialTheme.colorScheme.surface
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = KryonTokens.GutterSm, vertical = KryonTokens.GutterXs),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { destination ->
                val selected = destination.id == selectedId
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(KryonTokens.CornerDefault))
                        .clickable { onSelect(destination.id) }
                        // 22dp icon + 2dp indicator + 2dp gap + a label line only reached ~44dp
                        // with the old padding, under the 48dp minimum touch target. The floor is
                        // set explicitly so it holds at any font scale instead of relying on
                        // whatever the label happens to measure.
                        .heightIn(min = 48.dp)
                        .padding(horizontal = KryonTokens.GutterSm, vertical = 6.dp)
                        .semantics {
                            this.selected = selected
                            contentDescription = destination.label
                        }
                ) {
                    // Selection indicator: the one piece of motion in the launcher, and it is the
                    // thing "Reduced launcher animations" turns off. Without this the switch was
                    // a no-op that changed a boolean nobody read.
                    val indicatorAlpha by animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = if (animateSelection) {
                            tween(KryonTokens.MotionStateChangeMs)
                        } else {
                            snap()
                        },
                        label = "navIndicator"
                    )
                    Box(
                        modifier = Modifier
                            .height(2.dp)
                            .width(if (selected) 18.dp else 6.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(accent.copy(alpha = indicatorAlpha))
                    )
                    Icon(
                        imageVector = destination.icon,
                        contentDescription = null,
                        tint = if (selected) {
                            accent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = destination.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            accent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
