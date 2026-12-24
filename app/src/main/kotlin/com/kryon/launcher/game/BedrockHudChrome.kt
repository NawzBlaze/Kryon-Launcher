package com.kryon.launcher.game

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kryon.launcher.R
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.runtime.InputMath
import com.kryon.launcher.core.model.HudButtonSlot
import com.kryon.launcher.core.model.ToggleMode
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.roundToInt

private const val GLFW_KEY_ESCAPE = 256
private const val GLFW_KEY_ENTER = 257
private const val GLFW_KEY_SLASH = 47
private const val GLFW_KEY_TAB = 258
private const val GLFW_KEY_BACKSPACE = 259
private const val GLFW_KEY_RIGHT = 262
private const val GLFW_KEY_LEFT = 263
private const val GLFW_KEY_DOWN = 264
private const val GLFW_KEY_UP = 265
private const val GLFW_KEY_A = 65
private const val GLFW_KEY_F = 70
private const val GLFW_KEY_Q = 81
private const val GLFW_KEY_T = 84
private const val GLFW_KEY_V = 86
private const val GLFW_KEY_F1 = 290
private const val GLFW_KEY_F5 = 294
private const val GLFW_KEY_LEFT_CONTROL = 341

/**
 * Full-screen loading screen shown while the JVM and Minecraft renderer
 * boot. Professional, not decorative: progress is a real checklist of
 * the launch stages the boot thread actually passes through (surface,
 * Java, Minecraft, first frame), so it never invents percentages or
 * ETAs — it shows what is happening, and what is next. A rotating
 * card of genuine tips keeps a long first boot from feeling dead.
 */
private val BOOT_STAGES = listOf(
    "Preparing runtime",
    "Starting Java",
    "Launching Minecraft",
    "First frame"
)

/** Map a raw [launchStage] string to the checklist stage it belongs to. */
private fun bootStageIndex(bootStage: String): Int = when {
    bootStage.contains("first frame", ignoreCase = true) -> 3
    bootStage.contains("VMLauncher.launchJVM", ignoreCase = true) ||
        bootStage.contains("first JVM log line", ignoreCase = true) -> 2
    bootStage.contains("JVM", ignoreCase = true) ||
        bootStage.contains("environment", ignoreCase = true) ||
        bootStage.contains("launcher", ignoreCase = true) ||
        bootStage.contains("exit hook", ignoreCase = true) ||
        bootStage.contains("surface", ignoreCase = true) -> 1
    else -> 0
}

private val BOOT_TIPS = listOf(
    "Push the joystick to the top rim and hold — sprint locks on until you return to centre.",
    "Dynamic resolution adjusts the render scale automatically to keep FPS steady. Your pinned scale is the ceiling.",
    "On a hot phone, Kryon lowers the ceiling gradually and hands resolution back as it cools.",
    "Playing an old version (1.16.5 or earlier)? Enable the SFPEW compatibility layer in Settings for MobileGlues.",
    "Open the top-bar menu during a game to drag, resize and hide controls in the HUD editor.",
    "If a busy scene dips, lower the render distance or try a different renderer in Settings \u2192 Advanced.",
    "Android 12+ Battery Game Mode caps the render scale at 50% — Kryon respects it automatically.",
    "Two-finger drag scrolls menus. Long-press a hotbar slot to drop one item, Bedrock-style."
)

@Composable
private fun BootBackdrop() {
    // Static backdrop: one vertical light wash over the dark base plus the
    // faint pixel grid. Deliberately NOT animated — the boot screen draws
    // under a long JVM load and a per-frame recomposing Canvas was the
    // crash source on the field unit (main-thread draw exception).
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF143824).copy(alpha = 0.45f),
                        Color.Transparent,
                        Color(0xFF0B1220).copy(alpha = 0.35f)
                    ),
                    startY = 0f,
                    endY = 1200f
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = 40.dp.toPx()
            val line = Color(0xFFFFFFFF).copy(alpha = 0.022f)
            var x = 0f
            while (x <= size.width) {
                drawLine(line, start = Offset(x, 0f), end = Offset(x, size.height), strokeWidth = 1f)
                x += cell
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(line, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f)
                y += cell
            }
        }
    }
}

private data class BootStageDef(
    val title: String,
    val icon: ImageVector,
    val descriptor: String
)

private val BOOT_STAGE_DEFS = listOf(
    BootStageDef("Preparing runtime", Icons.Default.Speed, "Instance, renderer and environment"),
    BootStageDef("Starting Java", Icons.Default.Terminal, "JRE libraries and JVM boot"),
    BootStageDef("Launching Minecraft", Icons.Default.Gamepad, "Game client and mods"),
    BootStageDef("First frame", Icons.Default.Visibility, "Renderer producing frames")
)

