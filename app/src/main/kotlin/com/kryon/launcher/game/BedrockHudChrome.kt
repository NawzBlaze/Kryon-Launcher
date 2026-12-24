package com.kryon.launcher.game

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreHoriz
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
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
 * Full-screen animated loading screen shown while the JVM and Minecraft renderer
 * are booting, replacing the blank black screen until the first frame arrives.
 */
@Composable
fun GameBootOverlay(
    instanceName: String,
    minecraftVersion: String,
    rendererName: String,
    jvmStatus: String,
    bootStage: String = "",
    onShowLogs: () -> Unit,
    onExit: () -> Unit
) {
    var elapsedSec by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000L)
            elapsedSec++
        }
    }
    val estimatedTotalSec = 35
    val remainingSec = (estimatedTotalSec - elapsedSec).coerceAtLeast(0)
    val mins = elapsedSec / 60
    val secs = elapsedSec % 60
    val elapsedFormatted = "%02d:%02d".format(mins, secs)
    val etaLabel = when {
        remainingSec > 0 -> "$elapsedFormatted  ·  ~${remainingSec}s remaining"
        // Past the estimate, be honest instead of claiming "Finalizing" forever —
        // weak CPUs / slow storage routinely need minutes for the first boot.
        else -> "$elapsedFormatted  ·  Still starting — slow device or first launch?"
    }

    val infiniteTransition = rememberInfiniteTransition(label = "bootPulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logoScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        HudPalette.InkTeal,
                        HudPalette.InkBlack,
                        HudPalette.InkVoid
                    )
                )
            )
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.kryon_brand_logo),
                contentDescription = "Kryon",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(72.dp)
                    .scale(pulse)
                    .clip(RoundedCornerShape(20.dp))
                    .border(1.5.dp, HudPalette.Mint66, RoundedCornerShape(20.dp))
            )
            Text(
                text = instanceName.ifBlank { "Minecraft: Java Edition" },
                color = HudPalette.TextPrimary,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Minecraft $minecraftVersion  •  $rendererName",
                color = HudPalette.Slate400,
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                color = HudPalette.Mint,
                trackColor = HudPalette.Slate800,
                modifier = Modifier
                    .width(240.dp)
                    .height(6.dp)
                    .clip(CircleShape)
            )
            Text(
                text = jvmStatus,
                color = HudPalette.TextMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (bootStage.isNotBlank()) {
                Text(
                    text = "⚙ $bootStage",
                    color = HudPalette.Slate500,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = HudPalette.InkSurfaceAlt66,
                shape = CircleShape,
                modifier = Modifier.border(0.8.dp, HudPalette.Sky44, CircleShape)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(HudPalette.Mint)
                    )
                    Text(
                        text = etaLabel,
                        color = HudPalette.Ice,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SmallHudPill("View Logs", bgColor = HudPalette.Slate80066, onClick = onShowLogs)
            SmallHudPill("Cancel", bgColor = HudPalette.Danger66, textColor = HudPalette.RoseTint, onClick = onExit)
        }
    }
}

