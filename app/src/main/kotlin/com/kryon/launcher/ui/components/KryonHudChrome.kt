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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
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
import com.kryon.launcher.ui.theme.NexusDisplay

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
 * Bottom navigation, rebuilt for the NEXUS pass.
 *
 * The rail is now the console "system bar": a hairline top seam, the destination glyphs, and a
 * single accent focus bracket that slides under the selected destination. Labels stay visible at
 * all sizes because on a 320dp phone the glyphs alone are not distinguishable.
 *
 * What changed from the previous pass and why:
 *  - The trough tint is gone. A filled bar under the glyphs made every destination look active; the
 *    bar now only changes when the *selection* changes.
 *  - The focus indicator is a bracket (a short rule with two end ticks) rather than a fading dot.
 *    It is one accent mark, and at a glance it says "this one is focused" in the same visual
 *    language as the stage seam and the cover underlines elsewhere in the app.
 *  - Motion is a single width/alpha tween on that bracket. Reduced motion snaps it instead, which
 *    is what the setting has always claimed to do.
 */
@Composable
fun KryonHudBottomBar(
    destinations: List<KryonNavDestination>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * When false (the "Reduced launcher animations" setting), the focus bracket moves without
     * animation. On POTATO/LOW devices this setting defaults to true, so the rail is static there.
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
        Column(modifier = Modifier.navigationBarsPadding()) {
            // Top seam: one hairline, the same device used at the foot of every stage.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = KryonTokens.GutterXs, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEach { destination ->
                    val selected = destination.id == selectedId
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(KryonTokens.CornerSm))
                            .clickable { onSelect(destination.id) }
                            // Explicit floor so the touch target holds at any font scale rather
                            // than depending on what the label happens to measure.
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 2.dp, vertical = 6.dp)
                            .semantics {
                                this.selected = selected
                                role = Role.Tab
                                contentDescription = destination.label
                            }
                    ) {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = null,
                            tint = if (selected) {
                                accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = destination.label.uppercase(),
                            style = NexusDisplay.Marker.copy(letterSpacing = 0.7.sp, fontSize = 9.sp),
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) {
                                accent
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Focus bracket. Width and alpha are the only animated properties.
                        val focus by animateFloatAsState(
                            targetValue = if (selected) 1f else 0f,
                            animationSpec = if (animateSelection) {
                                tween(KryonTokens.MotionStateChangeMs)
                            } else {
                                snap()
                            },
                            label = "navFocus"
                        )
                        if (focus > 0.01f) {
                            Box(
                                Modifier
                                    .width(16.dp * focus)
                                    .height(2.dp)
                                    .background(accent.copy(alpha = focus))
                            )
                        } else {
                            // Reserve the same height so the label never shifts when focus moves.
                            Spacer(Modifier.height(2.dp))
                        }
                    }
                }
            }
        }
    }
}
