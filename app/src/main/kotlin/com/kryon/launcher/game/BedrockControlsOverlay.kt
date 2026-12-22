package com.kryon.launcher.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ControlCamera
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.model.ToggleMode
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val GLFW_KEY_1 = 49
private const val GLFW_KEY_E = 69
private const val GLFW_KEY_Q = 81
private const val GLFW_KEY_W = 87
private const val GLFW_KEY_A = 65
private const val GLFW_KEY_S = 83
private const val GLFW_KEY_D = 68
private const val GLFW_KEY_F = 70
private const val GLFW_KEY_SPACE = 32
private const val GLFW_KEY_LEFT_SHIFT = 340
private const val GLFW_KEY_LEFT_CONTROL = 341
private const val GLFW_MOUSE_LEFT = 0
private const val GLFW_MOUSE_RIGHT = 1

/**
 * Computes Minecraft Java Edition's exact GUI scale factor for [gameW] x [gameH],
 * matching Minecraft's Window.calculateScale(guiScale, forceUnicode=false).
 */
private fun computeMinecraftGuiScale(gameW: Int, gameH: Int, configuredScale: Int): Int {
    var scale = 1
    val target = if (configuredScale <= 0) Int.MAX_VALUE else configuredScale
    while (scale < target &&
        gameW / (scale + 1) >= 320 &&
        gameH / (scale + 1) >= 240
    ) {
        scale++
    }
    return scale.coerceAtLeast(1)
}

