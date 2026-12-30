package com.kryon.launcher.game

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Undo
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.kryon.launcher.R
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.runtime.BootProgress
import com.kryon.launcher.core.model.HudGeometry
import com.kryon.launcher.core.model.ExtraKeyBinding
import com.kryon.launcher.core.model.KeyNames
import com.kryon.launcher.core.model.withExtraKey
import com.kryon.launcher.core.model.withoutExtraKey
import com.kryon.launcher.core.model.resetSlot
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
private const val GLFW_KEY_A = 65
private const val GLFW_KEY_F = 70
private const val GLFW_KEY_Q = 81
private const val GLFW_KEY_T = 84
private const val GLFW_KEY_F5 = 294
private const val GLFW_KEY_LEFT_CONTROL = 341

// The stage → step mapping and the progress maths live in :core:runtime as
// `BootProgress`, where they are unit-tested against the stage strings GameActivity
// actually emits. The per-stage icon table that used to sit here was never drawn by
// any layout, so it went with it: this file only draws, the model owns the order.

private val BOOT_VIOLET = Color(0xFFA855F7)
private val BOOT_VIOLET_LIGHT = Color(0xFFC084FC)
private val BOOT_VIOLET_DEEP = Color(0xFF6D28D9)
private val BOOT_HAIRLINE = Color(0x33FFFFFF)
private val BOOT_CHIP_FILL = Color(0x8C0B0F17)

/**
 * Key art behind the boot screen: one decode, one upscale, no per-frame work.
 * The scrims are what make the design hold together — the art stays visible at
 * the edges while the middle is crushed far enough that white text keeps
 * contrast on an OLED phone in daylight.
 */
@Composable
private fun BootBackdrop() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HudPalette.InkVoid)
    ) {
        Image(
            painter = painterResource(R.drawable.boot_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xE605070B),
                        0.34f to Color(0xB305070B),
                        0.66f to Color(0xD905070B),
                        1f to Color(0xF205070B)
                    )
                )
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0x9905070B), Color(0x2205070B), Color(0x9905070B))
                    )
                )
        )
    }
}

@Composable
private fun BootChip(
    label: String,
    icon: ImageVector? = null,
    dot: Color? = null,
    tint: Color = HudPalette.TextSoft
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(BOOT_CHIP_FILL)
            .border(1.dp, BOOT_HAIRLINE, RoundedCornerShape(999.dp))
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (dot != null) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
        }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        }
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun BootHeroCard(spin: Float, halo: Float) {
    Box(modifier = Modifier.size(152.dp), contentAlignment = Alignment.Center) {
        // Revolves as a layer transform: no gradient is redrawn per frame.
        Box(
            modifier = Modifier
                .size(152.dp)
                .graphicsLayer { rotationZ = spin }
                .border(
                    width = 2.dp,
                    brush = Brush.sweepGradient(
                        listOf(Color(0x00A855F7), BOOT_VIOLET, Color(0x00A855F7))
                    ),
                    shape = CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(126.dp)
                .background(
                    Brush.radialGradient(
                        listOf(
                            BOOT_VIOLET.copy(alpha = 0.14f + 0.16f * halo),
                            Color.Transparent
                        )
                    ),
                    CircleShape
                )
        )
        Box(
            modifier = Modifier
                .size(98.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xD90B0F17))
                .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.kryon_brand_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(66.dp)
            )
        }
    }
}

@Composable
private fun BootStageDivider(label: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(BOOT_HAIRLINE)
        )
        Text(
            text = label.uppercase(),
            color = HudPalette.Mint,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(BOOT_HAIRLINE)
        )
    }
}

@Composable
private fun BootProgressBar(progress: Float) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x1AFFFFFF))
                .border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(999.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceAtLeast(0.03f))
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(BOOT_VIOLET_DEEP, BOOT_VIOLET, BOOT_VIOLET_LIGHT)
                        )
                    )
            )
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text = "${(progress * 100).toInt()}%",
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Full-screen loading screen shown while the JVM and Minecraft renderer
 * boot. Professional, not decorative: the four stages it steps through are
 * `BootProgress.STAGE_TITLES`, i.e. the same model the bar is drawn from, so it
 * never invents percentages or ETAs — it shows what is happening and what is
 * next. A rotating card of genuine tips keeps a long first boot from feeling dead.
 */
