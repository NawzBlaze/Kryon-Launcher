package com.kryon.launcher.game

import com.kryon.launcher.core.runtime.InputMath
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PanTool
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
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
import com.kryon.launcher.core.model.HudGeometry
import com.kryon.launcher.core.model.ToggleMode
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.abs
import kotlin.math.roundToInt

private const val GLFW_KEY_1 = 49
private const val GLFW_KEY_E = 69
private const val GLFW_KEY_Q = 81
private const val GLFW_KEY_F = 70
private const val GLFW_KEY_SPACE = 32
private const val GLFW_KEY_LEFT_SHIFT = 340
private const val GLFW_KEY_LEFT_CONTROL = 341
private const val GLFW_MOUSE_LEFT = 0
private const val GLFW_MOUSE_RIGHT = 1

/**
 * Frosted-glass control surface (P2 HUD restyle): a soft drop shadow, a
 * radial sheen from the top-left over a dark glass base, and a light rim
 * that catches at the top edge. [pressed]/[accent] swap the glass to the
 * sky/emerald gradient with a coloured glow so a held or locked control
 * reads instantly, without the flat solid fills the old buttons used.
 * Purely visual — gesture handling lives in the callers.
 */
private fun Modifier.hudGlass(
    shape: Shape,
    pressed: Boolean = false,
    accent: Boolean = false
): Modifier {
    val isHot = pressed || accent
    return this
        .shadow(
            elevation = if (isHot) 10.dp else 5.dp,
            shape = shape,
            ambientColor = if (accent) HudPalette.Emerald else if (pressed) HudPalette.Sky else HudPalette.Black66,
            spotColor = if (accent) HudPalette.Emerald else if (pressed) HudPalette.Sky else HudPalette.Black66
        )
        .clip(shape)
        .background(
            Brush.radialGradient(
                colors = when {
                    pressed -> listOf(HudPalette.SkyLight, HudPalette.Sky, HudPalette.SkyDeep)
                    accent -> listOf(HudPalette.EmeraldLight, HudPalette.Emerald, HudPalette.EmeraldDeep)
                    else -> listOf(HudPalette.GlassHi, HudPalette.GlassMid, HudPalette.GlassLo)
                },
                center = Offset(0.32f, 0.26f),
                radius = 1.35f
            )
        )
        .border(
            width = if (isHot) 1.8.dp else 1.2.dp,
            brush = Brush.linearGradient(
                colors = if (isHot) {
                    listOf(HudPalette.RimLight, HudPalette.RimLight)
                } else {
                    listOf(HudPalette.RimLight, HudPalette.RimDark)
                },
                start = Offset(0f, 0f),
                end = Offset(0f, 1.4f)
            ),
            shape = shape
        )
}

/**
 * Minecraft-style beveled stone button surface, drawn on Canvas: a dark
 * stone fill with deterministic speckle, a 2 px light bevel on the top and
 * left and a dark bevel on the bottom and right — the same lighting model
 * as Minecraft's own GUI buttons. [pressed] inverts the bevel (the button
 * sinks in); [accent] tints the stone emerald for locked/active states.
 * This is what makes the controls read as Minecraft instead of generic
 * frosted glass. Purely visual — gesture handling lives in the callers.
 */