@Composable
fun BedrockControlsOverlay(
    layoutConfig: ControlLayoutConfig,
    editMode: Boolean,
    selectedHudId: String,
    hostBridgeLoaded: Boolean,
    heldGlfwKeys: MutableSet<Int>,
    sneakLocked: Boolean,
    sprintLocked: Boolean,
    selectedHotbarSlot: Int,
    configuredGuiScale: Int = 0,
    hasVoiceMod: Boolean = false,
    /** PVP Mode: attack/place arm the smart-aim engine instead of holding raw buttons. */
    pvpMode: Boolean = false,
    onSelectHudId: (String) -> Unit,
    onUpdateLayout: (ControlLayoutConfig) -> Unit,
    onSneakLockChanged: (Boolean) -> Unit,
    onSprintLockChanged: (Boolean) -> Unit,
    onSelectedSlotChanged: (Int) -> Unit
) {
    val stickAlignment = if (layoutConfig.leftHanded) Alignment.BottomEnd else Alignment.BottomStart
    val actionsAlignment = if (layoutConfig.leftHanded) Alignment.BottomStart else Alignment.BottomEnd
    val mirrorSign = if (layoutConfig.leftHanded) 1f else -1f
    val btnSize = (54 * layoutConfig.buttonScale).dp
    val secondaryBtnSize = (44 * layoutConfig.buttonScale).dp

    // pointerInput gesture coroutines do NOT restart when the composable
    // recomposes: a drag handler reading the layoutConfig parameter would keep
    // using the value captured when the gesture started, so every onDrag event
    // added its delta to the same stale base and the control snapped back to
    // (near) its original spot — the "HUD positions never change" bug.
    // rememberUpdatedState keeps the live values flowing in; this is the same
    // pattern already used for currentSneakLocked/currentLocked below.
    val currentLayoutConfig by rememberUpdatedState(layoutConfig)
    val currentOnUpdateLayout by rememberUpdatedState(onUpdateLayout)
    val currentSelectedHotbarSlot by rememberUpdatedState(selectedHotbarSlot)

    fun hudDragModifier(id: String): Modifier = if (editMode) {
        Modifier
            .border(
                width = if (selectedHudId == id) 2.dp else 1.dp,
                color = if (selectedHudId == id) Color(0xFF38BDF8) else Color(0x6694A3B8),
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput("drag_$id") {
                detectDragGestures(
                    onDragStart = { onSelectHudId(id) },
                    onDrag = { _, dragAmount ->
                        val cur = currentLayoutConfig.slotFor(id)
                        var nextX = cur.offsetX + dragAmount.x
                        var nextY = cur.offsetY + dragAmount.y
                        if (currentLayoutConfig.snapToGrid) {
                            //8 px grid: positions snap to absolute multiples so
                            // elements line up with each other while dragging.
                            nextX = (nextX / 8f).roundToInt() * 8f
                            nextY = (nextY / 8f).roundToInt() * 8f
                        }
                        val updated = cur.copy(offsetX = nextX, offsetY = nextY)
                        currentOnUpdateLayout(
                            currentLayoutConfig.copy(
                                buttonSlots = currentLayoutConfig.buttonSlots + (id to updated)
                            )
                        )
                    }
                )
            }
            .clickable { onSelectHudId(id) }
    } else Modifier

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val overlayWidthDp = maxWidth
        val overlayHeightDp = maxHeight
        val density = LocalDensity.current

        // 1. Left-hand Movement: Smooth Joystick or Bedrock Classic D-Pad
        val joySlot = layoutConfig.slotFor("joystick")
        Box(
            modifier = Modifier
                .align(stickAlignment)
                .offset {
                    IntOffset(
                        (joySlot.offsetX + layoutConfig.joystickOffsetX).roundToInt(),
                        (joySlot.offsetY + layoutConfig.joystickOffsetY).roundToInt()
                    )
                }
                .padding(16.dp)
                .alpha(joySlot.opacity.coerceIn(0.10f, 1.0f))
                .then(hudDragModifier("joystick"))
        ) {
            if (layoutConfig.useJoystick) {
                BedrockJoystickPad(
                    size = (112 * layoutConfig.buttonScale * joySlot.scale).dp,
                    editMode = editMode,
                    hostBridgeLoaded = hostBridgeLoaded,
                    heldGlfwKeys = heldGlfwKeys,
                    deadzone = layoutConfig.joystickDeadzone,
                    sprintMode = layoutConfig.sprintMode
                )
            } else {
                BedrockDPad(
                    tileSize = (46 * layoutConfig.buttonScale * joySlot.scale).dp,
                    editMode = editMode,
                    hostBridgeLoaded = hostBridgeLoaded,
                    heldGlfwKeys = heldGlfwKeys,
                    sneakLocked = sneakLocked,
                    onSneakLockChanged = onSneakLockChanged
                )
            }
        }

        // 2. Pixel-accurate Native Hotbar Touch Strip + Bedrock Inventory ("...") button right beside it
        val gameW = runCatching { CallbackBridge.windowWidth }.getOrDefault(1280).coerceAtLeast(320)
        val gameH = runCatching { CallbackBridge.windowHeight }.getOrDefault(720).coerceAtLeast(240)
        val guiScale = computeMinecraftGuiScale(gameW, gameH, configuredGuiScale)
        val hotbarFraction = ((182f * guiScale) / gameW.toFloat()).coerceIn(0.22f, 0.72f)
        val hotbarWidthDp = overlayWidthDp * hotbarFraction
        val hotbarHeightDp = (overlayHeightDp * ((24f * guiScale) / gameH.toFloat())).coerceIn(36.dp, 60.dp)
        val haptic = LocalHapticFeedback.current

        if (hostBridgeLoaded) {
            // Hotbar stays visible (and draggable) in edit mode so it can be repositioned
            // like every other HUD element; its slot offsets stack on top of the default
            // dead-center alignment offset.
            val hotbarSlot = layoutConfig.slotFor("hotbar")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
                    // Offset right by half of (button + spacing) so the hotbar strip stays dead-center!
                    .offset(x = (hotbarHeightDp + 6.dp) / 2f)
                    .offset {
                        IntOffset(hotbarSlot.offsetX.roundToInt(), hotbarSlot.offsetY.roundToInt())
                    }
                    .alpha(hotbarSlot.opacity.coerceIn(0.10f, 1.0f))
                    .then(if (editMode) hudDragModifier("hotbar") else Modifier)
            ) {
                Box(
                    modifier = Modifier
                        .width(hotbarWidthDp)
                        .height(hotbarHeightDp)
                        .pointerInput("nativeHotbarTouch", hotbarWidthDp, editMode) {
                            if (editMode) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val stripWidth = size.width.toFloat().coerceAtLeast(1f)
                                val downTime = System.currentTimeMillis()
                                var totalDragX = 0f
                                var lastX = down.position.x
                                var didSwipe = false
                                var didDrop = false
                                val stepPx = stripWidth / 9f
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!didSwipe && !didDrop && System.currentTimeMillis() - downTime >= 450L) {
                                        // Long-press on a hotbar slot selects it and drops 1 item (Q), Bedrock-style
                                        didDrop = true
                                        val slot = ((down.position.x / stripWidth) * 9f).toInt().coerceIn(0, 8)
                                        onSelectedSlotChanged(slot)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, true)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, false)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_Q, true)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_Q, false)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    if (!change.pressed) {
                                        if (!didSwipe && !didDrop) {
                                            val slot = ((down.position.x / stripWidth) * 9f)
                                                .toInt()
                                                .coerceIn(0, 8)
                                            onSelectedSlotChanged(slot)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, false)
                                        }
                                        break
                                    }
                                    val dx = change.position.x - lastX
                                    lastX = change.position.x
                                    totalDragX += dx
                                    if (abs(totalDragX) >= stepPx * 0.7f) {
                                        didSwipe = true
                                        while (totalDragX >= stepPx) {
                                            totalDragX -= stepPx
                                            val next = (currentSelectedHotbarSlot + 1) % 9
                                            onSelectedSlotChanged(next)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_1 + next, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_1 + next, false)
                                        }
                                        while (totalDragX <= -stepPx) {
                                            totalDragX += stepPx
                                            val next = (currentSelectedHotbarSlot + 8) % 9
                                            onSelectedSlotChanged(next)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_1 + next, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_1 + next, false)
                                        }
                                    }
                                    change.consume()
                                }
                            }
                        }
                )

                // Real Bedrock-style Inventory ("...") button docked right next to the hotbar
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(hotbarHeightDp * 0.88f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x88121722))
                        .border(1.dp, Color(0x88CBD5E1), RoundedCornerShape(8.dp))
                        .semantics {
                            contentDescription = "Open Inventory"
                            role = Role.Button
                        }
                        .clickable(enabled = !editMode) {
                            CallbackBridge.sendKeyPress(GLFW_KEY_E, true)
                            CallbackBridge.sendKeyPress(GLFW_KEY_E, false)
                        }
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreHoriz,
                        contentDescription = null,
                        tint = Color(0xFFF1F5F9),
                        modifier = Modifier.size(hotbarHeightDp * 0.55f)
                    )
                }
            }
        }

        // 3. Right-hand Bedrock Action Cluster
        val densityPx = density.density
        fun defaultOffset(dxDp: Float, dyDp: Float): Pair<Float, Float> =
            (dxDp * mirrorSign * densityPx) to (dyDp * densityPx)

        // Jump (always visible)
        val jumpSlot = layoutConfig.slotFor("jump")
        val (jDefX, jDefY) = defaultOffset(18f, -24f)
        Box(
            modifier = Modifier
                .align(actionsAlignment)
                .offset {
                    IntOffset(
                        (jDefX + jumpSlot.offsetX).roundToInt(),
                        (jDefY + jumpSlot.offsetY).roundToInt()
                    )
                }
                .alpha(jumpSlot.opacity.coerceIn(0.10f, 1.0f))
                .then(hudDragModifier("jump"))
        ) {
            BedrockHoldAction(
                icon = Icons.Default.ArrowUpward,
                label = "Jump",
                size = btnSize * jumpSlot.scale,
                enabled = !editMode,
                onPress = {
                    if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_SPACE, true)
                    heldGlfwKeys.add(GLFW_KEY_SPACE)
                },
                onRelease = {
                    if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_SPACE, false)
                    heldGlfwKeys.remove(GLFW_KEY_SPACE)
                }
            )
        }

        // Crouch / Sneak (beside Jump when using Joystick; D-Pad already has center Sneak)
        val crouchSlot = layoutConfig.slotFor("crouch")
        if (editMode || (layoutConfig.useJoystick && crouchSlot.visible)) {
            val (cDefX, cDefY) = defaultOffset(82f, -24f)
            Box(
                modifier = Modifier
                    .align(actionsAlignment)
                    .offset {
                        IntOffset(
                            (cDefX + crouchSlot.offsetX).roundToInt(),
                            (cDefY + crouchSlot.offsetY).roundToInt()
                        )
                    }
                    .alpha(crouchSlot.opacity.coerceIn(0.10f, 1.0f))
                    .then(hudDragModifier("crouch"))
            ) {
                BedrockCrouchAction(
                    size = secondaryBtnSize * crouchSlot.scale,
                    enabled = !editMode,
                    locked = sneakLocked,
                    onStartHold = {
                        if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, true)
                        heldGlfwKeys.add(GLFW_KEY_LEFT_SHIFT)
                    },
                    onEndHold = {
                        if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, false)
                        heldGlfwKeys.remove(GLFW_KEY_LEFT_SHIFT)
                    },
                    onLockChanged = { isLocked ->
                        onSneakLockChanged(isLocked)
                        if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, isLocked)
                        if (isLocked) heldGlfwKeys.add(GLFW_KEY_LEFT_SHIFT)
                        else heldGlfwKeys.remove(GLFW_KEY_LEFT_SHIFT)
                    }
                )
            }
        }

        // Attack / Mine
        val attackSlot = layoutConfig.slotFor("attack")
        if (editMode || attackSlot.visible) {
            val (aDefX, aDefY) = defaultOffset(18f, -88f)
            Box(
                modifier = Modifier
                    .align(actionsAlignment)
                    .offset {
                        IntOffset(
                            (aDefX + attackSlot.offsetX).roundToInt(),
                            (aDefY + attackSlot.offsetY).roundToInt()
                        )
                    }
                    .alpha(attackSlot.opacity.coerceIn(0.10f, 1.0f))
                    .then(hudDragModifier("attack"))
            ) {
                BedrockHoldAction(
                    icon = Icons.Default.SportsEsports,
                    label = "Attack / Mine",
                    size = btnSize * attackSlot.scale,
                    enabled = !editMode,
                    onPress = {
                        if (hostBridgeLoaded) {
                            if (pvpMode) PvpHudState.pvpPressAttack()
                            else PvpHudState.mouseButton(GLFW_MOUSE_LEFT, true)
                        }
                    },
                    onRelease = {
                        if (hostBridgeLoaded) {
                            if (pvpMode) PvpHudState.pvpReleaseAttack()
                            else PvpHudState.mouseButton(GLFW_MOUSE_LEFT, false)
                        }
                    }
                )
            }
        }

        // Use / Place
        val useSlot = layoutConfig.slotFor("use")
        if (editMode || useSlot.visible) {
            val (uDefX, uDefY) = defaultOffset(82f, -88f)
            Box(
                modifier = Modifier
                    .align(actionsAlignment)
                    .offset {
                        IntOffset(
                            (uDefX + useSlot.offsetX).roundToInt(),
                            (uDefY + useSlot.offsetY).roundToInt()
                        )
                    }
                    .alpha(useSlot.opacity.coerceIn(0.10f, 1.0f))
                    .then(hudDragModifier("use"))
            ) {
                BedrockHoldAction(
                    icon = Icons.Default.ControlCamera,
                    label = "Use / Place",
                    size = secondaryBtnSize * useSlot.scale,
                    enabled = !editMode,
                    onPress = {
                        if (hostBridgeLoaded) {
                            if (pvpMode) PvpHudState.pvpPressUse()
                            else PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, true)
                        }
                    },
                    onRelease = {
                        if (hostBridgeLoaded) {
                            if (pvpMode) PvpHudState.pvpReleaseUse()
                            else PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, false)
                        }
                    }
                )
            }
        }

        // Optional Offhand (F) — hidden by default
        val offhandSlot = layoutConfig.slotFor("offhand")
        if (editMode || offhandSlot.visible) {
            val (oDefX, oDefY) = defaultOffset(22f, -150f)
            Box(
                modifier = Modifier
                    .align(actionsAlignment)
                    .offset {
                        IntOffset(
                            (oDefX + offhandSlot.offsetX).roundToInt(),
                            (oDefY + offhandSlot.offsetY).roundToInt()
                        )
                    }
                    .alpha(offhandSlot.opacity.coerceIn(0.10f, 1.0f))
                    .then(hudDragModifier("offhand"))
            ) {
                BedrockSquareAction(
                    icon = Icons.Default.SwapHoriz,
                    label = "Offhand (F)",
                    size = secondaryBtnSize * offhandSlot.scale,
                    active = false,
                    enabled = !editMode,
                    onTapToggle = {
                        if (hostBridgeLoaded) {
                            CallbackBridge.sendKeyPress(GLFW_KEY_F, true)
                            CallbackBridge.sendKeyPress(GLFW_KEY_F, false)
                        }
                    }
                )
            }
        }

        // Optional Sprint
        if (layoutConfig.sprintMode != ToggleMode.DOUBLE_TAP_FORWARD) {
            val sprintSlot = layoutConfig.slotFor("sprint")
            if (editMode || sprintSlot.visible) {
                val (sDefX, sDefY) = defaultOffset(78f, -150f)
                Box(
                    modifier = Modifier
                        .align(actionsAlignment)
                        .offset {
                            IntOffset(
                                (sDefX + sprintSlot.offsetX).roundToInt(),
                                (sDefY + sprintSlot.offsetY).roundToInt()
                            )
                        }
                        .alpha(sprintSlot.opacity.coerceIn(0.10f, 1.0f))
                        .then(hudDragModifier("sprint"))
                ) {
                    when (layoutConfig.sprintMode) {
                        ToggleMode.HOLD -> BedrockHoldAction(
                            icon = Icons.Default.DoubleArrow,
                            label = "Sprint",
                            size = secondaryBtnSize * sprintSlot.scale,
                            enabled = !editMode,
                            onPress = {
                                onSprintLockChanged(true)
                                if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
                                heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL)
                            },
                            onRelease = {
                                onSprintLockChanged(false)
                                if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                                heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                            }
                        )
                        ToggleMode.TOGGLE, ToggleMode.DOUBLE_TAP_FORWARD -> BedrockSquareAction(
                            icon = Icons.Default.DoubleArrow,
                            label = "Sprint",
                            size = secondaryBtnSize * sprintSlot.scale,
                            active = sprintLocked,
                            enabled = !editMode,
                            onTapToggle = {
                                val next = !sprintLocked
                                onSprintLockChanged(next)
                                if (hostBridgeLoaded) {
                                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, next)
                                }
                                if (next) heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL)
                                else heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                            }
                        )
                    }
                }
            }
        }

        // Optional Custom Key: ONLY shown when a voice-chat mod is actually installed on this instance
        if (hasVoiceMod) {
            val voiceSlot = layoutConfig.slotFor("voice")
            if (editMode || voiceSlot.visible) {
                val (vDefX, vDefY) = defaultOffset(132f, -150f)
                Box(
                    modifier = Modifier
                        .align(actionsAlignment)
                        .offset {
                            IntOffset(
                                (vDefX + voiceSlot.offsetX).roundToInt(),
                                (vDefY + voiceSlot.offsetY).roundToInt()
                            )
                        }
                        .alpha(voiceSlot.opacity.coerceIn(0.10f, 1.0f))
                        .then(hudDragModifier("voice"))
                ) {
                    BedrockSquareAction(
                        icon = Icons.Default.Mic,
                        label = "Voice Key",
                        size = secondaryBtnSize * voiceSlot.scale,
                        active = false,
                        enabled = !editMode,
                        onTapToggle = {
                            if (hostBridgeLoaded) {
                                CallbackBridge.sendKeyPress(layoutConfig.customKeyCode, true)
                                CallbackBridge.sendKeyPress(layoutConfig.customKeyCode, false)
                            }
                        }
                    )
                }
            }
        }
    }
}