@Composable
fun BoxScope.BedrockTopBar(
    layoutConfig: ControlLayoutConfig,
    editMode: Boolean,
    showHudMenu: Boolean,
    currentFps: Int,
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
                    text = "$currentFps FPS",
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
                // Live look-sensitivity ±0.1x (the full slider lives in the
                // HUD editor; this is the mid-game kam/jyada control). Same
                // 0.1–5.0 clamp the touch path enforces; rounded to 1 decimal
                // so the stored value never drifts (0.30000000000000004).
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuickGridTile(
                        icon = Icons.Default.Remove,
                        label = "Slower",
                        modifier = Modifier.weight(1f)
                    ) {
                        onAdjustLookSensitivity(InputMath.stepSensitivity(layoutConfig.lookSensitivity, -0.1f))
                    }
                    Text(
                        text = "Look ${"%.1f".format(layoutConfig.lookSensitivity)}x",
                        style = MaterialTheme.typography.labelMedium,
                        color = HudPalette.TextPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    QuickGridTile(
                        icon = Icons.Default.Add,
                        label = "Faster",
                        modifier = Modifier.weight(1f)
                    ) {
                        onAdjustLookSensitivity(InputMath.stepSensitivity(layoutConfig.lookSensitivity, 0.1f))
                    }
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

@Composable
fun BoxScope.BedrockHudEditorPanel(
    layoutConfig: ControlLayoutConfig,
    selectedHudId: String,
    onSelectHudId: (String) -> Unit,
    onUpdateLayout: (ControlLayoutConfig) -> Unit,
    onSaveAndClose: () -> Unit
) {
    val hudLabelMap = remember {
        mapOf(
            "joystick" to "Move Pad",
            "jump" to "Jump",
            "crouch" to "Sneak",
            "attack" to "Attack",
            "use" to "Use",
            "offhand" to "Offhand",
            "sprint" to "Sprint",
            "voice" to "Voice",
            "hotbar" to "Hotbar",
            "topbar" to "Top Bar"
        )
    }
    val selectedSlotCfg = layoutConfig.slotFor(selectedHudId)

    /** Writes a transform of the currently-selected element back into the config. */
    fun updateSelectedSlot(transform: (HudButtonSlot) -> HudButtonSlot) {
        val updated = transform(selectedSlotCfg)
        onUpdateLayout(layoutConfig.copy(buttonSlots = layoutConfig.buttonSlots + (selectedHudId to updated)))
    }

    Surface(
        color = HudPalette.InkPanelAltEB,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 44.dp)
            .fillMaxWidth(0.88f)
            .heightIn(max = 330.dp)
            .border(1.dp, HudPalette.Sky66, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Premium accent strip along the top edge.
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
            Column(
                modifier = Modifier
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                // ── Header: title + layout-level toggles ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            text = "Editing: ${hudLabelMap[selectedHudId] ?: selectedHudId}",
                            color = HudPalette.Sky,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallHudPill(if (layoutConfig.useJoystick) "Joystick" else "D-Pad") {
                            onUpdateLayout(layoutConfig.copy(useJoystick = !layoutConfig.useJoystick))
                        }
                        SmallHudPill(if (layoutConfig.leftHanded) "Lefty: On" else "Lefty") {
                            onUpdateLayout(layoutConfig.copy(leftHanded = !layoutConfig.leftHanded))
                        }
                    }
                }

                // ── Element selector ──
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    hudLabelMap.forEach { (id, label) ->
                        SmallHudPill(
                            label = label,
                            bgColor = if (selectedHudId == id) HudPalette.Sky else HudPalette.SlateBlue70055,
                            textColor = if (selectedHudId == id) Color.Black else HudPalette.TextSoft
                        ) { onSelectHudId(id) }
                    }
                }

                // ── Position & size ──
                HudSectionLabel("POSITION & SIZE")
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Nudge pad: precise 8 px steps for the selected element.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        NudgeButton(Icons.Default.KeyboardArrowUp, "Nudge up") {
                            updateSelectedSlot { it.copy(offsetY = it.offsetY - 8f) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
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
                            text = "Size ${(selectedSlotCfg.scale * 100).roundToInt()}%",
                            color = HudPalette.TextDim,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = selectedSlotCfg.scale.coerceIn(0.5f, 1.6f),
                            onValueChange = { newScale ->
                                updateSelectedSlot { it.copy(scale = newScale.coerceIn(0.5f, 1.6f)) }
                            },
                            valueRange = 0.5f..1.6f
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Opacity ${(selectedSlotCfg.opacity * 100).roundToInt()}%",
                            color = HudPalette.Sky,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = selectedSlotCfg.opacity.coerceIn(0.10f, 1.0f),
                            onValueChange = { newAlpha ->
                                updateSelectedSlot { it.copy(opacity = newAlpha.coerceIn(0.10f, 1.0f)) }
                            },
                            valueRange = 0.10f..1.0f
                        )
                    }
                }
                Row {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "All Buttons ${(layoutConfig.buttonScale * 100).roundToInt()}%",
                            color = HudPalette.TextDim,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = layoutConfig.buttonScale,
                            onValueChange = { onUpdateLayout(layoutConfig.copy(buttonScale = it)) },
                            valueRange = 0.6f..1.35f
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallHudPill("Center element") {
                        updateSelectedSlot { it.copy(offsetX = 0f, offsetY = 0f) }
                    }
                    if (selectedHudId in setOf("crouch", "attack", "use", "offhand", "sprint")) {
                        SmallHudPill(
                            if (selectedSlotCfg.visible) "Hide ${hudLabelMap[selectedHudId]}"
                            else "Show ${hudLabelMap[selectedHudId]}"
                        ) {
                            updateSelectedSlot { it.copy(visible = !it.visible) }
                        }
                    }
                }

                // ── Camera & movement feel ──
                HudSectionLabel("CAMERA & MOVEMENT")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Look ${( "%.1f" ).format(layoutConfig.lookSensitivity)}x",
                            color = HudPalette.TextDim,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = layoutConfig.lookSensitivity,
                            onValueChange = { onUpdateLayout(layoutConfig.copy(lookSensitivity = it)) },
                            valueRange = 0.3f..3.0f
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Joystick Deadzone ${(layoutConfig.joystickDeadzone * 100).roundToInt()}%",
                            color = HudPalette.TextDim,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Slider(
                            value = layoutConfig.joystickDeadzone.coerceIn(0.05f, 0.45f),
                            onValueChange = { value ->
                                onUpdateLayout(layoutConfig.copy(joystickDeadzone = value.coerceIn(0.05f, 0.45f)))
                            },
                            valueRange = 0.05f..0.45f
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallHudPill(if (layoutConfig.invertY) "Invert Y: On" else "Invert Y: Off") {
                        onUpdateLayout(layoutConfig.copy(invertY = !layoutConfig.invertY))
                    }
                    SmallHudPill("Sprint: ${layoutConfig.sprintMode.name.take(6)}") {
                        val next = when (layoutConfig.sprintMode) {
                            ToggleMode.HOLD -> ToggleMode.TOGGLE
                            ToggleMode.TOGGLE -> ToggleMode.DOUBLE_TAP_FORWARD
                            ToggleMode.DOUBLE_TAP_FORWARD -> ToggleMode.HOLD
                        }
                        onUpdateLayout(layoutConfig.copy(sprintMode = next))
                    }
                    SmallHudPill(if (layoutConfig.autoJump) "Auto-Jump: On" else "Auto-Jump: Off") {
                        onUpdateLayout(layoutConfig.copy(autoJump = !layoutConfig.autoJump))
                    }
                    SmallHudPill(if (layoutConfig.snapToGrid) "Snap: On" else "Snap: Off") {
                        onUpdateLayout(layoutConfig.copy(snapToGrid = !layoutConfig.snapToGrid))
                    }
                }

                // ── Overlay widgets & presets ──
                HudSectionLabel("OVERLAY")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallHudPill(if (layoutConfig.showFps) "FPS: On" else "FPS: Off") {
                        onUpdateLayout(layoutConfig.copy(showFps = !layoutConfig.showFps))
                    }
                    SmallHudPill(if (layoutConfig.showButtonLabels) "Labels: On" else "Labels: Off") {
                        onUpdateLayout(layoutConfig.copy(showButtonLabels = !layoutConfig.showButtonLabels))
                    }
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

                // ── Footer: hint + Save ──
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Tip: drag buttons directly to reposition",
                        color = HudPalette.Slate500,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Button(
                        onClick = onSaveAndClose,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HudPalette.Emerald,
                            contentColor = Color.Black
                        ),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 4.dp)
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold)
                    }
                }
            }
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
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = HudPalette.SlateBlue70066,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.size(28.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = HudPalette.TextSoft,
                modifier = Modifier.size(16.dp)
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