@Composable
fun GameBootOverlay(
    instanceName: String,
    minecraftVersion: String,
    rendererName: String,
    bootStage: String = "",
    logTail: List<String> = emptyList(),
    onShowLogs: () -> Unit,
    onExit: () -> Unit
) {
    var elapsedSec by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            elapsedSec++
        }
    }
    val elapsedFormatted = "%d:%02d".format(elapsedSec / 60, elapsedSec % 60)

    var fadeIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { fadeIn = true }
    val alpha by animateFloatAsState(
        targetValue = if (fadeIn) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "bootFadeIn"
    )

    val stageIndex = remember(bootStage) { bootStageIndex(bootStage) }

    // The active stage's shimmer: a light band sweeping the active segment
    // of the bar. It signals "working" without claiming how far along.
    val transition = rememberInfiniteTransition(label = "bootShimmer")
    val shimmer by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing)
        ),
        label = "activeStageShimmer"
    )
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing)
        ),
        label = "activeStageSpin"
    )
    val spinAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "activeDotPulse"
    )

    // Time spent in the current stage, so a long JVM wait reads as honest
    // progress ("Starting Java · 0:14") instead of a static spinner.
    var stageEnteredAtSec by remember { mutableStateOf(0) }
    LaunchedEffect(stageIndex) { stageEnteredAtSec = elapsedSec }

    var tipIndex by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(8000L)
            tipIndex = (tipIndex + 1) % BOOT_TIPS.size
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudPalette.InkVoid)
            .alpha(alpha)
    ) {
        BootBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))
            Column(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Brand hero: logo with a soft glow ring, wordmark, instance.
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Breathing halo: a soft emerald ring behind the logo
                    // that pulses gently, so the wait never reads as frozen.
                    val halo by transition.animateFloat(
                        initialValue = 0.25f,
                        targetValue = 0.7f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1800, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "bootLogoHalo"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(92.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(88.dp)
                                .alpha(halo)
                                .clip(RoundedCornerShape(26.dp))
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFF10B981).copy(alpha = 0.35f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        Image(
                            painter = painterResource(id = R.drawable.kryon_brand_logo),
                            contentDescription = "Kryon",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(72.dp)
                                .shadow(12.dp, RoundedCornerShape(20.dp), ambientColor = Color(0xFF10B981).copy(alpha = 0.35f))
                                .clip(RoundedCornerShape(20.dp))
                                .border(1.5.dp, HudPalette.Mint66, RoundedCornerShape(20.dp))
                        )
                    }
                    Text(
                        text = "K R Y O N",
                        color = HudPalette.TextMuted,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 5.sp
                    )
                    Text(
                        text = instanceName.ifBlank { "Minecraft: Java Edition" },
                        color = HudPalette.TextPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = HudPalette.InkPanelAlt99,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.border(1.dp, HudPalette.Slate800, RoundedCornerShape(999.dp))
                        ) {
                            Text(
                                text = "Minecraft $minecraftVersion",
                                color = HudPalette.TextSoft,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Surface(
                            color = Color(0xFF10B981).copy(alpha = 0.12f),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.border(1.dp, Color(0xFF10B981).copy(alpha = 0.30f), RoundedCornerShape(999.dp))
                        ) {
                            Text(
                                text = rendererName,
                                color = HudPalette.Mint,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Stage timeline — the only progress shown is real.
                // Light sweep: a soft diagonal band gliding across the
                // card once every few seconds — pure Brush animation.
                val sweepX by transition.animateFloat(
                    initialValue = -1.2f,
                    targetValue = 1.2f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 4200, easing = LinearEasing)
                    ),
                    label = "bootCardSweep"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                ) {
                    Surface(
                        color = HudPalette.InkSurface,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, HudPalette.Slate800, RoundedCornerShape(20.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                        BOOT_STAGE_DEFS.forEachIndexed { index, def ->
                            val state = when {
                                index < stageIndex -> BootStageState.DONE
                                index == stageIndex -> BootStageState.ACTIVE
                                else -> BootStageState.PENDING
                            }
                            // Staggered entrance: rows cascade in once, so the
                            // checklist feels alive instead of static.
                            AnimatedVisibility(
                                visible = true,
                                enter = (fadeIn(tween(350, delayMillis = index * 120)) +
                                    slideInVertically(tween(350, delayMillis = index * 120)) { it / 3 })
                            ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier.size(36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .then(
                                                when (state) {
                                                    BootStageState.DONE ->
                                                        Modifier.background(HudPalette.Emerald)
                                                    BootStageState.ACTIVE ->
                                                        Modifier
                                                            .background(HudPalette.InkPanelAlt99)
                                                            .border(1.5.dp, HudPalette.Mint, CircleShape)
                                                    BootStageState.PENDING ->
                                                        Modifier
                                                            .background(HudPalette.InkPanelAlt99)
                                                            .border(1.dp, HudPalette.Slate800, CircleShape)
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        when (state) {
                                            BootStageState.DONE ->
                                                Icon(
                                                    Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            BootStageState.ACTIVE -> {
                                                // Rotating icon, not a Canvas: the boot
                                                // screen draws under a long JVM load and
                                                // a per-frame Canvas redraw was a crash
                                                // suspect on the field unit. The
                                                // infinite transition already drives
                                                // `spin` — the modifier just rotates.
                                                Icon(
                                                    Icons.Default.Refresh,
                                                    contentDescription = null,
                                                    tint = HudPalette.Mint,
                                                    modifier = Modifier
                                                        .size(20.dp)
                                                        .rotate(spin)
                                                )
                                            }
                                            BootStageState.PENDING ->
                                                Text(
                                                    text = "${index + 1}",
                                                    color = HudPalette.Slate500,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                        }
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = def.title,
                                        color = when (state) {
                                            BootStageState.DONE -> HudPalette.TextMuted
                                            BootStageState.ACTIVE -> HudPalette.TextPrimary
                                            BootStageState.PENDING -> HudPalette.Slate500
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (state == BootStageState.ACTIVE) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(
                                        text = if (state == BootStageState.ACTIVE && bootStage.isNotBlank()) {
                                            bootStage
                                        } else if (state == BootStageState.DONE) {
                                            "Done"
                                        } else {
                                            def.descriptor
                                        },
                                        color = HudPalette.Slate400,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (state == BootStageState.ACTIVE) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .alpha(spinAlpha)
                                                .clip(CircleShape)
                                                .background(HudPalette.Mint)
                                        )
                                        Text(
                                            text = "Working… ${elapsedSec - stageEnteredAtSec}s",
                                            color = HudPalette.Mint,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                            if (index < BOOT_STAGE_DEFS.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = 17.dp)
                                        .width(2.dp)
                                        .height(8.dp)
                                        .background(
                                            if (index < stageIndex) HudPalette.Emerald else HudPalette.Slate800
                                        )
                                )
                            }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        // Honest progress: completed stages fill the bar; the
                        // active stage shows only a sweeping shimmer.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(HudPalette.Slate800)
                        ) {
                            val completedFraction = stageIndex.toFloat() / BOOT_STAGE_DEFS.size
                            if (completedFraction > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(completedFraction)
                                        .fillMaxHeight()
                                        .background(HudPalette.Emerald)
                                )
                            }
                            if (stageIndex < BOOT_STAGE_DEFS.size) {
                                val segment = 1f / BOOT_STAGE_DEFS.size
                                val sweep = (shimmer * 0.5f + 0.5f) * segment
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth((completedFraction + sweep).coerceIn(0f, 1f))
                                        .fillMaxHeight()
                                        .alpha(0.35f)
                                        .background(HudPalette.Mint)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Elapsed  $elapsedFormatted",
                                color = HudPalette.Slate400,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "Stage ${stageIndex + 1} of ${BOOT_STAGE_DEFS.size}",
                                color = HudPalette.Slate400,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(0.10f)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color(0xFF6EE7B7),
                                        Color.Transparent
                                    ),
                                    startX = sweepX * 460f,
                                    endX = sweepX * 460f + 220f
                                )
                            )
                    )
                    }
                }

                // Live output: the last real log lines, so the wait shows work.
                if (logTail.isNotEmpty()) {
                    Surface(
                        color = HudPalette.InkPanelAlt99,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, HudPalette.Slate800, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Terminal,
                                    contentDescription = null,
                                    tint = HudPalette.Mint,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "LIVE OUTPUT",
                                    color = HudPalette.Mint,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                )
                            }
                            logTail.takeLast(3).forEach { line ->
                                Text(
                                    text = line,
                                    color = HudPalette.TextSoft,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // While-you-wait tips: real features, rotating slowly.
                Surface(
                    color = HudPalette.InkPanelAlt99,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = HudPalette.Amber,
                            modifier = Modifier.size(18.dp).padding(top = 1.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "DID YOU KNOW",
                                color = HudPalette.Amber,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                            AnimatedContent(
                                targetState = tipIndex,
                                transitionSpec = {
                                    (fadeIn(tween(300)) + slideInVertically(tween(300)) { it / 2 }) togetherWith
                                        (fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 2 })
                                },
                                label = "bootTip"
                            ) { index ->
                                Text(
                                    text = BOOT_TIPS[index],
                                    color = HudPalette.TextSoft,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onShowLogs,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = HudPalette.InkPanelAlt99,
                        contentColor = HudPalette.TextSoft
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Terminal, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("View logs")
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .minecraftBevel(radius = 12.dp)
                        .clickable(onClick = onExit)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = HudPalette.RoseTint, modifier = Modifier.size(18.dp))
                        Text("Cancel", color = HudPalette.RoseTint, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

private enum class BootStageState { DONE, ACTIVE, PENDING }

/**
 * Minecraft-styled confirmation dialog for leaving a running game: a
 * beveled stone panel, a clear warning, and two chunky Minecraft buttons
 * (Keep Playing / Exit Game). Replaces the generic Material AlertDialog
 * that read as an AI template. Purely presentational; the caller owns
 * the exit action.
 */
@Composable
fun MinecraftConfirmDialog(
    title: String,
    message: String,
    detail: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var fadeIn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { fadeIn = true }
    val alpha by animateFloatAsState(
        targetValue = if (fadeIn) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "exitDialogFade"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f * alpha))
            .alpha(alpha)
            .clickable(onClick = onDismiss)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .minecraftBevel(radius = 12.dp)
                    .clickable(enabled = false) {}
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .minecraftBevel(radius = 9.dp, accent = true),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Pause,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = title,
                        color = HudPalette.TextPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = message,
                    color = HudPalette.TextSoft,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = detail,
                    color = HudPalette.Slate400,
                    style = MaterialTheme.typography.labelSmall
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .minecraftBevel(radius = 10.dp)
                            .clickable(onClick = onDismiss)
                    ) {
                        Text(
                            text = "Keep Playing",
                            color = HudPalette.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .minecraftBevel(radius = 10.dp, accent = true)
                            .clickable(onClick = onConfirm)
                    ) {
                        Text(
                            text = confirmText,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BoxScope.BedrockTopBar(
    layoutConfig: ControlLayoutConfig,
    editMode: Boolean,
    showHudMenu: Boolean,
    currentFps: Int,
    /** Live DRS render scale, shown next to the FPS so a dip explains itself. */
    currentScalePercent: Int = 100,
    hostBridgeLoaded: Boolean,
    isGrabbed: Boolean,
    onOpenChat: () -> Unit,
    onToggleMenu: () -> Unit,
    onDoneEditing: () -> Unit,
    onUpdateLayout: (ControlLayoutConfig) -> Unit
) {
    val topBarSlot = layoutConfig.slotFor("topbar")
    // Live values for the drag gesture — pointerInput does not restart on
    // recomposition, so reading the captured layoutConfig parameter inside onDrag
    // would add every delta to the gesture-start value and snap the bar back
    // (same fix as BedrockControlsOverlay's hudDragModifier).
    val currentLayoutConfig by rememberUpdatedState(layoutConfig)
    val currentOnUpdateLayout by rememberUpdatedState(onUpdateLayout)
    Surface(
        color = HudPalette.InkA6,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset { IntOffset(topBarSlot.offsetX.roundToInt(), topBarSlot.offsetY.roundToInt()) }
            .padding(top = 6.dp)
            .alpha(topBarSlot.opacity.coerceIn(0.10f, 1.0f))
            .border(
                width = if (editMode) 1.5.dp else 0.8.dp,
                color = if (editMode) HudPalette.Sky else HudPalette.Slate4004D,
                shape = RoundedCornerShape(16.dp)
            )
            .then(
                if (editMode) {
                    Modifier.pointerInput("dragTopbar") {
                        detectDragGestures { _, dragAmount ->
                            val cur = currentLayoutConfig.slotFor("topbar")
                            val updated = cur.copy(
                                offsetX = cur.offsetX + dragAmount.x,
                                offsetY = cur.offsetY + dragAmount.y
                            )
                            currentOnUpdateLayout(
                                currentLayoutConfig.copy(
                                    buttonSlots = currentLayoutConfig.buttonSlots + ("topbar" to updated)
                                )
                            )
                        }
                    }
                } else Modifier
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editMode) {
                SmallHudPill(
                    label = "Done",
                    bgColor = HudPalette.EmeraldCC,
                    textColor = Color.Black,
                    onClick = onDoneEditing
                )
            } else {
                TopBarIconBtn(Icons.Default.Pause, "Pause / Back (Esc)") {
                    if (hostBridgeLoaded) {
                        CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, true)
                        CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, false)
                    }
                }
                TopBarIconBtn(Icons.Default.ChatBubbleOutline, "Chat / Keyboard") {
                    if (isGrabbed && hostBridgeLoaded) {
                        CallbackBridge.sendKeyPress(GLFW_KEY_T, true)
                        CallbackBridge.sendKeyPress(GLFW_KEY_T, false)
                    }
                    onOpenChat()
                }
                TopBarIconBtn(
                    icon = if (showHudMenu) Icons.Default.Close else Icons.Default.MoreHoriz,
                    contentDescription = if (showHudMenu) "Close Menu" else "Game Menu",
                    onClick = onToggleMenu
                )
            }
        }
    }

    if (layoutConfig.showFps) {
        val fpsColor = when {
            currentFps >= 45 -> HudPalette.Mint
            currentFps >= 25 -> HudPalette.Amber
            else -> HudPalette.Rose
        }
        Surface(
            color = HudPalette.InkA6,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 10.dp)
                .border(0.8.dp, fpsColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fpsColor)
                )
                Text(
                    text = if (currentScalePercent < 100) "$currentFps FPS · ${currentScalePercent}%" else "$currentFps FPS",
                    color = fpsColor,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

/**
 * Run a chat command through the game's own chat screen: '/' opens chat
 * pre-filled with the slash, the characters follow, Enter sends it.
 *
 * This replaces the old F3+F4 synthetic hold — Minecraft gates that combo on
 * raw GLFW key state, which synthetic events never update, so the button
 * silently did nothing. The chat path uses the same injection the on-screen
 * keyboard already uses, and if cheats are off the game shows its own error
 * in chat instead of silence.
 *
 * Two field-proven constraints:
 *  - [scope] MUST outlive this menu. A scope remembered inside the menu is
 *    cancelled the instant the menu dismisses — and every action dismisses
 *    first — so the command died before its first delay (field report:
 *    "game mode switch work ni kar raha"). Callers pass a scope from the
 *    HUD composition, which lives as long as the game session.
 *  - Timing is generous: potato phones render the chat screen at 12-20 FPS,
 *    so a 300 ms wait swallowed the first characters on slow devices.
 */
private fun runChatCommand(hostBridgeLoaded: Boolean, scope: CoroutineScope, command: String) {
    if (!hostBridgeLoaded) return
    scope.launch {
        CallbackBridge.sendKeyPress(GLFW_KEY_SLASH, true)
        CallbackBridge.sendKeyPress(GLFW_KEY_SLASH, false)
        delay(700) // chat screen needs a few frames to open on slow phones
        for (ch in command) {
            CallbackBridge.sendChar(ch)
            delay(20)
        }
        delay(450) // let the game render the typed line before Enter
        CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
        CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
    }
}

/**
 * Quick menu for the 3-dots button.
 *
 * Visual language (redesigned for legibility first): a slate panel with a
 * titled header + hairline divider, and tiles that are genuinely VISIBLE —
 * light-on-dark fills (white 10%) with hairline borders, so buttons read
 * even in daylight. Active state = sky accent fill + border; danger = red
 * tint. No neon glow, no template look: one consistent tile system, one
 * accent, generous spacing. The gamemode entry swaps to its own page so
 * the menu never reflows mid-command.
 *
 * [commandScope] is provided by the HUD composition so injected chat
 * commands survive the menu closing (see [runChatCommand]).
 */
@Composable
fun BoxScope.BedrockQuickMenu(
    layoutConfig: ControlLayoutConfig,
    showControls: Boolean,
    showConsole: Boolean,
    hostBridgeLoaded: Boolean,
    commandScope: CoroutineScope,
    onDismiss: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onToggleControls: () -> Unit,
    onToggleMovementStyle: () -> Unit,
    onEnterEditMode: () -> Unit,
    onToggleFps: () -> Unit,
    onToggleConsole: () -> Unit,
    onAdjustLookSensitivity: (Float) -> Unit,
    onExitGame: () -> Unit
) {
    var showGamemode by remember { mutableStateOf(false) }
    // Scrim: a tap outside the panel closes it instead of reaching the game.
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(HudPalette.Black66)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    )
    Surface(
        color = HudPalette.InkDeep,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .align(Alignment.Center)
            .padding(8.dp)
            .widthIn(max = 468.dp)
            .fillMaxWidth()
            .border(1.dp, HudPalette.Slate50033, RoundedCornerShape(20.dp))
            .shadow(18.dp, RoundedCornerShape(20.dp), clip = false)
    ) {
        // A landscape phone is only ~360 dp tall: three columns keep the whole menu
        // on screen, and it scrolls if a smaller window still cannot hold it.
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (showGamemode) {
                    QuickHeaderButton(Icons.Default.KeyboardArrowLeft, "Back") { showGamemode = false }
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = if (showGamemode) "GAME MODE" else "QUICK ACTIONS",
                    style = MaterialTheme.typography.labelMedium,
                    color = HudPalette.TextBright,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier.weight(1f).padding(start = 2.dp)
                )
                QuickHeaderButton(Icons.Default.Close, "Close menu", onDismiss)
            }
            if (showGamemode) {
                Text(
                    text = "Runs through in-game chat — singleplayer worlds.",
                    style = MaterialTheme.typography.labelSmall,
                    color = HudPalette.Slate400,
                    modifier = Modifier.padding(start = 2.dp)
                )
                val modes = listOf(
                    Triple(Icons.Default.Favorite, "Survival", "gamemode survival"),
                    Triple(Icons.Default.Star, "Creative", "gamemode creative"),
                    Triple(Icons.Default.Map, "Adventure", "gamemode adventure"),
                    Triple(Icons.Default.Visibility, "Spectator", "gamemode spectator")
                )
                modes.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (icon, label, command) ->
                            QuickGridTile(icon = icon, label = label, modifier = Modifier.weight(1f)) {
                                onDismiss()
                                runChatCommand(hostBridgeLoaded, commandScope, command)
                            }
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickGridTile(
                        icon = Icons.Default.Keyboard,
                        label = "Keyboard",
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        onOpenKeyboard()
                    }
                    QuickGridTile(
                        icon = Icons.Default.Videocam,
                        label = "Camera (F5)",
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        if (hostBridgeLoaded) {
                            CallbackBridge.sendKeyPress(GLFW_KEY_F5, true)
                            CallbackBridge.sendKeyPress(GLFW_KEY_F5, false)
                        }
                    }
                    QuickGridTile(
                        icon = Icons.Default.SwapHoriz,
                        label = "Offhand (F)",
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        if (hostBridgeLoaded) {
                            CallbackBridge.sendKeyPress(GLFW_KEY_F, true)
                            CallbackBridge.sendKeyPress(GLFW_KEY_F, false)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickGridTile(
                        icon = if (showControls) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        label = if (showControls) "Hide Pad" else "Show Pad",
                        active = showControls,
                        modifier = Modifier.weight(1f)
                    ) {
                        onToggleControls()
                    }
                    QuickGridTile(
                        icon = Icons.Default.Gamepad,
                        label = if (layoutConfig.useJoystick) "Use D-Pad" else "Use Joystick",
                        modifier = Modifier.weight(1f)
                    ) {
                        onToggleMovementStyle()
                    }
                    QuickGridTile(
                        icon = Icons.Default.Tune,
                        label = "Edit HUD",
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        onEnterEditMode()
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickGridTile(
                        icon = Icons.Default.Speed,
                        label = if (layoutConfig.showFps) "FPS: On" else "FPS: Off",
                        active = layoutConfig.showFps,
                        modifier = Modifier.weight(1f)
                    ) {
                        onToggleFps()
                    }
                    QuickGridTile(
                        icon = Icons.Default.Terminal,
                        label = if (showConsole) "Hide Logs" else "Logs",
                        active = showConsole,
                        modifier = Modifier.weight(1f)
                    ) {
                        onDismiss()
                        onToggleConsole()
                    }
                    // Opens the game-mode page; the command itself runs after the
                    // menu closes, on the caller's long-lived scope.
                    QuickGridTile(
                        icon = Icons.Default.Refresh,
                        label = "Game mode",
                        trailing = true,
                        modifier = Modifier.weight(1f)
                    ) {
                        showGamemode = true
                    }
                }
                // Live look-sensitivity as a line control. Continuous
                // 0.1-5.0x range with the same clamp the touch path
                // enforces; snapped to 0.1 steps so the stored value
                // never drifts (0.30000000000000004).
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Look sensitivity",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = HudPalette.TextPrimary
                        )
                        Text(
                            text = "${"%.1f".format(layoutConfig.lookSensitivity)}x",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = HudPalette.Mint
                        )
                    }
                    Slider(
                        value = layoutConfig.lookSensitivity,
                        onValueChange = { raw ->
                            onAdjustLookSensitivity(
                                InputMath.clampSensitivity((raw * 10f).roundToInt() / 10f)
                            )
                        },
                        valueRange = 0.1f..5.0f,
                        steps = 48,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                QuickGridTile(
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    label = "Exit Game",
                    danger = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    onDismiss()
                    onExitGame()
                }
            }
        }
    }
}

/** Small round button for the menu's title row (back, close). */
@Composable
private fun QuickHeaderButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(HudPalette.White12)
            .clickable(onClick = onClick)
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = HudPalette.TextMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Flat menu tile: icon + label on a neutral surface. `active` = brighter
 * surface + white content (state is also in the label); `danger` = red;
 * `trailing` adds a chevron hint that the row opens a sub-page.
 */
@Composable
private fun QuickGridTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    danger: Boolean = false,
    trailing: Boolean = false,
    onClick: () -> Unit
) {
    val contentColor = when {
        danger -> HudPalette.Salmon
        active -> HudPalette.Ice
        else -> HudPalette.TextPrimary
    }
    val borderColor = when {
        danger -> HudPalette.RoseTint52
        active -> HudPalette.Sky73
        else -> HudPalette.White1F
    }
    Surface(
        onClick = onClick,
        color = when {
            danger -> HudPalette.RoseTint2F
            active -> HudPalette.Sky33
            // Light-on-dark: white 10% keeps tiles readable in daylight —
            // the old near-black-on-near-black buttons vanished outdoors.
            else -> HudPalette.White1A
        },
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, borderColor, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = contentColor,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = true)
            )
            if (trailing) {
                Icon(
                    Icons.Default.KeyboardArrowRight,
                    contentDescription = null,
                    tint = HudPalette.Slate40064,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * HUD editor — a collapsible top sheet.
 *
 * Layering rule (the old "layers sucking" bug): this panel is composed
 * AFTER the controls overlay in GameActivity, so it stacks naturally on
 * top with no zIndex hack, and it is docked at the top with a capped
 * height. The joystick, action cluster and hotbar stay visible below it
 * and remain draggable in edit mode — the panel never covers them.
 * Collapsing leaves only the header bar, so dragging is unobstructed.
 */
@Composable
fun BoxScope.BedrockHudEditorPanel(
    layoutConfig: ControlLayoutConfig,
    selectedHudId: String,
    onSelectHudId: (String) -> Unit,
    onUpdateLayout: (ControlLayoutConfig) -> Unit,
    onSaveAndClose: () -> Unit
) {
    var expanded by remember { mutableStateOf(true) }
    val hudElements = remember {
        listOf(
            HudElementDef("joystick", "Move Pad", Icons.Default.Gamepad),
            HudElementDef("jump", "Jump", Icons.Default.KeyboardArrowUp),
            HudElementDef("crouch", "Sneak", Icons.Default.KeyboardArrowDown),
            HudElementDef("attack", "Attack", Icons.Default.Build),
            HudElementDef("use", "Use", Icons.Default.PanTool),
            HudElementDef("offhand", "Offhand", Icons.Default.SwapHoriz),
            HudElementDef("sprint", "Sprint", Icons.Default.DoubleArrow),
            HudElementDef("voice", "Voice", Icons.Default.Mic),
            HudElementDef("hotbar", "Hotbar", Icons.Default.MoreHoriz),
            HudElementDef("topbar", "Top Bar", Icons.Default.Tune)
        )
    }
    val selectedDef = hudElements.firstOrNull { it.id == selectedHudId }
    val selectedSlotCfg = layoutConfig.slotFor(selectedHudId)

    fun updateSelectedSlot(transform: (HudButtonSlot) -> HudButtonSlot) {
        val updated = transform(selectedSlotCfg)
        onUpdateLayout(layoutConfig.copy(buttonSlots = layoutConfig.buttonSlots + (selectedHudId to updated)))
    }

    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 48.dp, start = 12.dp, end = 12.dp)
            .fillMaxWidth(0.92f)
            .widthIn(max = 560.dp)
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.55).dp)
    ) {
        Surface(
            color = HudPalette.InkPanelAltF2,
            shape = RoundedCornerShape(20.dp),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, HudPalette.Sky66, RoundedCornerShape(20.dp))
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(HudPalette.Slate500)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(HudPalette.Sky, HudPalette.Indigo, HudPalette.Emerald)
                            )
                        )
                )
                // ── Header (always visible) ──
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Customize HUD",
                            color = HudPalette.TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Editing: ${selectedDef?.label ?: selectedHudId}",
                            color = HudPalette.Sky,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallHudPill(if (expanded) "Hide" else "Show") { expanded = !expanded }
                        Button(
                            onClick = onSaveAndClose,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HudPalette.Emerald,
                                contentColor = Color.Black
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp)
                        ) {
                            Text("Save", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 14.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // ── Element picker: tappable grid cards ──
                        HudSectionLabel("ELEMENT")
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            hudElements.chunked(5).forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    row.forEach { def ->
                                        HudElementCard(
                                            icon = def.icon,
                                            label = def.label,
                                            selected = def.id == selectedHudId,
                                            modifier = Modifier.weight(1f)
                                        ) { onSelectHudId(def.id) }
                                    }
                                    // Pad a short last row so cards stay equal width.
                                    repeat(5 - row.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        // ── Selected element ──
                        HudSectionLabel("SELECTED: ${selectedDef?.label?.uppercase() ?: selectedHudId}")
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                NudgeButton(Icons.Default.KeyboardArrowUp, "Nudge up") {
                                    updateSelectedSlot { it.copy(offsetY = it.offsetY - 8f) }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    NudgeButton(Icons.Default.KeyboardArrowLeft, "Nudge left") {
                                        updateSelectedSlot { it.copy(offsetX = it.offsetX - 8f) }
                                    }
                                    NudgeButton(Icons.Default.KeyboardArrowRight, "Nudge right") {
                                        updateSelectedSlot { it.copy(offsetX = it.offsetX + 8f) }
                                    }
                                }
                                NudgeButton(Icons.Default.KeyboardArrowDown, "Nudge down") {
                                    updateSelectedSlot { it.copy(offsetY = it.offsetY + 8f) }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Drag the button directly, or nudge by 8 px.",
                                    color = HudPalette.TextSoft,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                                Text(
                                    text = "Offset ${selectedSlotCfg.offsetX.roundToInt()}, ${selectedSlotCfg.offsetY.roundToInt()}",
                                    color = HudPalette.Mint,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1
                                )
                                Row(
                                    modifier = Modifier.padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    SmallHudPill("Center") {
                                        updateSelectedSlot { it.copy(offsetX = 0f, offsetY = 0f) }
                                    }
                                    if (selectedHudId in setOf("crouch", "attack", "use", "offhand", "sprint")) {
                                        SmallHudPill(
                                            if (selectedSlotCfg.visible) "Hide" else "Show"
                                        ) {
                                            updateSelectedSlot { it.copy(visible = !it.visible) }
                                        }
                                    }
                                }
                            }
                        }
                        HudSliderRow(
                            label = "Size",
                            valueText = "${(selectedSlotCfg.scale * 100).roundToInt()}%",
                            value = selectedSlotCfg.scale.coerceIn(0.5f, 1.6f),
                            range = 0.5f..1.6f
                        ) { newScale -> updateSelectedSlot { it.copy(scale = newScale.coerceIn(0.5f, 1.6f)) } }
                        HudSliderRow(
                            label = "Opacity",
                            valueText = "${(selectedSlotCfg.opacity * 100).roundToInt()}%",
                            value = selectedSlotCfg.opacity.coerceIn(0.10f, 1.0f),
                            range = 0.10f..1.0f
                        ) { newAlpha -> updateSelectedSlot { it.copy(opacity = newAlpha.coerceIn(0.10f, 1.0f)) } }

                        // ── Global ──
                        HudSectionLabel("GLOBAL")
                        HudSliderRow(
                            label = "All buttons",
                            valueText = "${(layoutConfig.buttonScale * 100).roundToInt()}%",
                            value = layoutConfig.buttonScale,
                            range = 0.6f..1.35f
                        ) { onUpdateLayout(layoutConfig.copy(buttonScale = it)) }
                        HudSliderRow(
                            label = "Look sensitivity",
                            valueText = "${"%.1f".format(layoutConfig.lookSensitivity)}x",
                            value = layoutConfig.lookSensitivity,
                            range = 0.1f..5.0f,
                            steps = 48
                        ) {
                            onUpdateLayout(
                                layoutConfig.copy(
                                    lookSensitivity = InputMath.clampSensitivity((it * 10f).roundToInt() / 10f)
                                )
                            )
                        }
                        HudSliderRow(
                            label = "Joystick deadzone",
                            valueText = "${(layoutConfig.joystickDeadzone * 100).roundToInt()}%",
                            value = layoutConfig.joystickDeadzone.coerceIn(0.05f, 0.45f),
                            range = 0.05f..0.45f
                        ) { onUpdateLayout(layoutConfig.copy(joystickDeadzone = it.coerceIn(0.05f, 0.45f))) }

                        // ── Movement & camera ──
                        HudSectionLabel("MOVEMENT & CAMERA")
                        HudToggleRow("Joystick movement", layoutConfig.useJoystick) {
                            onUpdateLayout(layoutConfig.copy(useJoystick = !layoutConfig.useJoystick))
                        }
                        HudToggleRow("Left-handed layout", layoutConfig.leftHanded) {
                            onUpdateLayout(layoutConfig.copy(leftHanded = !layoutConfig.leftHanded))
                        }
                        HudToggleRow("Invert look Y", layoutConfig.invertY) {
                            onUpdateLayout(layoutConfig.copy(invertY = !layoutConfig.invertY))
                        }
                        HudToggleRow("Auto-Jump", layoutConfig.autoJump) {
                            onUpdateLayout(layoutConfig.copy(autoJump = !layoutConfig.autoJump))
                        }
                        HudToggleRow("Snap to 8 px grid", layoutConfig.snapToGrid) {
                            onUpdateLayout(layoutConfig.copy(snapToGrid = !layoutConfig.snapToGrid))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Sprint",
                                color = HudPalette.TextPrimary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            HudSegmentedControl(
                                options = listOf(
                                    "Hold" to ToggleMode.HOLD,
                                    "Toggle" to ToggleMode.TOGGLE,
                                    "Double-tap" to ToggleMode.DOUBLE_TAP_FORWARD
                                ),
                                selected = layoutConfig.sprintMode
                            ) { onUpdateLayout(layoutConfig.copy(sprintMode = it)) }
                        }

                        // ── Overlay & presets ──
                        HudSectionLabel("OVERLAY")
                        HudToggleRow("Show FPS chip", layoutConfig.showFps) {
                            onUpdateLayout(layoutConfig.copy(showFps = !layoutConfig.showFps))
                        }
                        HudToggleRow("Show button labels", layoutConfig.showButtonLabels) {
                            onUpdateLayout(layoutConfig.copy(showButtonLabels = !layoutConfig.showButtonLabels))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallHudPill("Minimal") {
                                val hidden = setOf("attack", "use", "offhand", "sprint", "voice")
                                onUpdateLayout(
                                    layoutConfig.copy(
                                        buttonSlots = (layoutConfig.buttonSlots.keys + hidden).associateWith { id ->
                                            layoutConfig.slotFor(id).copy(visible = id !in hidden)
                                        }
                                    )
                                )
                            }
                            SmallHudPill("Reset all") {
                                onUpdateLayout(ControlLayoutConfig())
                            }
                        }
                        Text(
                            text = "Drag any button on screen to move it. Changes apply live.",
                            color = HudPalette.Slate500,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

private data class HudElementDef(val id: String, val label: String, val icon: ImageVector)

@Composable
private fun HudElementCard(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) HudPalette.Sky else HudPalette.SlateBlue70055)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) HudPalette.SkyLight else HudPalette.Slate800,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) Color.Black else HudPalette.TextSoft,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                color = if (selected) Color.Black else HudPalette.TextSoft,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HudToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(HudPalette.SlateBlue70055)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = HudPalette.TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium
        )
        Switch(
            checked = checked,
            onCheckedChange = { onCheckedChange() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = HudPalette.Emerald,
                uncheckedThumbColor = HudPalette.TextSoft,
                uncheckedTrackColor = HudPalette.Slate800
            )
        )
    }
}

@Composable
private fun <T> HudSegmentedControl(
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(HudPalette.SlateBlue70055)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { (label, value) ->
            val isSelected = value == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isSelected) HudPalette.Sky else Color.Transparent)
                    .clickable(onClick = { onSelect(value) })
                    .padding(vertical = 7.dp)
            ) {
                Text(
                    text = label,
                    color = if (isSelected) Color.Black else HudPalette.TextSoft,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * One labelled slider row: label + live value on one line, full-width
 * track below. The old side-by-side sliders squeezed the nudge pad and
 * ran past the panel edge; one per row keeps every control tappable.
 */
@Composable
private fun HudSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                color = HudPalette.TextPrimary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = valueText,
                color = HudPalette.Mint,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = HudPalette.Mint,
                activeTrackColor = HudPalette.Emerald,
                inactiveTrackColor = HudPalette.Slate800,
                activeTickColor = HudPalette.Mint,
                inactiveTickColor = HudPalette.Slate500
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun HudSectionLabel(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            color = HudPalette.SkyLight,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(HudPalette.Sky33)
        )
    }
}

@Composable
private fun NudgeButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = HudPalette.SlateBlue70066,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = HudPalette.TextSoft,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// GameKeyboardBar is implemented in GameKeyboard.kt.

@Composable
fun BoxScope.ConsoleLogsDrawer(
    consoleLines: List<String>,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    Surface(
        color = HudPalette.InkPanelAltF2,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .align(Alignment.Center)
            .fillMaxWidth(0.88f)
            .height(260.dp)
            .border(1.dp, HudPalette.Violet66, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HudPalette.InkNight)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Console Logs (${consoleLines.size})",
                    color = HudPalette.TextPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallHudPill("Copy") {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("KryonLogs", consoleLines.joinToString("\n")))
                    }
                    Surface(
                        onClick = onClose,
                        color = HudPalette.RoseCC,
                        shape = CircleShape,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Close Console Logs",
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(12.dp)
            ) {
                if (consoleLines.isEmpty()) {
                    item {
                        Text(
                            text = "Waiting for JVM / Minecraft logs...",
                            color = HudPalette.TextDim,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                } else {
                    items(consoleLines) { line ->
                        Text(
                            text = line,
                            color = HudPalette.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBarIconBtn(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(HudPalette.Slate70044)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = HudPalette.TextPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun SmallHudPill(
    label: String,
    bgColor: Color = HudPalette.SlateBlue70077,
    textColor: Color = HudPalette.TextPrimary,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = bgColor,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