/**
 * Classic Minecraft: Bedrock Edition 3x3 D-pad with 0ms-lag touch response,
 * diagonal corner support (W+A, W+D, S+A, S+D), and center Sneak toggle.
 */
@Composable
private fun BedrockDPad(
    tileSize: Dp,
    editMode: Boolean,
    hostBridgeLoaded: Boolean,
    heldGlfwKeys: MutableSet<Int>,
    sneakLocked: Boolean,
    onSneakLockChanged: (Boolean) -> Unit
) {
    val totalSize = tileSize * 3
    val tileSizePx = with(LocalDensity.current) { tileSize.toPx() }
    var activeMask by remember { mutableIntStateOf(0) }
    val currentSneakLocked by rememberUpdatedState(sneakLocked)

    fun applyMask(newMask: Int) {
        if (newMask == activeMask) return
        val diff = newMask xor activeMask
        if (hostBridgeLoaded) {
            if ((diff and 1) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_W, (newMask and 1) != 0)
                if ((newMask and 1) != 0) heldGlfwKeys.add(GLFW_KEY_W) else heldGlfwKeys.remove(GLFW_KEY_W)
            }
            if ((diff and 2) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_A, (newMask and 2) != 0)
                if ((newMask and 2) != 0) heldGlfwKeys.add(GLFW_KEY_A) else heldGlfwKeys.remove(GLFW_KEY_A)
            }
            if ((diff and 4) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_S, (newMask and 4) != 0)
                if ((newMask and 4) != 0) heldGlfwKeys.add(GLFW_KEY_S) else heldGlfwKeys.remove(GLFW_KEY_S)
            }
            if ((diff and 8) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_D, (newMask and 8) != 0)
                if ((newMask and 8) != 0) heldGlfwKeys.add(GLFW_KEY_D) else heldGlfwKeys.remove(GLFW_KEY_D)
            }
        }
        activeMask = newMask
    }

    DisposableEffect(Unit) {
        onDispose { applyMask(0) }
    }

    fun maskForPos(pos: Offset): Int {
        val col = (pos.x / tileSizePx).toInt().coerceIn(0, 2)
        val row = (pos.y / tileSizePx).toInt().coerceIn(0, 2)
        if (col == 1 && row == 1) return 0
        var mask = 0
        if (row == 0) mask = mask or 1
        if (col == 0) mask = mask or 2
        if (row == 2) mask = mask or 4
        if (col == 2) mask = mask or 8
        return mask
    }

    Box(
        modifier = Modifier
            .size(totalSize)
            .then(
                if (!editMode) {
                    Modifier.pointerInput("bedrockDpad") {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startCol = (down.position.x / tileSizePx).toInt().coerceIn(0, 2)
                            val startRow = (down.position.y / tileSizePx).toInt().coerceIn(0, 2)
                            if (startCol == 1 && startRow == 1) {
                                waitForUpOrCancellation()
                                val next = !currentSneakLocked
                                onSneakLockChanged(next)
                                if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, next)
                                if (next) heldGlfwKeys.add(GLFW_KEY_LEFT_SHIFT)
                                else heldGlfwKeys.remove(GLFW_KEY_LEFT_SHIFT)
                            } else {
                                applyMask(maskForPos(down.position))
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        applyMask(maskForPos(change.position))
                                        change.consume()
                                    }
                                } finally {
                                    applyMask(0)
                                }
                            }
                        }
                    }
                } else Modifier
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f)) {
                DPadCornerTile(tileSize, (activeMask and 3) == 3)
                DPadTile(tileSize, Icons.Default.KeyboardArrowUp, "Forward", (activeMask and 1) != 0)
                DPadCornerTile(tileSize, (activeMask and 9) == 9)
            }
            Row(modifier = Modifier.weight(1f)) {
                DPadTile(tileSize, Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Left", (activeMask and 2) != 0)
                DPadTile(tileSize, Icons.Default.ArrowDownward, "Sneak", sneakLocked, isAccent = true)
                DPadTile(tileSize, Icons.AutoMirrored.Filled.KeyboardArrowRight, "Right", (activeMask and 8) != 0)
            }
            Row(modifier = Modifier.weight(1f)) {
                DPadCornerTile(tileSize, (activeMask and 6) == 6)
                DPadTile(tileSize, Icons.Default.KeyboardArrowDown, "Back", (activeMask and 4) != 0)
                DPadCornerTile(tileSize, (activeMask and 12) == 12)
            }
        }
    }
}

