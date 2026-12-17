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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.R
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.model.ToggleMode
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.roundToInt

private const val GLFW_KEY_ESCAPE = 256
private const val GLFW_KEY_ENTER = 257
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
private const val GLFW_KEY_F3 = 292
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
    onShowLogs: () -> Unit,
    onExit: () -> Unit
) {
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
                        Color(0xFF13222E),
                        Color(0xFF0A0E14),
                        Color(0xFF06080C)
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
                    .border(1.5.dp, Color(0x664ADE80), RoundedCornerShape(20.dp))
            )
            Text(
                text = instanceName.ifBlank { "Minecraft: Java Edition" },
                color = Color(0xFFF1F5F9),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Minecraft $minecraftVersion  •  $rendererName",
                color = Color(0xFF94A3B8),
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                color = Color(0xFF4ADE80),
                trackColor = Color(0xFF1E293B),
                modifier = Modifier
                    .width(240.dp)
                    .height(6.dp)
                    .clip(CircleShape)
            )
            Text(
                text = jvmStatus,
                color = Color(0xFFCBD5E1),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SmallHudPill("View Logs", bgColor = Color(0x661E293B), onClick = onShowLogs)
            SmallHudPill("Cancel", bgColor = Color(0x667F1D1D), textColor = Color(0xFFFECACA), onClick = onExit)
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
    Surface(
        color = Color(0x880B0D14),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .offset { IntOffset(topBarSlot.offsetX.roundToInt(), topBarSlot.offsetY.roundToInt()) }
            .padding(top = 6.dp)
            .alpha(topBarSlot.opacity.coerceIn(0.10f, 1.0f))
            .border(
                width = if (editMode) 1.5.dp else 1.dp,
                color = if (editMode) Color(0xFF38BDF8) else Color(0x4494A3B8),
                shape = RoundedCornerShape(14.dp)
            )
            .then(
                if (editMode) {
                    Modifier.pointerInput("dragTopbar") {
                        detectDragGestures { _, dragAmount ->
                            val cur = layoutConfig.slotFor("topbar")
                            val updated = cur.copy(
                                offsetX = cur.offsetX + dragAmount.x,
                                offsetY = cur.offsetY + dragAmount.y
                            )
                            onUpdateLayout(
                                layoutConfig.copy(buttonSlots = layoutConfig.buttonSlots + ("topbar" to updated))
                            )
                        }
                    }
                } else Modifier
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editMode) {
                SmallHudPill(
                    label = "Done",
                    bgColor = Color(0xCC34D399),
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
        Surface(
            color = Color(0x880B0D14),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 10.dp)
        ) {
            Text(
                text = "$currentFps FPS",
                color = Color(0xFF86EFAC),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Clean, minimal 2-column quick menu for the 3-dots button.
 */
@Composable
fun BoxScope.BedrockQuickMenu(
    layoutConfig: ControlLayoutConfig,
    showControls: Boolean,
    showConsole: Boolean,
    hostBridgeLoaded: Boolean,
    onDismiss: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onToggleControls: () -> Unit,
    onToggleMovementStyle: () -> Unit,
    onEnterEditMode: () -> Unit,
    onToggleFps: () -> Unit,
    onToggleConsole: () -> Unit,
    onExitGame: () -> Unit
) {
    Surface(
        color = Color(0xEC0B0F17),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 48.dp)
            .width(276.dp)
            .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                QuickGridTile(
                    icon = Icons.Default.Gamepad,
                    label = if (layoutConfig.useJoystick) "Use D-Pad" else "Use Joystick",
                    modifier = Modifier.weight(1f)
                ) {
                    onToggleMovementStyle()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickGridTile(
                    icon = if (showControls) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    label = if (showControls) "Hide Pad" else "Show Pad",
                    modifier = Modifier.weight(1f)
                ) {
                    onToggleControls()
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
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickGridTile(
                    icon = Icons.Default.Speed,
                    label = if (layoutConfig.showFps) "FPS: On" else "FPS: Off",
                    modifier = Modifier.weight(1f)
                ) {
                    onToggleFps()
                }
                QuickGridTile(
                    icon = Icons.Default.Terminal,
                    label = if (showConsole) "Hide Logs" else "Logs",
                    modifier = Modifier.weight(1f)
                ) {
                    onDismiss()
                    onToggleConsole()
                }
            }
            QuickGridTile(
                icon = Icons.AutoMirrored.Filled.ExitToApp,
                label = "Exit Game",
                tint = Color(0xFFFB7185),
                bgColor = Color(0x337F1D1D),
                modifier = Modifier.fillMaxWidth()
            ) {
                onDismiss()
                onExitGame()
            }
        }
    }
}

@Composable
private fun QuickGridTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = Color(0xFFE2E8F0),
    bgColor: Color = Color(0x551E293B),
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                color = tint,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
            "topbar" to "Top Bar"
        )
    }
    val selectedSlotCfg = layoutConfig.slotFor(selectedHudId)

    Surface(
        color = Color(0xEB0B0D14),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 48.dp)
            .fillMaxWidth(0.72f)
            .heightIn(max = 260.dp)
            .border(1.dp, Color(0x6638BDF8), RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Customize HUD • ${hudLabelMap[selectedHudId] ?: selectedHudId}",
                    color = Color(0xFFF1F5F9),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallHudPill(if (layoutConfig.useJoystick) "Joystick" else "D-Pad") {
                        onUpdateLayout(layoutConfig.copy(useJoystick = !layoutConfig.useJoystick))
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
                    SmallHudPill(if (layoutConfig.leftHanded) "Lefty: On" else "Lefty") {
                        onUpdateLayout(layoutConfig.copy(leftHanded = !layoutConfig.leftHanded))
                    }
                    SmallHudPill("Reset") {
                        onUpdateLayout(ControlLayoutConfig())
                    }
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                hudLabelMap.forEach { (id, label) ->
                    SmallHudPill(
                        label = label,
                        bgColor = if (selectedHudId == id) Color(0xFF38BDF8) else Color(0x5533475F),
                        textColor = if (selectedHudId == id) Color.Black else Color(0xFFE2E8F0)
                    ) { onSelectHudId(id) }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Button Size ${(layoutConfig.buttonScale * 100).roundToInt()}%",
                        color = Color(0xFFA8B3CF),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Slider(
                        value = layoutConfig.buttonScale,
                        onValueChange = { onUpdateLayout(layoutConfig.copy(buttonScale = it)) },
                        valueRange = 0.6f..1.35f
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Look ${( "%.1f" ).format(layoutConfig.lookSensitivity)}x",
                        color = Color(0xFFA8B3CF),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Slider(
                        value = layoutConfig.lookSensitivity,
                        onValueChange = { onUpdateLayout(layoutConfig.copy(lookSensitivity = it)) },
                        valueRange = 0.3f..3.0f
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${hudLabelMap[selectedHudId] ?: "Slot"} Opacity ${(selectedSlotCfg.opacity * 100).roundToInt()}%",
                        color = Color(0xFF38BDF8),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Slider(
                        value = selectedSlotCfg.opacity.coerceIn(0.10f, 1.0f),
                        onValueChange = { newAlpha ->
                            val updated = selectedSlotCfg.copy(opacity = newAlpha.coerceIn(0.10f, 1.0f))
                            onUpdateLayout(
                                layoutConfig.copy(buttonSlots = layoutConfig.buttonSlots + (selectedHudId to updated))
                            )
                        },
                        valueRange = 0.10f..1.0f
                    )
                }
                if (selectedHudId in setOf("crouch", "attack", "use", "offhand", "sprint")) {
                    Box(modifier = Modifier.align(Alignment.CenterVertically)) {
                        SmallHudPill(
                            if (selectedSlotCfg.visible) "Hide ${hudLabelMap[selectedHudId]}"
                            else "Show ${hudLabelMap[selectedHudId]}"
                        ) {
                            val updated = selectedSlotCfg.copy(visible = !selectedSlotCfg.visible)
                            onUpdateLayout(
                                layoutConfig.copy(buttonSlots = layoutConfig.buttonSlots + (selectedHudId to updated))
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                SmallHudPill(if (layoutConfig.showFps) "FPS: On" else "FPS: Off") {
                    onUpdateLayout(layoutConfig.copy(showFps = !layoutConfig.showFps))
                }
                Spacer(Modifier.weight(1f))
                SmallHudPill(
                    label = "Save",
                    bgColor = Color(0xCC34D399),
                    textColor = Color.Black,
                    onClick = onSaveAndClose
                )
            }
        }
    }
}

/**
 * Compact, draggable floating keyboard:
 * - In menus (`!isGrabbed`, e.g. Edit Server Info / Add Server / Search): opens a dedicated,
 *   compact Built-in Mini Keyboard that sends every character, Backspace, Clear All (Ctrl+A+Del),
 *   Tab, and Paste directly to Minecraft without Android IME glitches.
 * - In-world (`isGrabbed`): opens the slim top-left chat bar with the system keyboard.
 */
@Composable
fun BoxScope.GameKeyboardBar(
    chatDraft: String,
    offsetX: Float,
    offsetY: Float,
    isGrabbed: Boolean,
    hostBridgeLoaded: Boolean,
    onDraftChange: (String) -> Unit,
    onDragOffset: (Float, Float) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var showExtraKeys by remember { mutableStateOf(false) }
    var useSystemIme by remember(isGrabbed) { mutableStateOf(isGrabbed) }
    var shiftOn by remember { mutableStateOf(false) }

    LaunchedEffect(useSystemIme) {
        if (useSystemIme) {
            focusRequester.requestFocus()
            keyboardController?.show()
        } else {
            keyboardController?.hide()
        }
    }

    fun tapKey(glfwKey: Int) {
        if (!hostBridgeLoaded) return
        CallbackBridge.sendKeyPress(glfwKey, true)
        CallbackBridge.sendKeyPress(glfwKey, false)
    }

    fun sendCharDirect(ch: Char) {
        if (!hostBridgeLoaded) return
        CallbackBridge.sendChar(ch)
    }

    fun selectAllAndClear() {
        if (!hostBridgeLoaded) return
        CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
        CallbackBridge.sendKeyPress(GLFW_KEY_A, true)
        CallbackBridge.sendKeyPress(GLFW_KEY_A, false)
        CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
        tapKey(GLFW_KEY_BACKSPACE)
        onDraftChange("")
    }

    fun pasteIntoGame() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString()
            ?.replace("\r", "")
            ?.replace("\n", " ")
            .orEmpty()
        if (clip.isEmpty()) return
        if (hostBridgeLoaded) {
            if (!isGrabbed) {
                clip.forEach { ch -> CallbackBridge.sendChar(ch) }
            }
            onDraftChange(chatDraft + clip)
        }
    }

    fun submitInput() {
        if (hostBridgeLoaded && isGrabbed) {
            chatDraft.forEach { ch -> CallbackBridge.sendChar(ch) }
            tapKey(GLFW_KEY_ENTER)
        }
        onDraftChange("")
        keyboardController?.hide()
        onClose()
    }

    if (!isGrabbed && !useSystemIme) {
        // Dedicated Compact Built-in Mini Keyboard for Server Name / Server Address / Menus
        Surface(
            color = Color(0xEC0B0F17),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                .padding(bottom = 8.dp)
                .width(420.dp)
                .border(1.dp, Color(0x7738BDF8), RoundedCornerShape(16.dp))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Header bar: Drag handle + quick actions (Clear All, Paste, Sys IME, Close)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures { _, dragAmount ->
                                onDragOffset(dragAmount.x, dragAmount.y)
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "⠿ Server / Text Keyboard",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    SmallHudPill("Clear All", bgColor = Color(0x667F1D1D), textColor = Color(0xFFFECACA)) {
                        selectAllAndClear()
                    }
                    SmallHudPill("Paste", bgColor = Color(0x661E3A5F)) {
                        pasteIntoGame()
                    }
                    SmallHudPill("Sys", bgColor = Color(0x55334155)) {
                        useSystemIme = true
                    }
                    SmallHudPill("Done", bgColor = Color(0xCC34D399), textColor = Color.Black) {
                        onClose()
                    }
                }

                // Row 1: Numbers & Server Address symbols (. : - _)
                val row1 = if (shiftOn) {
                    listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")", "_", "+", ":")
                } else {
                    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", ".", ":", "-")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    row1.forEach { key ->
                        MiniKeyButton(
                            label = key,
                            modifier = Modifier.weight(1f),
                            onClick = { sendCharDirect(key[0]) }
                        )
                    }
                }

                // Row 2: QWERTYUIOP + Backspace
                val row2 = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    row2.forEach { key ->
                        val ch = if (shiftOn) key.uppercase()[0] else key[0]
                        MiniKeyButton(
                            label = ch.toString(),
                            modifier = Modifier.weight(1f),
                            onClick = { sendCharDirect(ch) }
                        )
                    }
                    MiniKeyButton(
                        label = "⌫",
                        bgColor = Color(0x887F1D1D),
                        modifier = Modifier.weight(1.4f),
                        onClick = { tapKey(GLFW_KEY_BACKSPACE) }
                    )
                }

                // Row 3: ASDFGHJKL + /
                val row3 = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "/")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    row3.forEach { key ->
                        val ch = if (shiftOn && key[0].isLetter()) key.uppercase()[0] else key[0]
                        MiniKeyButton(
                            label = ch.toString(),
                            modifier = Modifier.weight(1f),
                            onClick = { sendCharDirect(ch) }
                        )
                    }
                }

                // Row 4: Shift + ZXCVBNM + _ + Tab
                val row4 = listOf("z", "x", "c", "v", "b", "n", "m", "_")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    MiniKeyButton(
                        label = if (shiftOn) "⇧ ON" else "⇧",
                        bgColor = if (shiftOn) Color(0xCC38BDF8) else Color(0x66334155),
                        textColor = if (shiftOn) Color.Black else Color(0xFFF1F5F9),
                        modifier = Modifier.weight(1.4f),
                        onClick = { shiftOn = !shiftOn }
                    )
                    row4.forEach { key ->
                        val ch = if (shiftOn && key[0].isLetter()) key.uppercase()[0] else key[0]
                        MiniKeyButton(
                            label = ch.toString(),
                            modifier = Modifier.weight(1f),
                            onClick = { sendCharDirect(ch) }
                        )
                    }
                    MiniKeyButton(
                        label = "Tab",
                        bgColor = Color(0x661E3A5F),
                        modifier = Modifier.weight(1.3f),
                        onClick = { tapKey(GLFW_KEY_TAB) }
                    )
                }

                // Row 5: Esc + Left/Right + Space + Enter
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    MiniKeyButton(
                        label = "Esc",
                        bgColor = Color(0x66334155),
                        modifier = Modifier.weight(1.2f),
                        onClick = {
                            tapKey(GLFW_KEY_ESCAPE)
                            onClose()
                        }
                    )
                    MiniKeyButton(
                        label = "←",
                        bgColor = Color(0x66334155),
                        modifier = Modifier.weight(1f),
                        onClick = { tapKey(GLFW_KEY_LEFT) }
                    )
                    MiniKeyButton(
                        label = "Space",
                        modifier = Modifier.weight(3.5f),
                        onClick = { sendCharDirect(' ') }
                    )
                    MiniKeyButton(
                        label = "→",
                        bgColor = Color(0x66334155),
                        modifier = Modifier.weight(1f),
                        onClick = { tapKey(GLFW_KEY_RIGHT) }
                    )
                    MiniKeyButton(
                        label = "Enter",
                        bgColor = Color(0xCC34D399),
                        textColor = Color.Black,
                        modifier = Modifier.weight(1.6f),
                        onClick = {
                            tapKey(GLFW_KEY_ENTER)
                            onClose()
                        }
                    )
                }
            }
        }
        return
    }

    Surface(
        color = Color(0xF00B0F17),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .padding(top = 6.dp, start = 8.dp)
            .fillMaxWidth(0.42f)
            .border(1.dp, Color(0x7738BDF8), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Drag handle
                Text(
                    text = "⠿",
                    color = Color(0xFF94A3B8),
                    fontSize = 16.sp,
                    modifier = Modifier
                        .pointerInput(Unit) {
                            detectDragGestures { _, dragAmount ->
                                onDragOffset(dragAmount.x, dragAmount.y)
                            }
                        }
                        .padding(horizontal = 2.dp)
                )

                // Slim BasicTextField
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF161E2B))
                        .border(1.dp, Color(0x4494A3B8), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp)
                ) {
                    if (chatDraft.isEmpty()) {
                        Text(
                            text = if (isGrabbed) "Chat /command..." else "Type here...",
                            color = Color(0xFF64748B),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = chatDraft,
                        onValueChange = { newText ->
                            if (!isGrabbed && hostBridgeLoaded) {
                                var prefix = 0
                                val minLen = minOf(chatDraft.length, newText.length)
                                while (prefix < minLen && chatDraft[prefix] == newText[prefix]) prefix++
                                var suffix = 0
                                val maxSuffix = minLen - prefix
                                while (suffix < maxSuffix &&
                                    chatDraft[chatDraft.length - 1 - suffix] == newText[newText.length - 1 - suffix]
                                ) suffix++
                                repeat(chatDraft.length - prefix - suffix) {
                                    tapKey(GLFW_KEY_BACKSPACE)
                                }
                                for (i in prefix until newText.length - suffix) {
                                    CallbackBridge.sendChar(newText[i])
                                }
                            }
                            onDraftChange(newText)
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = Color(0xFFF1F5F9), fontSize = 13.sp),
                        cursorBrush = SolidColor(Color(0xFF38BDF8)),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitInput() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }

                // Paste icon button
                CompactBarIconBtn(Icons.Default.ContentPaste, "Paste") { pasteIntoGame() }
                // Send (in-game chat) or Done
                CompactBarIconBtn(
                    icon = if (isGrabbed) Icons.AutoMirrored.Filled.Send else Icons.Default.Check,
                    contentDescription = if (isGrabbed) "Send" else "Done",
                    bgColor = Color(0xCC34D399),
                    tint = Color.Black
                ) { submitInput() }
                // Switch back to Mini keyboard in menus
                if (!isGrabbed) {
                    SmallHudPill("Mini") { useSystemIme = false }
                }
                // More keys toggle
                CompactBarIconBtn(Icons.Default.MoreHoriz, "More Keys") {
                    showExtraKeys = !showExtraKeys
                }
                // Close
                CompactBarIconBtn(Icons.Default.Close, "Close") {
                    keyboardController?.hide()
                    onClose()
                }
            }

            if (showExtraKeys) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SmallHudPill("Enter") {
                        tapKey(GLFW_KEY_ENTER)
                        onDraftChange("")
                        keyboardController?.hide()
                        onClose()
                    }
                    SmallHudPill("Esc") {
                        tapKey(GLFW_KEY_ESCAPE)
                        onDraftChange("")
                        keyboardController?.hide()
                        onClose()
                    }
                    SmallHudPill("Tab") {
                        tapKey(GLFW_KEY_TAB)
                        onDraftChange("")
                    }
                    SmallHudPill("Ctrl+V") {
                        if (hostBridgeLoaded) {
                            CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
                            CallbackBridge.sendKeyPress(GLFW_KEY_V, true)
                            CallbackBridge.sendKeyPress(GLFW_KEY_V, false)
                            CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                        }
                    }
                    SmallHudPill("↑") { tapKey(GLFW_KEY_UP) }
                    SmallHudPill("↓") { tapKey(GLFW_KEY_DOWN) }
                    SmallHudPill("F3") { tapKey(GLFW_KEY_F3) }
                    SmallHudPill("F1") { tapKey(GLFW_KEY_F1) }
                    SmallHudPill("Clear") { selectAllAndClear() }
                }
            }
        }
    }
}