@Composable
internal fun Modifier.minecraftBevel(
    radius: Dp = 10.dp,
    pressed: Boolean = false,
    accent: Boolean = false
): Modifier {
    val density = LocalDensity.current
    // Clip to the rounded outline first so the square bevel strips can
    // never poke past the corners — no raw canvas clipPath/save/restore
    // inside the draw phase.
    return this
        .clip(RoundedCornerShape(radius))
        .drawWithCache {
            val w = size.width
            val h = size.height
            val r = with(density) { radius.toPx() }.coerceAtMost(minOf(w, h) / 2f)
            val base = when {
                accent -> Color(0xFF1E5C3A)
                pressed -> Color(0xFF242424)
                else -> Color(0xFF383838)
            }
            val hi = if (pressed) Color(0xFF141414) else Color(0xFFBDBDBD)
            val lo = if (pressed) Color(0xFF8A8A8A) else Color(0xFF101010)
            val speckleSeed = (w.toInt() * 31 + h.toInt() * 17) and 0xFFFF
            onDrawBehind {
                if (w <= 0f || h <= 0f) return@onDrawBehind
                val full = Path().apply {
                    addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(r)))
                }
                drawPath(full, base)
                // Deterministic stone speckle: cheap pseudo-random noise from a
                // size-derived seed so the texture is stable across recomposes.
                var state = speckleSeed.toLong().let { if (it == 0L) 1L else it }
                repeat(42) {
                    state = state * 6364136223846793005L + 1442695040888963407L
                    val x = ((state ushr 33) % w.toLong().coerceAtLeast(1L)).toFloat()
                    state = state * 6364136223846793005L + 1442695040888963407L
                    val y = ((state ushr 33) % h.toLong().coerceAtLeast(1L)).toFloat()
                    val light = ((state ushr 21) and 1L) == 0L
                    drawRect(
                        color = if (light) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.12f),
                        topLeft = Offset(x, y),
                        size = androidx.compose.ui.geometry.Size(3f, 3f)
                    )
                }
                // Top + left light bevel, bottom + right dark bevel.
                val bevel = 2.dp.toPx()
                drawRect(hi, topLeft = Offset.Zero, size = Size(w, bevel))
                drawRect(hi, topLeft = Offset.Zero, size = Size(bevel, h))
                drawRect(lo, topLeft = Offset(0f, h - bevel), size = Size(w, bevel))
                drawRect(lo, topLeft = Offset(w - bevel, 0f), size = Size(bevel, h))
                // 1 px inner rim so the face reads as inset, like a real button.
                drawPath(full, Color.White.copy(alpha = if (pressed) 0.04f else 0.10f), style = Stroke(1.dp.toPx()))
            }
        }
}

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
    /**
     * False while a Minecraft GUI owns the screen (inventory, chest, chat): the
     * controls stay VISIBLE so they never vanish under the player's thumb, but
     * they stop swallowing taps that belong to the GUI. Disabled `clickable` /
     * `pointerInput` modifiers do not consume pointer events, so taps fall
     * through to the game surface underneath.
     */
    inputEnabled: Boolean = true,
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
    // Snapping is a physical distance, so it has to be converted with the real
    // density: the old code snapped to an absolute 8 *pixels*, which is 2.7 dp on a
    // 3x phone (a grid you cannot feel) and 8 dp on a 1x tablet (a grid that fights
    // you). HudGeometry.GRID_DP is 8 dp on every device.
    val overlayDensity = LocalDensity.current.density
    val currentLayoutConfig by rememberUpdatedState(layoutConfig)
    val currentOnUpdateLayout by rememberUpdatedState(onUpdateLayout)
    val currentSelectedHotbarSlot by rememberUpdatedState(selectedHotbarSlot)

    /** Writes one control's position, in pixels, exactly as given. */
    fun placeHudSlot(id: String, xPx: Float, yPx: Float) {
        val cur = currentLayoutConfig.slotFor(id)
        currentOnUpdateLayout(
            currentLayoutConfig.copy(
                buttonSlots = currentLayoutConfig.buttonSlots +
                    (id to cur.copy(offsetX = xPx, offsetY = yPx))
            )
        )
    }

    /** One arrow-key step; the caller decides the step size (see the editor's nudge). */
    fun moveHudSlotBy(id: String, deltaX: Float, deltaY: Float) {
        val cur = currentLayoutConfig.slotFor(id)
        var nextX = cur.offsetX + deltaX
        var nextY = cur.offsetY + deltaY
        if (currentLayoutConfig.snapToGrid) {
            // Absolute multiples, not deltas: every control lands on the same grid, so
            // a hand-built cluster lines up instead of sitting a couple of dp apart.
            nextX = HudGeometry.snapToGrid(nextX, HudGeometry.GRID_DP, overlayDensity)
            nextY = HudGeometry.snapToGrid(nextY, HudGeometry.GRID_DP, overlayDensity)
        }
        placeHudSlot(id, nextX, nextY)
    }

    /**
     * Drags one control from a position captured at touch-down.
     *
     * Dragging must accumulate the whole gesture and then snap the RESULT, never snap
     * each delta: with per-delta snapping, `snap(origin + 2 px)` is `origin` again, so
     * the control sat still for four fingers-width of travel and then jumped a whole
     * grid cell. This is the "buttons barely move / teleport" complaint.
     */
    fun dragHudSlot(id: String, startXPx: Float, startYPx: Float, travelledX: Float, travelledY: Float) {
        var nextX = startXPx + travelledX
        var nextY = startYPx + travelledY
        if (currentLayoutConfig.snapToGrid) {
            nextX = HudGeometry.snapToGrid(nextX, HudGeometry.GRID_DP, overlayDensity)
            nextY = HudGeometry.snapToGrid(nextY, HudGeometry.GRID_DP, overlayDensity)
        }
        placeHudSlot(id, nextX, nextY)
    }

    /**
     * Drag-to-place for one control.
     *
     * The gesture is claimed at the DOWN event (`down.consume()`), not at the first
     * drag delta. That single change is what made placement feel broken: the
     * overlay's empty-space drag below also saw the same down, so a drag that
     * started on a button moved the *selected* control as well as the one under the
     * finger — two controls chasing one thumb, each moving half as far as the finger did.
     * Claiming the down means the empty-space handler's `awaitFirstDown()` (which
     * requires an unconsumed pointer) never fires for this gesture at all.
     *
     * The control is also selected on touch-down rather than on drag start, so the
     * inspector switches to the control you are actually holding even if the finger
     * never travels past touch slop.
     */
    fun hudDragModifier(id: String): Modifier = if (editMode) {
        Modifier
            .border(
                width = if (selectedHudId == id) 2.dp else 1.dp,
                color = if (selectedHudId == id) HudPalette.Sky else HudPalette.Slate40066,
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput("drag_$id") {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onSelectHudId(id)
                    val start = currentLayoutConfig.slotFor(id)
                    var travelledX = 0f
                    var travelledY = 0f
                    drag(down.id) { change ->
                        change.consume()
                        // positionChange() is the delta since the previous event for
                        // THIS pointer, so the accumulated travel equals finger movement
                        // exactly — no drift, no snapping back to a stale base, and the
                        // grid is applied once per event to the accumulated position.
                        val delta = change.positionChange()
                        travelledX += delta.x
                        travelledY += delta.y
                        dragHudSlot(id, start.offsetX, start.offsetY, travelledX, travelledY)
                    }
                }
            }
    } else Modifier

    // In edit mode a drag that starts on empty space moves the SELECTED control. The
    // HUD buttons are 40-56 dp targets; hunting for the exact one you meant, on a
    // screen full of them, is most of what made placement feel fiddly. Controls claim
    // their own downs (see hudDragModifier), so `awaitFirstDown()` with the default
    // requireUnconsumed=true skips them and only true empty space reaches this handler.
    val emptySpaceDrag = if (editMode) {
        Modifier.pointerInput("hudEditSurface") {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                // Captured once, at down: the control this gesture will move cannot
                // change halfway through, even if a selection lands mid-drag.
                val id = currentLayoutConfig.let { selectedHudId }
                val start = currentLayoutConfig.slotFor(id)
                var travelledX = 0f
                var travelledY = 0f
                drag(down.id) { change ->
                    change.consume()
                    val delta = change.positionChange()
                    travelledX += delta.x
                    travelledY += delta.y
                    dragHudSlot(id, start.offsetX, start.offsetY, travelledX, travelledY)
                }
            }
        }
    } else {
        Modifier
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().then(emptySpaceDrag)) {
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
                    inputEnabled = inputEnabled,
                    hostBridgeLoaded = hostBridgeLoaded,
                    heldGlfwKeys = heldGlfwKeys,
                    deadzone = layoutConfig.joystickDeadzone,
                    sprintMode = layoutConfig.sprintMode
                )
            } else {
                BedrockDPad(
                    tileSize = (46 * layoutConfig.buttonScale * joySlot.scale).dp,
                    editMode = editMode,
                    inputEnabled = inputEnabled,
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
        // This overlay sits inside the safe area, which a camera cutout makes narrower
        // than the game surface and off-centre. Minecraft's hotbar follows the surface.
        val layoutDirection = LocalLayoutDirection.current
        val insetLeftPx = WindowInsets.safeDrawing.getLeft(density, layoutDirection)
        val insetRightPx = WindowInsets.safeDrawing.getRight(density, layoutDirection)
        val surfaceWidthDp = overlayWidthDp + with(density) { (insetLeftPx + insetRightPx).toDp() }
        val hotbarWidthDp = surfaceWidthDp * hotbarFraction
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
                        IntOffset(
                            (insetRightPx - insetLeftPx) / 2 + hotbarSlot.offsetX.roundToInt(),
                            hotbarSlot.offsetY.roundToInt()
                        )
                    }
                    .alpha(hotbarSlot.opacity.coerceIn(0.10f, 1.0f))
                    .then(if (editMode) hudDragModifier("hotbar") else Modifier)
            ) {
                Box(
                    modifier = Modifier
                        .width(hotbarWidthDp)
                        .height(hotbarHeightDp)
                        .pointerInput("nativeHotbarTouch", hotbarWidthDp, editMode, inputEnabled) {
                            if (editMode || !inputEnabled) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.claimPointer()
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
                                        val slot = InputMath.hotbarSlotAt(down.position.x, stripWidth)
                                        onSelectedSlotChanged(slot)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, true)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, false)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_Q, true)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_Q, false)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    if (!change.pressed) {
                                        if (!didSwipe && !didDrop) {
                                            val slot = InputMath.hotbarSlotAt(down.position.x, stripWidth)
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
                // Inventory ("...") button: a touch larger than the hotbar
                // strip so it reads clearly under the thumb — 1.05x strip
                // height with a 48dp floor, not a big oversized target.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(maxOf(hotbarHeightDp * 1.05f, 48.dp))
                        .hudGlass(RoundedCornerShape(12.dp))
                        .semantics {
                            contentDescription = "Open Inventory"
                            role = Role.Button
                        }
                        .clickable(enabled = !editMode && inputEnabled) {
                            CallbackBridge.sendKeyPress(GLFW_KEY_E, true)
                            CallbackBridge.sendKeyPress(GLFW_KEY_E, false)
                        }
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreHoriz,
                        contentDescription = null,
                        tint = HudPalette.TextPrimary,
                        modifier = Modifier.size(hotbarHeightDp * 0.58f)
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
                enabled = !editMode && inputEnabled,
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
                    enabled = !editMode && inputEnabled,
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
                    icon = Icons.Default.Build,
                    label = "Attack / Mine",
                    size = btnSize * attackSlot.scale,
                    enabled = !editMode && inputEnabled,
                    onPress = { if (hostBridgeLoaded) PvpHudState.mouseButton(GLFW_MOUSE_LEFT, true) },
                    onRelease = { if (hostBridgeLoaded) PvpHudState.mouseButton(GLFW_MOUSE_LEFT, false) }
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
                    icon = Icons.Default.PanTool,
                    label = "Use / Place",
                    size = secondaryBtnSize * useSlot.scale,
                    enabled = !editMode && inputEnabled,
                    onPress = { if (hostBridgeLoaded) PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, true) },
                    onRelease = { if (hostBridgeLoaded) PvpHudState.mouseButton(GLFW_MOUSE_RIGHT, false) }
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
                    enabled = !editMode && inputEnabled,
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
                            enabled = !editMode && inputEnabled,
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
                            enabled = !editMode && inputEnabled,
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

        // Mod / custom keys — one button per key something actually needs.
        //
        // Placed above the voice button, stacked upwards, because that corner is
        // already "the extra buttons" corner: the movement hand is busy, the action
        // thumb is here, and adding rows to the middle of the screen would cover the
        // crosshair. Each button presses one GLFW key down+up, which is exactly what
        // the desktop game would see from a keyboard, so any mod keybind works.
        //
        // Every button is a normal HUD slot (id = binding.id), so Customize HUD can
        // drag it, resize it and hide it like any other control.
        layoutConfig.extraKeys.forEachIndexed { index, binding ->
            val keySlot = layoutConfig.slotFor(binding.id)
            if (editMode || keySlot.visible) {
                // One row per key, climbing from -70 dp in 50 dp steps; the row wraps to a
                // second column after five keys so a Cobblemon stack never reaches the top.
                val column = index / 5
                val row = index % 5
                val (kDefX, kDefY) = defaultOffset(132f + column * 50f, -70f - row * 50f)
                Box(
                    modifier = Modifier
                        .align(actionsAlignment)
                        .offset {
                            IntOffset(
                                (kDefX + keySlot.offsetX).roundToInt(),
                                (kDefY + keySlot.offsetY).roundToInt()
                            )
                        }
                        .alpha(keySlot.opacity.coerceIn(0.10f, 1.0f))
                        .then(hudDragModifier(binding.id))
                ) {
                    BedrockKeyAction(
                        text = binding.label,
                        size = secondaryBtnSize * keySlot.scale,
                        enabled = !editMode && inputEnabled,
                        onTap = {
                            if (hostBridgeLoaded) {
                                CallbackBridge.sendKeyPress(binding.glfwKey, true)
                                CallbackBridge.sendKeyPress(binding.glfwKey, false)
                            }
                        }
                    )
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
                        enabled = !editMode && inputEnabled,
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
    inputEnabled: Boolean = true,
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
        if (hostBridgeLoaded) {
            for ((key, pressed) in InputMath.maskChanges(activeMask, newMask)) {
                CallbackBridge.sendKeyPress(key, pressed)
                if (pressed) heldGlfwKeys.add(key) else heldGlfwKeys.remove(key)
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
        if (row == 0) mask = mask or InputMath.MASK_FORWARD
        if (col == 0) mask = mask or InputMath.MASK_LEFT
        if (row == 2) mask = mask or InputMath.MASK_BACK
        if (col == 2) mask = mask or InputMath.MASK_RIGHT
        return mask
    }

    Box(
        modifier = Modifier
            .size(totalSize)
            .then(
                if (!editMode && inputEnabled) {
                    Modifier.pointerInput("bedrockDpad") {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.claimPointer()
                            val startCol = (down.position.x / tileSizePx).toInt().coerceIn(0, 2)
                            val startRow = (down.position.y / tileSizePx).toInt().coerceIn(0, 2)
                            if (startCol == 1 && startRow == 1) {
                                awaitPointerRelease(down.id)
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
            .hudGlass(RoundedCornerShape(10.dp), pressed = active)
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
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .padding(1.5.dp)
            .hudGlass(RoundedCornerShape(10.dp), pressed = active && !isAccent, accent = active && isAccent)
            .semantics { contentDescription = label }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) Color.Black else HudPalette.TextSoft,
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
    inputEnabled: Boolean = true,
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
        if (hostBridgeLoaded) {
            for ((key, pressed) in InputMath.maskChanges(activeMask, newMask)) {
                CallbackBridge.sendKeyPress(key, pressed)
                if (pressed) heldGlfwKeys.add(key) else heldGlfwKeys.remove(key)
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
        val maxMove = (radiusPx - knobRadiusPx).coerceAtLeast(1f)
        val reading = InputMath.stickReading(delta.x, delta.y, maxMove, deadzone)
        knobOffset = Offset(reading.deltaX, reading.deltaY)
        val mask = reading.mask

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

        // Rim sprint-lock: hold the stick past 88% forward for 380 ms and
        // Sprint stays on until the stick returns to center.
        if (isForward && reading.magnitude >= 0.88f) {
            if (rimHoldStartMs == 0L) {
                rimHoldStartMs = System.currentTimeMillis()
            } else if (!sprintLockedByRim &&
                System.currentTimeMillis() - rimHoldStartMs >= 380L
            ) {
                sprintLockedByRim = true
                if (hostBridgeLoaded) {
                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
                    heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL)
                }
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        } else {
            rimHoldStartMs = 0L
            if (sprintLockedByRim && mask == 0) {
                sprintLockedByRim = false
                if (hostBridgeLoaded) {
                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                    heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                }
            }
        }

        // Walk at normal speed by default; only sprint on double-tap forward (when enabled),
        // via the rim lock, or via the explicit Sprint button so player movement never
        // feels uncontrollably fast.
        applyMask(mask)
    }

    val sprintActive = sprintFromDoubleTap || sprintLockedByRim || (activeMask and 16) != 0
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .hudGlass(CircleShape, accent = sprintActive)
            .semantics { contentDescription = "Movement Joystick" }
            .then(
                if (!editMode && inputEnabled) {
                    Modifier.pointerInput("stick") {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.claimPointer()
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
                                if (sprintLockedByRim) {
                                    sprintLockedByRim = false
                                    if (hostBridgeLoaded) {
                                        CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                                        heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                                    }
                                }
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
        // Inner track ring: gives the well depth the flat fill never had.
        Box(
            modifier = Modifier
                .size(size * 0.78f)
                .border(1.dp, HudPalette.Slate40066, CircleShape)
        )
        if (sprintActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 5.dp)
                    .hudGlass(RoundedCornerShape(10.dp), accent = true)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "SPRINT",
                    color = Color.Black,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
        Box(
            modifier = Modifier
                .size(knobSize)
                .graphicsLayer {
                    translationX = knobOffset.x
                    translationY = knobOffset.y
                }
                .hudGlass(CircleShape, pressed = activeMask != 0, accent = sprintActive)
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
            .hudGlass(CircleShape, pressed = pressed, accent = locked)
            .semantics {
                contentDescription = "Crouch / Descend"
                role = Role.Button
            }
            .then(
                if (enabled) {
                    Modifier.pointerInput("crouch_btn") {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.claimPointer()
                            val now = System.currentTimeMillis()
                            if (currentLocked) {
                                onLockChanged(false)
                                awaitPointerRelease(down.id)
                                lastTapMs = 0L
                            } else if (now - lastTapMs <= 300L) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLockChanged(true)
                                awaitPointerRelease(down.id)
                                lastTapMs = 0L
                            } else {
                                pressed = true
                                onStartHold()
                                try {
                                    // Dive in water / sneak on land: held until release,
                                    // even if the thumb slides off the button.
                                    awaitPointerRelease(down.id)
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
            tint = if (active) Color.Black else HudPalette.TextPrimary,
            modifier = Modifier.size(size * 0.48f)
        )
    }
}

/**
 * The button's word, not an abbreviation. Players scanning the HUD at a
 * glance should read "Attack" and "Use", not guess what ATK/USE mean.
 * Multi-word labels ("Attack / Mine") show their first word.
 */
private fun shortHudLabel(label: String): String =
    label.substringBefore('/').substringBefore('(').trim().ifBlank { label }

@Composable
private fun BedrockHoldAction(
    icon: ImageVector,
    label: String,
    size: Dp,
    enabled: Boolean,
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
            .hudGlass(CircleShape, pressed = pressed)
            .semantics {
                contentDescription = label
                role = Role.Button
            }
            .then(
                if (enabled) {
                    Modifier.pointerInput(label) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.claimPointer()
                            pressed = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPress()
                            try {
                                // Held until THIS finger lifts — sliding off the button
                                // must not release Jump, or you cannot swim up or keep
                                // sprinting while your thumb drifts.
                                awaitPointerRelease(down.id)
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
                tint = if (pressed) Color.Black else HudPalette.TextBright,
                modifier = Modifier.size(size * 0.40f)
            )
            Text(
                text = shortHudLabel(label),
                color = if (pressed) Color.Black else HudPalette.TextMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                lineHeight = 10.sp
            )
        }
    }
}

/**
 * A HUD button that presses one key and prints its name — "R", "M", "Voice".
 *
 * Deliberately text rather than an icon: a mod keybind is a keyboard key, and the
 * player is looking for the letter they read in the mod's own controls screen.
 */
@Composable
private fun BedrockKeyAction(
    text: String,
    size: Dp,
    enabled: Boolean,
    onTap: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .shadow(6.dp, CircleShape)
            .clip(CircleShape)
            .background(HudPalette.SlateBlue70077)
            .border(1.dp, HudPalette.Sky33, CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTap()
                }
            )
    ) {
        Text(
            text = text,
            color = HudPalette.TextPrimary,
            fontWeight = FontWeight.Bold,
            // Voice/"Alt" need a smaller size than a single letter to fit.
            fontSize = if (text.length <= 2) 18.sp else 11.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun BedrockSquareAction(
    icon: ImageVector,
    label: String,
    size: Dp,
    active: Boolean,
    enabled: Boolean,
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
            .hudGlass(CircleShape, accent = active)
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
                tint = if (active) Color.Black else HudPalette.TextBright,
                modifier = Modifier.size(size * 0.38f)
            )
            Text(
                text = shortHudLabel(label),
                color = if (active) Color.Black else HudPalette.TextMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                lineHeight = 10.sp
            )
        }
    }
}