@Composable
private fun DPadCornerTile(size: Dp, active: Boolean) {
    Box(
        modifier = Modifier
            .size(size)
            .padding(3.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) Color(0x7738BDF8) else Color(0x22121722))
    )
}

@Composable
private fun DPadTile(
    size: Dp,
    icon: ImageVector,
    label: String,
    active: Boolean,
    isAccent: Boolean = false
) {
    val bg = when {
        active && isAccent -> Color(0xBB34D399)
        active -> Color(0xAA38BDF8)
        else -> Color(0x66121722)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .padding(1.5.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, Color(0x66CBD5E1), RoundedCornerShape(8.dp))
            .semantics { contentDescription = label }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) Color.Black else Color(0xFFE2E8F0),
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

/**
 * Smooth Joystick with Bedrock/Mobile Sprint-Lock:
 * Pushing forward past 88% into the top rim and holding for 380ms locks Sprint ON
 * (indicated by a green lock ring) until the stick is released back to center.
 */
@Composable
private fun BedrockJoystickPad(
    size: Dp,
    editMode: Boolean,
    hostBridgeLoaded: Boolean,
    heldGlfwKeys: MutableSet<Int>,
    deadzone: Float = 0.25f,
    sprintMode: ToggleMode = ToggleMode.TOGGLE
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { (size / 2).toPx() }
    val knobSize = size * 0.42f
    val knobRadiusPx = with(density) { (knobSize / 2).toPx() }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var activeMask by remember { mutableIntStateOf(0) }
    var lastForwardTimeMs by remember { mutableStateOf(0L) }
    var sprintFromDoubleTap by remember { mutableStateOf(false) }
    var rimHoldStartMs by remember { mutableStateOf(0L) }
    var sprintLockedByRim by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    fun applyMask(newMask: Int) {
        if (newMask == activeMask) return
        val diff = newMask xor activeMask
        if (hostBridgeLoaded) {
            if ((diff and 1) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_W, (newMask and 1) != 0)
                if ((newMask and 1) != 0) heldGlfwKeys.add(GLFW_KEY_W) else heldGlfwKeys.remove(GLFW_KEY_W)
            }
            if ((diff and 2) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_A, (newMask and 2) != 0)
                if ((newMask and 2) != 0) heldGlfwKeys.add(GLFW_KEY_A) else heldGlfwKeys.remove(GLFW_KEY_A)
            }
            if ((diff and 4) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_S, (newMask and 4) != 0)
                if ((newMask and 4) != 0) heldGlfwKeys.add(GLFW_KEY_S) else heldGlfwKeys.remove(GLFW_KEY_S)
            }
            if ((diff and 8) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_D, (newMask and 8) != 0)
                if ((newMask and 8) != 0) heldGlfwKeys.add(GLFW_KEY_D) else heldGlfwKeys.remove(GLFW_KEY_D)
            }
            if ((diff and 16) != 0) {
                CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, (newMask and 16) != 0)
                if ((newMask and 16) != 0) heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL) else heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
            }
        }
        activeMask = newMask
    }

    DisposableEffect(Unit) {
        onDispose { applyMask(0) }
    }

    fun updateFromPos(pos: Offset) {
        val center = Offset(radiusPx, radiusPx)
        val delta = pos - center
        val dist = hypot(delta.x, delta.y)
        val maxMove = (radiusPx - knobRadiusPx).coerceAtLeast(1f)
        val clamped = if (dist > maxMove && dist > 0f) delta * (maxMove / dist) else delta
        knobOffset = clamped

        val nx = clamped.x / maxMove
        val ny = clamped.y / maxMove
        val dz = deadzone.coerceIn(0.05f, 0.5f)
        var mask = 0
        if (ny < -dz) mask = mask or 1
        if (nx < -dz) mask = mask or 2
        if (ny > dz) mask = mask or 4
        if (nx > dz) mask = mask or 8

        val isForward = (mask and 1) != 0
        if (sprintMode == ToggleMode.DOUBLE_TAP_FORWARD && isForward && (activeMask and 1) == 0) {
            val now = System.currentTimeMillis()
            if (now - lastForwardTimeMs < 300 && !sprintFromDoubleTap) {
                sprintFromDoubleTap = true
                if (hostBridgeLoaded) {
                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
                    heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL)
                }
            }
            lastForwardTimeMs = now
        }
        if (sprintFromDoubleTap && !isForward) {
            sprintFromDoubleTap = false
            if (hostBridgeLoaded) {
                CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
            }
        }

        // Walk at normal speed by default; only sprint on double-tap forward (when enabled)
        // or via the explicit Sprint button so player movement never feels uncontrollably fast.
        applyMask(mask)
    }

    val sprintActive = sprintFromDoubleTap || (activeMask and 16) != 0
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0x440B0D14))
            .border(
                width = if (sprintActive) 2.dp else 1.5.dp,
                color = if (sprintActive) Color(0xEE34D399) else Color(0x6694A3B8),
                shape = CircleShape
            )
            .semantics { contentDescription = "Movement Joystick" }
            .then(
                if (!editMode) {
                    Modifier.pointerInput("stick") {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            updateFromPos(down.position)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) break
                                    updateFromPos(change.position)
                                    change.consume()
                                }
                            } finally {
                                knobOffset = Offset.Zero
                                rimHoldStartMs = 0L
                                sprintLockedByRim = false
                                applyMask(0)
                                if (sprintFromDoubleTap) {
                                    sprintFromDoubleTap = false
                                    if (hostBridgeLoaded) {
                                        CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                                        heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                                    }
                                }
                            }
                        }
                    }
                } else Modifier
            )
    ) {
        if (sprintActive) {
            Text(
                text = "SPRINT",
                color = Color(0xFF34D399),
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 5.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(knobSize)
                .graphicsLayer {
                    translationX = knobOffset.x
                    translationY = knobOffset.y
                }
                .clip(CircleShape)
                .background(
                    when {
                        sprintActive -> Color(0xCC34D399)
                        activeMask != 0 -> Color(0xCC38BDF8)
                        else -> Color(0x88334155)
                    }
                )
                .border(1.5.dp, Color(0xCCE2E8F0), CircleShape)
        )
    }
}