@Composable
private fun MiniKeyButton(
    label: String,
    modifier: Modifier = Modifier,
    bgColor: Color = Color(0xAA1E293B),
    textColor: Color = Color(0xFFF1F5F9),
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .border(0.5.dp, Color(0x4494A3B8), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactBarIconBtn(
    icon: ImageVector,
    contentDescription: String,
    bgColor: Color = Color(0x66334155),
    tint: Color = Color(0xFFF1F5F9),
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(16.dp))
    }
}

@Composable
fun BoxScope.ConsoleLogsDrawer(
    consoleLines: List<String>,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    Surface(
        color = Color(0xF20B0D14),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .align(Alignment.Center)
            .fillMaxWidth(0.88f)
            .height(260.dp)
            .border(1.dp, Color(0x66B794F6), RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF151926))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Console Logs (${consoleLines.size})",
                    color = Color(0xFFF1F5F9),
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
                        color = Color(0xCCFB7185),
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
                            color = Color(0xFFA8B3CF),
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                } else {
                    items(consoleLines) { line ->
                        Text(
                            text = line,
                            color = Color(0xFFF1F5F9),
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
            .background(Color(0x44334155))
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color(0xFFF1F5F9),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SmallHudPill(
    label: String,
    bgColor: Color = Color(0x7733475F),
    textColor: Color = Color(0xFFF1F5F9),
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