@Composable
fun GameBootOverlay(
    instanceName: String,
    minecraftVersion: String,
    rendererName: String,
    bootStage: String = "",
    logTail: List<String> = emptyList(),
    fps: Int = -1,
    onShowLogs: () -> Unit,
    onExit: () -> Unit
) {
    // Honest clock: whole seconds actually spent on this screen.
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
        animationSpec = tween(durationMillis = 320),
        label = "bootFadeIn"
    )

    val stageIndex = remember(bootStage) { BootProgress.indexFor(bootStage) }
    var stageEnteredAtSec by remember { mutableStateOf(0) }
    LaunchedEffect(stageIndex) { stageEnteredAtSec = elapsedSec }
    val stageSeconds = (elapsedSec - stageEnteredAtSec).coerceAtLeast(0)
    val stageTitle = BootProgress.titleFor(stageIndex)
    val progress = BootProgress.fractionFor(stageIndex)

    // Every value below drives a LAYER TRANSFORM or a BRUSH. No per-frame
    // Canvas drawing happens anywhere on this screen: the v1.0.3 crash was a
    // main-thread draw exception from an animated full-screen Canvas.
    val anim = rememberInfiniteTransition(label = "bootAnim")
    val ringSpin by anim.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2600, easing = LinearEasing)),
        label = "ringSpin"
    )
    val halo by anim.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo"
    )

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
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BootChip(label = elapsedFormatted, icon = Icons.Default.Speed)
                BootChip(label = "$stageTitle…", dot = HudPalette.Emerald)
                Spacer(Modifier.weight(1f))
                if (fps >= 0) {
                    BootChip(label = "$fps FPS", icon = Icons.Default.Gamepad)
                }
            }

            Spacer(Modifier.weight(1f))

            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BootHeroCard(spin = ringSpin, halo = halo)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "KRYON",
                    color = Color.White.copy(alpha = 0.86f),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 9.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "Minecraft",
                        fontSize = 31.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = minecraftVersion,
                        style = TextStyle(
                            fontSize = 31.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                            brush = Brush.linearGradient(
                                listOf(BOOT_VIOLET_LIGHT, BOOT_VIOLET_DEEP)
                            )
                        )
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BootChip(
                        label = "Minecraft $minecraftVersion",
                        icon = Icons.Default.Gamepad
                    )
                    BootChip(
                        label = rendererName,
                        icon = Icons.Default.Terminal,
                        tint = HudPalette.Mint
                    )
                }
                Spacer(Modifier.height(22.dp))
                BootStageDivider(stageTitle)
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Terminal,
                        contentDescription = null,
                        tint = HudPalette.Slate400,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = bootStage.ifBlank { "Waiting for the launcher to report a stage…" },
                        color = HudPalette.TextSoft,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Icon(
                        Icons.Default.Speed,
                        contentDescription = null,
                        tint = HudPalette.Slate500,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "${stageSeconds}s in this stage",
                        color = HudPalette.Slate400,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(Modifier.height(18.dp))
                BootProgressBar(progress)
                if (logTail.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = logTail.last(),
                        // §8 of the interface audit: Slate500 on the ink panel measured
                        // 3.5–4.1:1 — above the 3:1 floor for incidental text but below
                        // AA for anything meant to be read.
                        color = HudPalette.Slate400,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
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
                        .clip(RoundedCornerShape(12.dp))
                        .background(HudPalette.InkPanelAlt99)
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                        .clickable(onClick = onExit)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = null,
                            tint = HudPalette.RoseTint,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("Cancel", color = HudPalette.RoseTint, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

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
                            // I-41: 46 dp was two dp under the touch minimum, on the dialog
                            // that decides whether a session ends.
                            .height(48.dp)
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
                            .height(48.dp)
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

    // Press and release in the SAME frame is dropped by Minecraft: it samples
    // key state per frame, so when a phone renders slowly both events land
    // between two polls and the key never registers. That is why the pause
    // menu opened on some devices and did nothing on others. Hold the key for
    // ~90 ms so at least one frame always sees it pressed.
    val keyScope = rememberCoroutineScope()
    fun tapKey(code: Int) {
        if (!hostBridgeLoaded) return
        runCatching {
            CallbackBridge.sendKeyPress(code, true)
            keyScope.launch {
                delay(90L)
                runCatching { CallbackBridge.sendKeyPress(code, false) }
            }
        }
    }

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
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editMode) {
                // Drag handle: the detector lives ONLY on this grip, never on
                // the whole bar. The old whole-surface detector stole taps
                // from Done whenever the finger drifted past touch slop,
                // which read as "Done does nothing".
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(HudPalette.SlateBlue70077)
                        .pointerInput("dragTopbarGrip") {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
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
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Drag top bar",
                        tint = HudPalette.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                SmallHudPill(
                    label = "Done",
                    bgColor = HudPalette.EmeraldCC,
                    textColor = Color.Black,
                    onClick = onDoneEditing
                )
            } else {
                // I-39: HUD labels no longer name desktop keys on a touch-only HUD. The
                // keys still work from a physical keyboard; they are just not the label of
                // a button you tap with a thumb.
                TopBarIconBtn(Icons.Default.Pause, "Pause") {
                    tapKey(GLFW_KEY_ESCAPE)
                }
                TopBarIconBtn(Icons.Default.ChatBubbleOutline, "Chat / Keyboard") {
                    if (isGrabbed) tapKey(GLFW_KEY_T)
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
 * Runs a chat command through the game's own chat screen: `/` opens chat with the slash,
 * the characters follow, Enter sends it. If cheats are off, the game reports it in chat.
 *
 * - [scope] must outlive the menu: every action dismisses the menu first, so a scope owned
 *   by the menu is cancelled before the first delay. Callers pass a scope from the HUD
 *   composition, which lives as long as the session.
 * - Waits are generous on purpose: a weak phone draws the chat screen at 12-20 FPS and a
 *   short delay drops the first characters.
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
            if (!showGamemode) {
                // Moving a control is the most common reason to open this menu, so it gets
                // a full-width primary row instead of sharing a row with eight equal tiles.
                // It is the largest target in the menu and it says what it does, which is
                // the difference between "Edit HUD" being found and being guessed at.
                Surface(
                    onClick = {
                        onDismiss()
                        onEnterEditMode()
                    },
                    color = HudPalette.Sky.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .border(1.dp, HudPalette.Sky66, RoundedCornerShape(14.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = HudPalette.SkyLight,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Edit HUD",
                                color = HudPalette.TextBright,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Move, resize and hide the on-screen controls",
                                color = HudPalette.TextSoft,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = HudPalette.SkyLight,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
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
                        label = "Camera",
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
                        label = "Offhand",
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
 * The first minute of a world, said once and then gone.
 *
 * The 30-90 s after a world loads are chunk generation, shader compilation and JIT
 * warmup, which is when the frame rate is at its worst. One calm note with a hairline that
 * fills as the world settles, dismissed by its own close button, and removed on its own
 * after [SETTLE_NOTICE_MS]. It states no frame rate: it says the game is busy, not how fast
 * it will run.
 */
@Composable
fun BoxScope.WorldSettleNotice(
    /** Elapsed ms since the world became playable, or null when not in a world yet. */
    sinceWorldJoinMs: Long?,
    /** Hidden while the player is in a menu, editing the HUD, or after they dismissed it. */
    suppressed: Boolean,
    onDismiss: () -> Unit
) {
    val elapsed = sinceWorldJoinMs ?: return
    if (suppressed || elapsed > SETTLE_NOTICE_MS) return
    // The hairline glides instead of ticking: the value arrives once a second, and a bar
    // that jumps in 60 steps reads as a stutter — which is the opposite of the message.
    val progress by animateFloatAsState(
        targetValue = (elapsed.toFloat() / SETTLE_NOTICE_MS).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 1000, easing = LinearEasing),
        label = "settleProgress"
    )
    // Enters from just above with a short fade so it reads as a message arriving, not as a
    // panel that was always there and is now in the way.
    AnimatedVisibility(
        visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
        enter = fadeIn(tween(260)) + slideInVertically(tween(260)) { -it / 3 },
        modifier = Modifier.align(Alignment.TopCenter)
    ) {
    Surface(
        color = HudPalette.InkPanelAltF2,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 12.dp,
        modifier = Modifier
            .padding(top = 68.dp, start = 16.dp, end = 16.dp)
            .widthIn(max = 380.dp)
            .border(1.dp, HudPalette.Sky33, RoundedCornerShape(14.dp))
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.HourglassEmpty,
                    contentDescription = null,
                    tint = HudPalette.Mint,
                    modifier = Modifier.size(16.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = "Building the world",
                        color = HudPalette.TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        // Present tense, one line, no numbers to argue with: the
                        // progress bar already shows how far along this is.
                        text = "Chunks and textures are still streaming in.",
                        color = HudPalette.TextSoft,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Dismiss",
                        tint = HudPalette.TextSoft,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            // Hairline progress: 2 dp, fills over the settle window, then the whole card
            // leaves. Reads as "something is finishing", which is the entire message.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(HudPalette.Sky33)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(2.dp)
                        .background(HudPalette.Mint)
                )
            }
        }
    }
    }
}

/** How long the settle note is willing to be on screen. */
private const val SETTLE_NOTICE_MS = 60_000L

@Composable
fun BoxScope.BedrockHudEditorPanel(
    layoutConfig: ControlLayoutConfig,
    selectedHudId: String,
    onSelectHudId: (String) -> Unit,
    onUpdateLayout: (ControlLayoutConfig) -> Unit,
    onSaveAndClose: () -> Unit,
    /**
     * History is owned by GameActivity, not by this panel: a drag or slider on the HUD
     * itself is an edit too, and it never passes through here. The panel only presses
     * the buttons and reads whether there is anything to go back to.
     */
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onResetLayout: () -> Unit = {}
) {
    // A phone in landscape has roughly 740x330 dp: height is the scarce axis, width is
    // not. The old editor stacked a status strip on top with a sheet underneath, which
    // together ate ~60% of that height and covered the very controls it exists to move.
    // This one spends width instead: a vertical rail plus one narrow inspector, docked
    // to the half of the screen that does *not* hold the control being edited.
    var tab by remember { mutableStateOf(HudEditorTab.CONTROLS) }
    // The editor opens with the inspector *closed*. The panel is 268 dp wide out of a
    // landscape phone's ~740, so starting it open covered a third of the HUD the player
    // came here to arrange — and the controls it covered were the ones being dragged.
    // The rail is the whole editor until a tab is tapped; the hint below the rail says
    // what to do with the controls that are now all visible.
    var panelOpen by remember { mutableStateOf(false) }

    val hideableHudIds = remember {
        setOf("crouch", "attack", "use", "offhand", "sprint", "voice", "hotbar", "topbar")
    }

    val hudElements = remember(layoutConfig.extraKeys) {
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
        ) + layoutConfig.extraKeys.map { binding ->
            // Mod and custom keys join the same grid: selecting one lets the existing
            // drag / size / opacity / reset machinery work on it with no special case.
            HudElementDef(binding.id, "${binding.label} key", Icons.Default.Keyboard)
        }
    }
    val selectedDef = hudElements.firstOrNull { it.id == selectedHudId }
    val selectedSlotCfg = layoutConfig.slotFor(selectedHudId)
    val selectedIndex = hudElements.indexOfFirst { it.id == selectedHudId }

    /**
     * Walk to the previous/next control without aiming at it on the HUD.
     *
     * Selecting the control you meant was the hardest part of the old editor: the
     * buttons are small, they overlap at the screen edges, and the inspector's grid
     * required a scroll to reach half of them. Two arrow taps now reach every control
     * in the layout, in order, including mod keys.
     */
    fun stepSelection(delta: Int) {
        if (hudElements.isEmpty()) return
        val size = hudElements.size
        val from = selectedIndex.coerceAtLeast(0)
        onSelectHudId(hudElements[((from + delta) % size + size) % size].id)
    }

    // One section open at a time, none allowed (null). The old pane stacked the selection
    // grid, position, two sliders with their ± rows, the whole mod-key list and the reset
    // row in a single scrolling column — on a 330 dp-tall landscape phone that is three
    // screens, and the control you were editing was behind the panel while you scrolled.
    var openSection by remember { mutableStateOf<HudEditorSection?>(HudEditorSection.POSITION) }

    /** Open [section], or close it if it is already the open one (so none can be open). */
    fun toggleSection(section: HudEditorSection) {
        openSection = if (openSection == section) null else section
    }

    // One nudge is one dp: 3 px at 3x density (a move you can see), 1 px at 1x (a fine
    // one). The old fixed values — 6 px in the strip, 8 px in the sheet — were two
    // different distances on two screens, and neither meant anything physical.
    val density = LocalDensity.current.density
    // With "snap to grid" on, a 1 dp nudge is snapped straight back to where it came
    // from — the arrows appeared dead. A nudge is one grid step when snapping is on,
    // and one dp when it is off.
    val nudgeStep = if (layoutConfig.snapToGrid) {
        HudGeometry.GRID_DP * density
    } else {
        HudGeometry.nudgeStepPx(density)
    }

    fun updateSelectedSlot(transform: (HudButtonSlot) -> HudButtonSlot) {
        onUpdateLayout(
            layoutConfig.copy(
                buttonSlots = layoutConfig.buttonSlots + (selectedHudId to transform(selectedSlotCfg))
            )
        )
    }

    fun nudgeSelected(dx: Float, dy: Float) {
        updateSelectedSlot { it.copy(offsetX = it.offsetX + dx, offsetY = it.offsetY + dy) }
    }

    // The editor docks opposite the control being edited. That is the property the old
    // bottom sheet could not have: it covered the bottom third of the screen, which is
    // exactly where every control lives, so the control you were adjusting was behind
    // the panel you were adjusting it with.
    val actionSideControls = remember {
        setOf("attack", "use", "jump", "crouch", "sprint", "voice", "offhand", "hotbar", "topbar")
    }
    val selectedSitsRight = if (layoutConfig.leftHanded) {
        // Left-handed mirrors the clusters: the action buttons move to the left.
        selectedHudId !in actionSideControls
    } else {
        selectedHudId in actionSideControls
    }

    val rail: @Composable () -> Unit = {
        HudEditorRail(
            selectedTab = tab,
            panelOpen = panelOpen,
            canUndo = canUndo,
            canRedo = canRedo,
            onUndo = onUndo,
            onRedo = onRedo,
            // Tapping the active pane collapses the inspector: with the rail alone the
            // whole HUD is visible again, which is the mode you want while dragging.
            onSelectTab = { next ->
                if (panelOpen && tab == next) {
                    panelOpen = false
                } else {
                    tab = next
                    panelOpen = true
                }
            },
            onDone = onSaveAndClose
        )
    }

    val inspector: @Composable () -> Unit = {
        Surface(
            color = HudPalette.InkPanelAltF2,
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(min = 210.dp, max = 268.dp)
                .border(1.dp, HudPalette.Sky66, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedDef?.label ?: selectedHudId,
                            color = HudPalette.TextPrimary,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when (tab) {
                                HudEditorTab.CONTROLS ->
                                    if (selectedIndex >= 0) {
                                        "Control ${selectedIndex + 1} of ${hudElements.size}"
                                    } else {
                                        "Pick a control"
                                    }

                                HudEditorTab.FEEL -> "Camera and movement"
                                HudEditorTab.PRESETS -> "One-tap layouts"
                            },
                            color = HudPalette.Sky,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                    HudNavButton(Icons.Default.KeyboardArrowLeft, "Previous control") {
                        stepSelection(-1)
                    }
                    HudNavButton(Icons.Default.KeyboardArrowRight, "Next control") {
                        stepSelection(1)
                    }
                    // One Done (the rail's check) is enough. This pill collapses the
                    // inspector so the whole HUD is visible again without leaving edit mode.
                    SmallHudPill("Hide", HudPalette.Sky33) { panelOpen = false }
                }

                when (tab) {
                    HudEditorTab.CONTROLS -> {
                        Text(
                            text = "Tap a control on the screen or pick one below, then drag it.",
                            color = HudPalette.TextSoft,
                            style = MaterialTheme.typography.labelSmall
                        )
                        HudSelectionStrip(
                            elements = hudElements,
                            selectedId = selectedHudId,
                            onSelect = onSelectHudId
                        )
                        HudSectionToggle(
                            title = "POSITION",
                            summary = "x ${(selectedSlotCfg.offsetX / density).roundToInt()} · " +
                                "y ${(selectedSlotCfg.offsetY / density).roundToInt()} dp",
                            expanded = openSection == HudEditorSection.POSITION
                        ) {
                            toggleSection(HudEditorSection.POSITION)
                        }
                        if (openSection == HudEditorSection.POSITION) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    NudgeButton(Icons.Default.KeyboardArrowUp, "Nudge up") { nudgeSelected(0f, -nudgeStep) }
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        NudgeButton(Icons.Default.KeyboardArrowLeft, "Nudge left") { nudgeSelected(-nudgeStep, 0f) }
                                        NudgeButton(Icons.Default.KeyboardArrowRight, "Nudge right") { nudgeSelected(nudgeStep, 0f) }
                                    }
                                    NudgeButton(Icons.Default.KeyboardArrowDown, "Nudge down") { nudgeSelected(0f, nudgeStep) }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    // dp, not px: the number means the same physical distance
                                    // on a 1x tablet and a 3x phone.
                                    Text(
                                        text = "x ${(selectedSlotCfg.offsetX / density).roundToInt()} dp" +
                                            "   y ${(selectedSlotCfg.offsetY / density).roundToInt()} dp",
                                        color = HudPalette.Mint,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "Drag the control itself. The arrows move it one step; " +
                                            "snap keeps every control on the same 8 dp grid.",
                                        color = HudPalette.TextSoft,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SmallHudPill("Center") {
                                            updateSelectedSlot { it.copy(offsetX = 0f, offsetY = 0f) }
                                        }
                                        if (selectedHudId in hideableHudIds) {
                                            SmallHudPill(if (selectedSlotCfg.visible) "Hide" else "Show") {
                                                updateSelectedSlot { it.copy(visible = !it.visible) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        HudSectionToggle(
                            title = "SIZE & OPACITY",
                            summary = "${(selectedSlotCfg.scale * 100).roundToInt()}% · " +
                                "${(selectedSlotCfg.opacity * 100).roundToInt()}%",
                            expanded = openSection == HudEditorSection.SIZE
                        ) {
                            toggleSection(HudEditorSection.SIZE)
                        }
                        if (openSection == HudEditorSection.SIZE) {
                            // Sliders, not steppers. A 50 %→160 % size range in 5 % taps is 22
                            // taps to cross, and the opacity range another 18 — the old panel
                            // asked for forty taps to make a button big and faint. The slider
                            // is one drag end to end; the ± row underneath still exists for a
                            // single deliberate step, and now repeats while held so one press
                            // can walk the whole range.
                            HudSliderRow(
                                label = "Size",
                                valueText = "${(selectedSlotCfg.scale * 100).roundToInt()}%",
                                value = selectedSlotCfg.scale.coerceIn(0.5f, 1.6f),
                                range = 0.5f..1.6f,
                                steps = 21
                            ) { raw ->
                                // Quantised to 5 % so two controls matched by eye are really
                                // the same size — a slider that writes 0.8731 invites drift.
                                val quantised = (raw * 20f).roundToInt() / 20f
                                updateSelectedSlot { it.copy(scale = quantised.coerceIn(0.5f, 1.6f)) }
                            }
                            HudRepeatRow(
                                label = "Fine size",
                                onDecrease = { updateSelectedSlot { it.copy(scale = (it.scale - 0.05f).coerceIn(0.5f, 1.6f)) } },
                                onIncrease = { updateSelectedSlot { it.copy(scale = (it.scale + 0.05f).coerceIn(0.5f, 1.6f)) } }
                            )
                            HudSliderRow(
                                label = "Opacity",
                                valueText = "${(selectedSlotCfg.opacity * 100).roundToInt()}%",
                                value = selectedSlotCfg.opacity.coerceIn(0.10f, 1.0f),
                                range = 0.10f..1.0f,
                                steps = 17
                            ) { raw ->
                                val quantised = (raw * 20f).roundToInt() / 20f
                                updateSelectedSlot { it.copy(opacity = quantised.coerceIn(0.10f, 1.0f)) }
                            }
                            HudRepeatRow(
                                label = "Fine opacity",
                                onDecrease = { updateSelectedSlot { it.copy(opacity = (it.opacity - 0.05f).coerceIn(0.10f, 1.0f)) } },
                                onIncrease = { updateSelectedSlot { it.copy(opacity = (it.opacity + 0.05f).coerceIn(0.10f, 1.0f)) } }
                            )
                        }
                        HudSectionToggle(
                            title = "MOD & CUSTOM KEYS",
                            summary = if (layoutConfig.extraKeys.isEmpty()) {
                                "none"
                            } else {
                                "${layoutConfig.extraKeys.size} keys"
                            },
                            expanded = openSection == HudEditorSection.KEYS
                        ) {
                            toggleSection(HudEditorSection.KEYS)
                        }
                        if (openSection == HudEditorSection.KEYS) {
                            // Keys are added automatically for installed mods (Cobblemon's
                            // R/M/O, Voice Chat's V, …) and removed with them; anything else
                            // the player wants can be added by hand, from the full PC
                            // keyboard, not from a shortlist.
                            var pickerOpen by remember { mutableStateOf(false) }
                            if (layoutConfig.extraKeys.isEmpty()) {
                                Text(
                                    text = "No mod keys yet. Install a mod that has its own keybind " +
                                        "(Cobblemon, Simple Voice Chat…) and its key appears here; " +
                                        "or add any key you want below.",
                                    color = HudPalette.TextSoft,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    layoutConfig.extraKeys.forEach { binding ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = KeyNames.of(binding.glfwKey),
                                                color = HudPalette.Mint,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = if (binding.isManual) "added by you" else binding.source,
                                                color = HudPalette.TextSoft,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            SmallHudPill("Edit", HudPalette.Sky33) { onSelectHudId(binding.id) }
                                            SmallHudPill("Remove", HudPalette.Sky33) {
                                                onUpdateLayout(layoutConfig.withoutExtraKey(binding.id))
                                            }
                                        }
                                    }
                                }
                            }
                            SmallHudPill("Add a key…", HudPalette.Sky33) { pickerOpen = true }
                            if (pickerOpen) {
                                HudKeyPicker(
                                    onPick = { key ->
                                        val label = KeyNames.of(key)
                                        // Same code twice is the same button: re-adding just
                                        // selects the existing one instead of stacking copies.
                                        val existing = layoutConfig.extraKeys.firstOrNull { it.glfwKey == key }
                                        if (existing != null) {
                                            onSelectHudId(existing.id)
                                        } else {
                                            onUpdateLayout(
                                                layoutConfig.withExtraKey(ExtraKeyBinding.manual(key, label))
                                            )
                                        }
                                        pickerOpen = false
                                    },
                                    onDismiss = { pickerOpen = false }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallHudPill("Reset this control", HudPalette.Sky33) {
                                // Drops the override entirely: position, size, opacity and
                                // visibility return to the layout's own defaults.
                                onUpdateLayout(layoutConfig.resetSlot(selectedHudId))
                            }
                        }
                        HudToggleRow("Snap to grid", layoutConfig.snapToGrid) {
                            onUpdateLayout(layoutConfig.copy(snapToGrid = !layoutConfig.snapToGrid))
                        }
                    }

                    HudEditorTab.FEEL -> {
                        HudSectionLabel("LOOK")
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
                        HudToggleRow("Invert look Y", layoutConfig.invertY) {
                            onUpdateLayout(layoutConfig.copy(invertY = !layoutConfig.invertY))
                        }
                        HudSliderRow(
                            label = "Joystick deadzone",
                            valueText = "${(layoutConfig.joystickDeadzone * 100).roundToInt()}%",
                            value = layoutConfig.joystickDeadzone.coerceIn(0.05f, 0.45f),
                            range = 0.05f..0.45f
                        ) { onUpdateLayout(layoutConfig.copy(joystickDeadzone = it.coerceIn(0.05f, 0.45f))) }

                        HudSectionLabel("MOVEMENT")
                        HudToggleRow("Joystick movement", layoutConfig.useJoystick) {
                            onUpdateLayout(layoutConfig.copy(useJoystick = !layoutConfig.useJoystick))
                        }
                        HudToggleRow("Auto-jump", layoutConfig.autoJump) {
                            onUpdateLayout(layoutConfig.copy(autoJump = !layoutConfig.autoJump))
                        }
                        HudToggleRow("Left-handed layout", layoutConfig.leftHanded) {
                            onUpdateLayout(layoutConfig.copy(leftHanded = !layoutConfig.leftHanded))
                        }
                        HudSegmentedRow(
                            label = "Sprint button",
                            options = listOf(
                                "Hold" to ToggleMode.HOLD,
                                "Toggle" to ToggleMode.TOGGLE,
                                "Double-tap" to ToggleMode.DOUBLE_TAP_FORWARD
                            ),
                            selected = layoutConfig.sprintMode
                        ) { onUpdateLayout(layoutConfig.copy(sprintMode = it)) }
                        HudSegmentedRow(
                            label = "Sneak button",
                            options = listOf(
                                "Hold" to ToggleMode.HOLD,
                                "Toggle" to ToggleMode.TOGGLE
                            ),
                            selected = layoutConfig.sneakMode
                        ) { onUpdateLayout(layoutConfig.copy(sneakMode = it)) }

                        HudSectionLabel("ALL CONTROLS")
                        HudButtonScaleRow(layoutConfig) { onUpdateLayout(it) }
                        HudToggleRow("Show FPS chip", layoutConfig.showFps) {
                            onUpdateLayout(layoutConfig.copy(showFps = !layoutConfig.showFps))
                        }
                        HudToggleRow("Show button labels", layoutConfig.showButtonLabels) {
                            onUpdateLayout(layoutConfig.copy(showButtonLabels = !layoutConfig.showButtonLabels))
                        }
                    }

                    HudEditorTab.PRESETS -> {
                        HudSectionLabel("ONE-TAP LAYOUTS")
                        Text(
                            text = "A preset changes size, opacity and handedness only — the button positions you dragged stay exactly where they are.",
                            color = HudPalette.TextSoft,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ControlLayoutConfig.Preset.entries.forEach { preset ->
                                HudPresetCard(
                                    label = preset.label,
                                    description = preset.description,
                                    onClick = { onUpdateLayout(layoutConfig.withPreset(preset)) }
                                )
                            }
                        }
                        HudSectionLabel("RESET")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SmallHudPill("Reset all controls", HudPalette.Sky33) { onResetLayout() }
                        }
                        Text(
                            // The old reset built a fresh ControlLayoutConfig(), which also
                            // threw away sensitivity, deadzone and sneak mode — settings the
                            // player never asked to lose. This one moves controls only.
                            text = "Puts every control back to its default place and size. Camera, movement and Minecraft settings are not touched.",
                            color = HudPalette.Slate400,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }

    // The dock used to be nailed to one edge (it only flipped when the inspector
    // re-opened), which meant the tools could sit exactly where your thumb needed to
    // work. It is now a free-floating group: grab the grip above the rail and drag it
    // anywhere along the screen. The rail keeps its own edge-relative order so the
    // inspector still opens *inboard* of the edge it is nearest.
    var dockOffsetPx by remember { mutableFloatStateOf(-1f) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val dockDensity = LocalDensity.current.density
        val railWidthPx = 56.dp.value * dockDensity
        val inspectorWidthPx = if (panelOpen) 268.dp.value * dockDensity else 0f
        val paddingPx = 16.dp.value * dockDensity
        val dockWidthPx = railWidthPx + inspectorWidthPx + paddingPx
        val maxOffsetPx = (constraints.maxWidth - dockWidthPx).coerceAtLeast(0f)
        // First placement follows the old rule (dock opposite the control being edited);
        // after that the dock is where the player dragged it. -1 means "not placed yet".
        LaunchedEffect(maxOffsetPx, panelOpen) {
            dockOffsetPx = if (dockOffsetPx < 0f) {
                if (selectedSitsRight) 0f else maxOffsetPx
            } else {
                dockOffsetPx.coerceIn(0f, maxOffsetPx)
            }
        }
        // "Here or there": the dock's side is decided by where it actually is, not by a
        // remembered flag, so a drag to the other edge flips the inspector inboard.
        val dockOnRight = dockOffsetPx > maxOffsetPx / 2f

        // Claim the touches that land on the dock's background. Without this a drag
        // across the inspector's empty space reached the HUD underneath and moved
        // whichever control was selected — the panel felt like it was tugging at the
        // game while you used it.
        //
        // It is a sibling *behind* the dock, not a pointerInput on the dock itself: a
        // parent that consumes the first down also swallows the taps meant for its own
        // buttons.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(dockOffsetPx.roundToInt(), 0) }
                .fillMaxHeight(0.94f)
                .width(with(LocalDensity.current) { dockWidthPx.toDp() })
                .pointerInput("hudEditorDock") {
                    awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() }
                }
        )

        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(dockOffsetPx.roundToInt(), 0) }
                .fillMaxHeight(0.94f)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (dockOnRight) {
                if (panelOpen) inspector()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HudDockGrip(
                        onDrag = { delta ->
                            dockOffsetPx = (dockOffsetPx + delta).coerceIn(0f, maxOffsetPx)
                        }
                    )
                    rail()
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HudDockGrip(
                        onDrag = { delta ->
                            dockOffsetPx = (dockOffsetPx + delta).coerceIn(0f, maxOffsetPx)
                        }
                    )
                    rail()
                }
                if (panelOpen) inspector()
            }
        }

        // First-run hint, six seconds, then gone: the editor now opens with every control
        // visible, and "the buttons can be dragged" is not something a screen full of
        // buttons communicates on its own. It sits at the top because the bottom strip
        // belongs to the hotbar the player is also allowed to drag.
        var showHint by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            delay(6_000)
            showHint = false
        }
        if (showHint) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(HudPalette.InkPanelAltF2)
                    .border(1.dp, HudPalette.Sky33, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "Drag any control to move it — the rail sizes, restyles and resets",
                    color = HudPalette.TextSoft,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

/**
 * The grab handle for the editor dock — a small ribbed pill above the rail.
 *
 * A dedicated handle rather than "drag the panel anywhere": the inspector is full of
 * sliders and buttons, and a panel that moves when you drag its body is how you get
 * sliders that teleport the whole editor instead of changing a value.
 */
/**
 * The always-available way to move a control.
 *
 * Dragging the control itself is the fast path, but it asks for a finger exactly on a 46-54 dp
 * button that is already under the player's thumb — and the floating dock can sit on top of the
 * very control being moved. This bar is docked to the bottom edge, names the selected control,
 * shows where it is in dp, and moves it in 4 dp steps (hold an arrow to repeat) so a control can
 * always be placed, whether or not the drag lands. Done saves and closes the editor.
 */
@Composable
fun BoxScope.BedrockHudMoveBar(
    layoutConfig: ControlLayoutConfig,
    selectedHudId: String,
    onUpdateLayout: (ControlLayoutConfig) -> Unit,
    onDone: () -> Unit
) {
    val density = LocalDensity.current.density
    val slot = layoutConfig.slotFor(selectedHudId)
    val step = 4f * density
    val label = hudControlLabel(layoutConfig, selectedHudId)

    fun write(next: HudButtonSlot) {
        onUpdateLayout(
            layoutConfig.copy(buttonSlots = layoutConfig.buttonSlots + (selectedHudId to next))
        )
    }

    Surface(
        color = HudPalette.InkPanelAltF2,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 6.dp, start = 8.dp, end = 8.dp)
            // Bounded width so the size/opacity sliders below get a real
            // track to fill instead of collapsing to their intrinsic size.
            .fillMaxWidth(0.96f)
            .widthIn(max = 640.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.width(96.dp)) {
                Text(
                    text = label,
                    color = HudPalette.SkyLight,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${(slot.offsetX / density).roundToInt()}, " +
                        "${(slot.offsetY / density).roundToInt()} dp",
                    color = HudPalette.TextSoft,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HoldRepeatButton(Icons.Default.KeyboardArrowUp, "Move $label up") {
                    write(slot.copy(offsetY = slot.offsetY - step))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    HoldRepeatButton(Icons.Default.KeyboardArrowLeft, "Move $label left") {
                        write(slot.copy(offsetX = slot.offsetX - step))
                    }
                    HoldRepeatButton(Icons.Default.KeyboardArrowDown, "Move $label down") {
                        write(slot.copy(offsetY = slot.offsetY + step))
                    }
                    HoldRepeatButton(Icons.Default.KeyboardArrowRight, "Move $label right") {
                        write(slot.copy(offsetX = slot.offsetX + step))
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                HoldRepeatButton(Icons.Default.Add, "Bigger $label") {
                    write(slot.copy(scale = (slot.scale + 0.1f).coerceAtMost(1.8f)))
                }
                HoldRepeatButton(Icons.Default.Remove, "Smaller $label") {
                    write(slot.copy(scale = (slot.scale - 0.1f).coerceAtLeast(0.6f)))
                }
            }
            SmallHudPill("Done", HudPalette.EmeraldCC) { onDone() }
        }
            // Size + opacity for the selected control, right here in the bar:
            // the editor panel has the same sliders, but reaching them meant
            // leaving the control being adjusted to open a section. Here the
            // selected control, its arrows and its sliders are one surface.
            // Quantised to 5% like the panel, so controls matched by eye in
            // either place really are the same size/opacity.
            HudSliderRow(
                label = "Size",
                valueText = "${(slot.scale * 100).roundToInt()}%",
                value = slot.scale.coerceIn(0.5f, 1.8f),
                range = 0.5f..1.8f,
                steps = 25
            ) { raw ->
                val quantised = (raw * 20f).roundToInt() / 20f
                write(slot.copy(scale = quantised.coerceIn(0.5f, 1.8f)))
            }
            HudSliderRow(
                label = "Opacity",
                valueText = "${(slot.opacity * 100).roundToInt()}%",
                value = slot.opacity.coerceIn(0.10f, 1.0f),
                range = 0.10f..1.0f,
                steps = 17
            ) { raw ->
                val quantised = (raw * 20f).roundToInt() / 20f
                write(slot.copy(opacity = quantised.coerceIn(0.10f, 1.0f)))
            }
        }
    }
}

/** Human name for a control id, for the bar that moves it. */
private fun hudControlLabel(layoutConfig: ControlLayoutConfig, id: String): String {
    layoutConfig.extraKeys.firstOrNull { it.id == id }?.let { return "${it.label} key" }
    return when (id) {
        "joystick" -> "Move pad"
        "jump" -> "Jump"
        "crouch" -> "Sneak"
        "attack" -> "Attack"
        "use" -> "Use"
        "offhand" -> "Offhand"
        "sprint" -> "Sprint"
        "voice" -> "Voice"
        "hotbar" -> "Hotbar"
        "topbar" -> "Top bar"
        else -> id
    }
}

@Composable
private fun HudDockGrip(onDrag: (Float) -> Unit) {
    val latestOnDrag by rememberUpdatedState(onDrag)
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(HudPalette.SlateBlue70066)
            .border(1.dp, HudPalette.Sky33, RoundedCornerShape(13.dp))
            .pointerInput("hudDockGrip") {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    latestOnDrag(dragAmount)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Three ribs: reads as "grab me" without a label taking width.
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .size(width = 2.dp, height = 12.dp)
                        .background(HudPalette.Sky66, RoundedCornerShape(1.dp))
                )
            }
        }
    }
}

/**
 * The editor's spine: six icon buttons, always in the same place, always on screen.
 *
 * Vertical because a landscape phone has no height to give a horizontal strip. Undo
 * sits here rather than inside a pane, so it is one tap away at the exact
 * moment a drag goes wrong.
 */
@Composable
private fun HudEditorRail(
    selectedTab: HudEditorTab,
    panelOpen: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSelectTab: (HudEditorTab) -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            // 56 dp wide so every button is 44 dp across: the old 36 dp squares were
            // under the 44 dp minimum that the Done button's own comment already called
            // out, and the rail is the most-tapped thing in edit mode. Heights are 40 dp
            // because the rail has to fit a landscape phone's ~320 dp of usable height
            // without scrolling -- 52 + 40 x 5 + divider + spacing = 263 dp.
            .width(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(HudPalette.InkPanelAltF2)
            .border(1.dp, HudPalette.Sky66, RoundedCornerShape(16.dp))
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // A labelled Done, not just a tick: it is the one control every edit session
        // ends on, and an icon-only 36 dp tick was both ambiguous ("save? close?") and
        // under the 44 dp touch minimum.
        Surface(
            onClick = onDone,
            color = HudPalette.Emerald.copy(alpha = 0.16f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                // Full inner width of the 56 dp rail, so the labelled button aligns with
                // the icon buttons above it instead of widening the dock.
                .width(44.dp)
                .height(48.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Done — save and close the HUD editor",
                    tint = HudPalette.Emerald,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Done",
                    color = HudPalette.Emerald,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        HudRailButton(Icons.Default.Undo, "Undo the last HUD change", HudPalette.TextSoft, enabled = canUndo) { onUndo() }
        HudRailButton(Icons.Default.Redo, "Redo the undone HUD change", HudPalette.TextSoft, enabled = canRedo) { onRedo() }
        Box(
            modifier = Modifier
                .padding(vertical = 3.dp)
                .width(26.dp)
                .height(1.dp)
                .background(HudPalette.Sky33)
        )
        HudRailButton(
            Icons.Default.Gamepad,
            "Control position and size",
            HudPalette.Sky,
            selected = panelOpen && selectedTab == HudEditorTab.CONTROLS
        ) { onSelectTab(HudEditorTab.CONTROLS) }
        HudRailButton(
            Icons.Default.Tune,
            "Camera and movement",
            HudPalette.Sky,
            selected = panelOpen && selectedTab == HudEditorTab.FEEL
        ) { onSelectTab(HudEditorTab.FEEL) }
        HudRailButton(
            Icons.Default.Star,
            "Layout presets",
            HudPalette.Sky,
            selected = panelOpen && selectedTab == HudEditorTab.PRESETS
        ) { onSelectTab(HudEditorTab.PRESETS) }
    }
}

@Composable
private fun HudRailButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    enabled: Boolean = true,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = if (selected) HudPalette.Sky33 else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(width = 44.dp, height = 40.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else tint.copy(alpha = 0.30f),
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/**
 * The full PC keyboard, as a picker.
 *
 * "Add any key you want" is the request, so this is not a curated shortlist: digits,
 * A–Z, F1–F12, arrows, Space/Enter/Tab/Esc/Delete and the modifiers. The rows come
 * from [KeyNames.PICKER_ROWS] so the model is the single source of which keys exist.
 */
@Composable
private fun HudKeyPicker(
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = HudPalette.InkPanelAltF2,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Add a key",
                    color = HudPalette.TextPrimary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Tap a key to put it on the HUD. It presses that key in the game, " +
                        "the same as a keyboard.",
                    color = HudPalette.TextSoft,
                    style = MaterialTheme.typography.labelSmall
                )
                KeyNames.PICKER_ROWS.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { cap ->
                            Surface(
                                color = HudPalette.SlateBlue70066,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clickable { onPick(cap.glfwKey) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = cap.label,
                                        color = HudPalette.TextPrimary,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        // Keep the last row of a shorter group the same width as the rest.
                        repeat(12 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(2.dp))
                SmallHudPill("Close", HudPalette.Sky33) { onDismiss() }
            }
        }
    }
}

/** A ± pair for fine steps, which repeats while held.
 *
 * Five-percent steps are right for fine tuning and wrong for big changes: crossing
 * "small button" to "big button" is 22 separate taps. Holding here walks the range at
 * ~11 steps a second after a short pause, and a single tap still means exactly one step.
 */
@Composable
private fun HudRepeatRow(
    label: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    val latestDecrease by rememberUpdatedState(onDecrease)
    val latestIncrease by rememberUpdatedState(onIncrease)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            color = HudPalette.TextSoft,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.weight(1f)
        )
        HoldRepeatButton(Icons.Default.Remove, "Decrease $label") { latestDecrease() }
        HoldRepeatButton(Icons.Default.Add, "Increase $label") { latestIncrease() }
    }
}

@Composable
private fun HoldRepeatButton(
    icon: ImageVector,
    contentDescription: String,
    onStep: () -> Unit
) {
    val latestStep by rememberUpdatedState(onStep)
    val haptics = LocalHapticFeedback.current
    // Held state drives the repeat from a LaunchedEffect, NOT from inside the gesture:
    // AwaitPointerEventScope is a restricted coroutine scope, where delay() is a compile
    // error, and blocking that queue would stall the other pointers on the HUD anyway.
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(held) {
        if (!held) return@LaunchedEffect
        latestStep()
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        delay(320)
        while (true) {
            latestStep()
            delay(90)
        }
    }
    Surface(
        color = HudPalette.SlateBlue70066,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .size(width = 52.dp, height = 34.dp)
            .pointerInput(contentDescription) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    held = true
                    waitForUpOrCancellation()
                    held = false
                }
            },
        content = {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = HudPalette.TextSoft,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    )
}

/** The three jobs of the HUD editor, one per pane. */
private enum class HudEditorTab(val label: String) {
    CONTROLS("Controls"),
    FEEL("Feel"),
    PRESETS("Presets")
}

/** One preset: label, what it changes, and a tap target the size of a list row. */
@Composable
private fun HudPresetCard(
    label: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(HudPalette.SlateBlue70055)
            .border(1.dp, HudPalette.Slate800, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = HudPalette.TextPrimary,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = description,
                color = HudPalette.TextSoft,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Icon(
            Icons.Default.ChevronRight,
            contentDescription = null,
            tint = HudPalette.Sky,
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Label above a segmented control, used by the sprint/sneak mode rows. */
@Composable
private fun HudSegmentedRow(
    label: String,
    options: List<Pair<String, ToggleMode>>,
    selected: ToggleMode,
    onSelect: (ToggleMode) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            color = HudPalette.TextPrimary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
        HudSegmentedControl(options = options, selected = selected, onSelect = onSelect)
    }
}

/** Global size slider kept next to the per-control sliders it multiplies. */
@Composable
private fun HudButtonScaleRow(
    layoutConfig: ControlLayoutConfig,
    onUpdateLayout: (ControlLayoutConfig) -> Unit
) {
    HudSliderRow(
        label = "All buttons",
        valueText = "${(layoutConfig.buttonScale * 100).roundToInt()}%",
        value = layoutConfig.buttonScale,
        range = 0.6f..1.35f
    ) { onUpdateLayout(layoutConfig.copy(buttonScale = it)) }
}

private data class HudElementDef(val id: String, val label: String, val icon: ImageVector)

/** Which inspector section is expanded. One at a time keeps the pane a screenful. */
private enum class HudEditorSection { POSITION, SIZE, KEYS }

/**
 * Previous/next control: 30x34 dp inside a 44 dp-tall header row, so the touch target is
 * the row's height rather than the glyph's size.
 */
@Composable
private fun HudNavButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = HudPalette.SlateBlue70066,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .width(32.dp)
            .height(34.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = HudPalette.TextSoft,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Every control on the HUD, in one horizontal strip.
 *
 * This replaces a two-column card grid that was the editor's worst scroll: the inspector
 * is ~310 dp tall in landscape, the grid was five rows of 48 dp cards plus a heading, so
 * half the controls needed a scroll to reach and moving between two of them meant
 * scrolling up and down again. The strip is 34 dp, always on screen, and follows the
 * selection when it changes on the HUD itself (a tap or a drag on a control).
 */
@Composable
private fun HudSelectionStrip(
    elements: List<HudElementDef>,
    selectedId: String,
    onSelect: (String) -> Unit
) {
    val state = rememberLazyListState()
    val index = elements.indexOfFirst { it.id == selectedId }
    LaunchedEffect(index) {
        if (index >= 0) state.animateScrollToItem(index)
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(elements, key = { it.id }) { def ->
            HudSelectChip(
                icon = def.icon,
                label = def.label,
                selected = def.id == selectedId
            ) { onSelect(def.id) }
        }
    }
}

@Composable
private fun HudSelectChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) HudPalette.Sky else HudPalette.SlateBlue70055)
            .border(
                width = 1.dp,
                color = if (selected) HudPalette.SkyLight else HudPalette.Slate800,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color.Black else HudPalette.TextSoft,
            modifier = Modifier.size(15.dp)
        )
        Text(
            // "Cobblemon R key" reads as a key, not as a control name.
            text = label.removeSuffix(" key"),
            color = if (selected) Color.Black else HudPalette.TextSoft,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

/**
 * A collapsible heading that carries the live value on the right.
 *
 * Collapsed sections still answer the question they were opened for — "where is it",
 * "how big is it", "how many keys" — so the pane can be closed down to a few rows
 * without hiding state.
 */
@Composable
private fun HudSectionToggle(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp)
    ) {
        Icon(
            imageVector = if (expanded) {
                Icons.Default.KeyboardArrowDown
            } else {
                Icons.Default.KeyboardArrowRight
            },
            contentDescription = null,
            tint = HudPalette.SkyLight,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            color = HudPalette.SkyLight,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = summary,
            color = HudPalette.TextSoft,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            maxLines = 1
        )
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
    val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - range.start) / span).coerceIn(0f, 1f)
    // The drag lambda outlives recompositions, so it must call the newest
    // callback or it would keep writing a stale layout snapshot while dragged.
    val latestOnChange by rememberUpdatedState(onValueChange)

    fun emitFromX(x: Float, width: Float) {
        if (width <= 0f) return
        val raw = (x / width).coerceIn(0f, 1f)
        var snapped = range.start + span * raw
        if (steps > 0) {
            val stepSize = span / (steps + 1)
            snapped = range.start + Math.round((snapped - range.start) / stepSize) * stepSize
        }
        latestOnChange(snapped.coerceIn(range.start, range.endInclusive))
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        // Drawn by hand so no Material theme colour can leak in: one 34 dp
        // touch strip, a 10 dp track, a mint fill and a white thumb.
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .pointerInput(range, steps) {
                    detectTapGestures { offset -> emitFromX(offset.x, size.width.toFloat()) }
                }
                .pointerInput(range, steps) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        emitFromX(change.position.x, size.width.toFloat())
                    }
                }
        ) {
            val trackHeight = 10.dp.toPx()
            val radius = trackHeight / 2f
            val centerY = size.height / 2f
            drawRoundRect(
                color = Color(0xFF131C29),
                topLeft = Offset(0f, centerY - radius),
                size = Size(size.width, trackHeight),
                cornerRadius = CornerRadius(radius, radius)
            )
            drawRoundRect(
                color = HudPalette.Emerald,
                topLeft = Offset(0f, centerY - radius),
                size = Size((size.width * fraction).coerceAtLeast(trackHeight), trackHeight),
                cornerRadius = CornerRadius(radius, radius)
            )
            val thumbX = (size.width * fraction).coerceIn(0f, size.width)
            drawCircle(
                color = HudPalette.Mint.copy(alpha = 0.22f),
                radius = 13.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = Color.White,
                radius = 8.dp.toPx(),
                center = Offset(thumbX, centerY)
            )
        }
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
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = HudPalette.SlateBlue70066,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(36.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                // A spent Undo/Redo reads as unavailable instead of silently doing
                // nothing when tapped, which is what made the old editor feel dead.
                tint = if (enabled) HudPalette.TextSoft else HudPalette.TextSoft.copy(alpha = 0.32f),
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
            // I-42: a fixed 260 dp panel is most of the screen in landscape on a small
            // phone and a sliver in portrait. A fraction of the available height fits both.
            .fillMaxHeight(0.62f)
            .heightIn(max = 320.dp)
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