@Composable
private fun BedrockCrouchAction(
    size: Dp,
    enabled: Boolean,
    locked: Boolean,
    onStartHold: () -> Unit,
    onEndHold: () -> Unit,
    onLockChanged: (Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    var lastTapMs by remember { mutableStateOf(0L) }
    val currentLocked by rememberUpdatedState(locked)
    val haptic = LocalHapticFeedback.current
    val active = pressed || currentLocked
    // Same springy press/lock feedback as the hold buttons (see BedrockHoldAction).
    val crouchScale by animateFloatAsState(
        targetValue = when {
            currentLocked -> 1.06f
            pressed -> 0.92f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "crouchActionScale"
    )

    DisposableEffect(Unit) {
        onDispose {
            if (pressed) {
                pressed = false
                if (!locked) onEndHold()
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = crouchScale
                scaleY = crouchScale
            }
            .clip(CircleShape)
            .background(
                when {
                    locked -> Color(0xCC34D399)
                    pressed -> Color(0xCC38BDF8)
                    else -> Color(0x66121722)
                }
            )
            .border(
                width = 1.5.dp,
                color = if (active) Color(0xFFE2E8F0) else Color(0x6694A3B8),
                shape = CircleShape
            )
            .semantics {
                contentDescription = "Crouch / Descend"
                role = Role.Button
            }
            .then(
                if (enabled) {
                    Modifier.pointerInput("crouch_btn") {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val now = System.currentTimeMillis()
                            if (currentLocked) {
                                onLockChanged(false)
                                waitForUpOrCancellation()
                                lastTapMs = 0L
                            } else if (now - lastTapMs <= 300L) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLockChanged(true)
                                waitForUpOrCancellation()
                                lastTapMs = 0L
                            } else {
                                pressed = true
                                onStartHold()
                                try {
                                    waitForUpOrCancellation()
                                } finally {
                                    pressed = false
                                    onEndHold()
                                    lastTapMs = System.currentTimeMillis()
                                }
                            }
                        }
                    }
                } else Modifier
            )
    ) {
        Icon(
            imageVector = Icons.Default.ArrowDownward,
            contentDescription = null,
            tint = if (active) Color.Black else Color(0xFFF1F5F9),
            modifier = Modifier.size(size * 0.48f)
        )
    }
}

private fun shortHudLabel(label: String): String = when {
    label.startsWith("Attack", ignoreCase = true) -> "ATK"
    label.startsWith("Use", ignoreCase = true) -> "USE"
    label.startsWith("Jump", ignoreCase = true) -> "JMP"
    label.startsWith("Sneak", ignoreCase = true) -> "SNK"
    label.startsWith("Sprint", ignoreCase = true) -> "RUN"
    label.startsWith("Offhand", ignoreCase = true) -> "SWAP"
    label.startsWith("Voice", ignoreCase = true) -> "MIC"
    else -> label.take(4).uppercase()
}

@Composable
private fun BedrockHoldAction(
    icon: ImageVector,
    label: String,
    size: Dp,
    enabled: Boolean,
    showLabel: Boolean = true,
    onPress: () -> Unit,
    onRelease: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    // Springy press feel: the old instant 0.92 snap felt flat; a medium-bouncy spring
    // gives a small satisfying pop on release while staying tight during the hold.
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "holdActionScale"
    )

    DisposableEffect(Unit) {
        onDispose {
            if (pressed) {
                pressed = false
                onRelease()
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .background(if (pressed) Color(0xD938BDF8) else Color(0x8A0E1420))
            .border(
                width = if (pressed) 2.dp else 1.2.dp,
                color = if (pressed) Color(0xFFF8FAFC) else Color(0x77CBD5E1),
                shape = CircleShape
            )
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .then(
                if (enabled) {
                    Modifier.pointerInput(label) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            pressed = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPress()
                            try {
                                waitForUpOrCancellation()
                            } finally {
                                pressed = false
                                onRelease()
                            }
                        }
                    }
                } else Modifier
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (pressed) Color.Black else Color(0xFFF8FAFC),
                modifier = Modifier.size(size * if (showLabel) 0.40f else 0.48f)
            )
            if (showLabel) {
                Text(
                    text = shortHudLabel(label),
                    color = if (pressed) Color.Black else Color(0xFFCBD5E1),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 9.sp
                )
            }
        }
    }
}

@Composable
private fun BedrockSquareAction(
    icon: ImageVector,
    label: String,
    size: Dp,
    active: Boolean,
    enabled: Boolean,
    showLabel: Boolean = true,
    onTapToggle: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    // Small spring pop when a toggle turns on — instant color-only changes read as dead.
    val toggleScale by animateFloatAsState(
        targetValue = if (active) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "squareActionScale"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = toggleScale
                scaleY = toggleScale
            }
            .clip(CircleShape)
            .background(if (active) Color(0xD934D399) else Color(0x8A0E1420))
            .border(
                width = if (active) 2.dp else 1.2.dp,
                color = if (active) Color(0xFFF8FAFC) else Color(0x77CBD5E1),
                shape = CircleShape
            )
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .then(
                if (enabled) {
                    Modifier.clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTapToggle()
                    }
                } else Modifier
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) Color.Black else Color(0xFFF8FAFC),
                modifier = Modifier.size(size * if (showLabel) 0.38f else 0.46f)
            )
            if (showLabel) {
                Text(
                    text = shortHudLabel(label),
                    color = if (active) Color.Black else Color(0xFFCBD5E1),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 9.sp
                )
            }
        }
    }
}
