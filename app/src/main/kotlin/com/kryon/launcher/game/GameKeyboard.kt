package com.kryon.launcher.game

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.lwjgl.glfw.CallbackBridge
import kotlin.math.roundToInt

private const val KEY_ESCAPE = 256
private const val KEY_ENTER = 257
private const val KEY_TAB = 258
private const val KEY_BACKSPACE = 259
private const val KEY_RIGHT = 262
private const val KEY_LEFT = 263
private const val KEY_DOWN = 264
private const val KEY_UP = 265
private const val KEY_A = 65
private const val KEY_V = 86
private const val KEY_F1 = 290
private const val KEY_F3 = 292
private const val KEY_LEFT_CONTROL = 341

private enum class KeyboardShiftState {
    OFF,
    ONCE,
    CAPS_LOCK
}

private enum class KeyboardLayer {
    ALPHA,
    SYMBOLS
}

private object GlfwKeyboardDispatcher {
    fun tapKey(hostBridgeLoaded: Boolean, glfwKey: Int) {
        if (!hostBridgeLoaded) return
        CallbackBridge.sendKeyPress(glfwKey, true)
        CallbackBridge.sendKeyPress(glfwKey, false)
    }

    fun sendChar(hostBridgeLoaded: Boolean, ch: Char) {
        if (!hostBridgeLoaded) return
        CallbackBridge.sendChar(ch)
    }

    fun selectAllAndClear(hostBridgeLoaded: Boolean, onClearDraft: () -> Unit) {
        if (hostBridgeLoaded) {
            CallbackBridge.sendKeyPress(KEY_LEFT_CONTROL, true)
            CallbackBridge.sendKeyPress(KEY_A, true)
            CallbackBridge.sendKeyPress(KEY_A, false)
            CallbackBridge.sendKeyPress(KEY_LEFT_CONTROL, false)
            tapKey(true, KEY_BACKSPACE)
        }
        onClearDraft()
    }

    fun pasteClipboard(
        ctx: Context,
        hostBridgeLoaded: Boolean,
        sendLiveChars: Boolean,
        currentDraft: String,
        onDraftChange: (String) -> Unit
    ) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString()
            ?.replace("\r", "")
            ?.replace("\n", " ")
            .orEmpty()
        if (clip.isEmpty()) return
        if (hostBridgeLoaded && sendLiveChars) {
            clip.forEach { ch -> CallbackBridge.sendChar(ch) }
        }
        onDraftChange(currentDraft + clip)
    }

    fun pasteShortcut(hostBridgeLoaded: Boolean) {
        if (!hostBridgeLoaded) return
        CallbackBridge.sendKeyPress(KEY_LEFT_CONTROL, true)
        CallbackBridge.sendKeyPress(KEY_V, true)
        CallbackBridge.sendKeyPress(KEY_V, false)
        CallbackBridge.sendKeyPress(KEY_LEFT_CONTROL, false)
    }
}

/**
 * Drag a floating keyboard panel without letting a gesture capture a stale offset.
 *
 * The floating bar uses top-left coordinates; the built-in keyboard can instead use
 * bottom-anchored, upward-travel coordinates. The gesture remembers its start position
 * and total travel, then writes an absolute, clamped position. This matters because a
 * pointerInput coroutine is not restarted on every recomposition: reading the live offset
 * directly would clamp each event against a stale origin and make the panel jump.
 */
@Composable
private fun Modifier.panelDrag(
    offsetX: Float,
    offsetY: Float,
    panelSize: IntSize,
    bounds: IntSize,
    bottomAnchored: Boolean = false,
    onDragTo: (Float, Float) -> Unit
): Modifier {
    val currentOffsetX = rememberUpdatedState(offsetX)
    val currentOffsetY = rememberUpdatedState(offsetY)
    val currentPanelSize = rememberUpdatedState(panelSize)
    val currentBounds = rememberUpdatedState(bounds)
    val currentOnDragTo = rememberUpdatedState(onDragTo)

    return pointerInput(bottomAnchored) {
        var startX = 0f
        var startY = 0f
        var travelledX = 0f
        var travelledY = 0f
        detectDragGestures(
            onDragStart = {
                startX = currentOffsetX.value
                startY = currentOffsetY.value
                travelledX = 0f
                travelledY = 0f
            },
            onDrag = { change, dragAmount ->
                change.consume()
                travelledX += dragAmount.x
                travelledY += dragAmount.y
                val panel = currentPanelSize.value
                val available = currentBounds.value
                if (panel.width <= 0 || panel.height <= 0 ||
                    available.width <= 0 || available.height <= 0
                ) {
                    // The first layout pass has not measured the panel yet. Do not send
                    // an unclamped delta: the next measured drag will position it safely.
                    return@detectDragGestures
                }
                val nextX: Float
                val nextY: Float
                if (bottomAnchored) {
                    // BottomCenter's positive Y offset points down, so store upward
                    // travel as a non-negative value and negate it at layout time.
                    nextX = clampBottomPanelX(
                        startX + travelledX,
                        panel.width.toFloat(),
                        available.width.toFloat()
                    )
                    nextY = clampBottomPanelY(
                        startY - travelledY,
                        panel.height.toFloat(),
                        available.height.toFloat()
                    )
                } else {
                    nextX = clampPanelPosition(
                        startX + travelledX,
                        panel.width.toFloat(),
                        available.width.toFloat()
                    )
                    nextY = clampPanelPosition(
                        startY + travelledY,
                        panel.height.toFloat(),
                        available.height.toFloat()
                    )
                }
                currentOnDragTo.value(nextX, nextY)
            }
        )
    }
}

/**
 * Dual-mode keyboard architecture for Minecraft Java on Android:
 * - In menus (`!isGrabbed && !useSystemIme`): responsive built-in soft keyboard with 3-state Shift,
 *   symbol layer, haptic feedback, and hold-to-repeat Backspace / Arrow keys.
 * - In-world chat or System IME mode: sleek draggable glass bar with live diff/send, `/` command
 *   shortcut, clipboard paste, and quick utility keys.
 */
@Composable
fun BoxScope.GameKeyboardBar(
    chatDraft: String,
    offsetX: Float,
    offsetY: Float,
    keyboardScale: Float = 1.0f,
    isGrabbed: Boolean,
    hostBridgeLoaded: Boolean,
    onDraftChange: (String) -> Unit,
    /** Absolute top-left position, clamped to [bounds] by the keyboard panel. */
    onDragOffset: (Float, Float) -> Unit,
    onResizeKeyboard: (Float) -> Unit = {},
    onClose: () -> Unit,
    // Size of the HUD layer this bar floats in. Zero means "not measured yet"; dragging
    // waits for the next measured layout rather than moving the panel without bounds.
    bounds: IntSize = IntSize.Zero,
    // The built-in keyboard keeps a bottom-anchored coordinate system. Its Y value is
    // upward travel from the bottom edge, so it does not inherit the chat bar's top-left
    // origin (and cannot jump to the top when the mode changes).
    builtInOffsetX: Float,
    builtInOffsetY: Float,
    onBuiltInDragOffset: (Float, Float) -> Unit,
    /** True only when the Compose BasicTextField, rather than the built-in key pad, owns hardware keys. */
    onTextInputOpenChanged: (Boolean) -> Unit = {}
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    // Remember the measured panel so a drag cannot move it outside the HUD layer.
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val keyboardController = LocalSoftwareKeyboardController.current
    var showExtraKeys by remember { mutableStateOf(false) }
    var useSystemIme by remember(isGrabbed) { mutableStateOf(isGrabbed) }
    var shiftState by remember { mutableStateOf(KeyboardShiftState.OFF) }
    var layer by remember { mutableStateOf(KeyboardLayer.ALPHA) }
    var textFieldFocused by remember { mutableStateOf(false) }
    val currentOnTextInputOpenChanged by rememberUpdatedState(onTextInputOpenChanged)

    // The built-in menu key pad has no BasicTextField. Only a focused system-IME bar
    // (or the in-world chat bar) consumes hardware keys; panel visibility alone is not
    // enough. This also releases hardware keys to the game when Compose focus is lost.
    DisposableEffect(isGrabbed, useSystemIme, textFieldFocused) {
        currentOnTextInputOpenChanged(
            shouldRouteHardwareKeysToCompose(isGrabbed, useSystemIme, textFieldFocused)
        )
        onDispose { currentOnTextInputOpenChanged(false) }
    }

    // A saved offset can outlive a rotation or a different keyboard mode. Pull the
    // panel back into the measured HUD layer instead of leaving it off screen.
    LaunchedEffect(bounds, barSize, offsetX, offsetY) {
        if (!isGrabbed && !useSystemIme) return@LaunchedEffect
        if (bounds.width <= 0 || bounds.height <= 0 ||
            barSize.width <= 0 || barSize.height <= 0
        ) return@LaunchedEffect
        val clampedX = clampPanelPosition(offsetX, barSize.width.toFloat(), bounds.width.toFloat())
        val clampedY = clampPanelPosition(offsetY, barSize.height.toFloat(), bounds.height.toFloat())
        if (clampedX != offsetX || clampedY != offsetY) {
            onDragOffset(clampedX, clampedY)
        }
    }

    LaunchedEffect(isGrabbed, useSystemIme) {
        // A mode change must not briefly route keys using the previous field's focus.
        textFieldFocused = false
        if (useSystemIme) {
            // Immersive fullscreen / some IMEs refuse focus for the text field. If focus
            // fails, fall back to the built-in soft keyboard instead of leaving typing dead.
            val focused = runCatching { focusRequester.requestFocus() }.isSuccess
            if (focused) {
                keyboardController?.show()
            } else {
                useSystemIme = false
            }
        } else {
            keyboardController?.hide()
        }
    }

    fun submitInput() {
        if (hostBridgeLoaded && isGrabbed) {
            chatDraft.forEach { ch -> CallbackBridge.sendChar(ch) }
            GlfwKeyboardDispatcher.tapKey(true, KEY_ENTER)
        }
        onDraftChange("")
        keyboardController?.hide()
        onClose()
    }

    if (!isGrabbed && !useSystemIme) {
        ProBuiltInSoftKeyboard(
            offsetX = builtInOffsetX,
            offsetY = builtInOffsetY,
            keyboardScale = keyboardScale.coerceIn(0.70f, 1.35f),
            shiftState = shiftState,
            layer = layer,
            onResizeKeyboard = onResizeKeyboard,
            onChar = { ch ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                GlfwKeyboardDispatcher.sendChar(hostBridgeLoaded, ch)
                if (shiftState == KeyboardShiftState.ONCE && ch.isLetter()) {
                    shiftState = KeyboardShiftState.OFF
                }
            },
            onTapKey = { key ->
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, key)
            },
            onCycleShift = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                shiftState = when (shiftState) {
                    KeyboardShiftState.OFF -> KeyboardShiftState.ONCE
                    KeyboardShiftState.ONCE -> KeyboardShiftState.CAPS_LOCK
                    KeyboardShiftState.CAPS_LOCK -> KeyboardShiftState.OFF
                }
            },
            onToggleLayer = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                layer = if (layer == KeyboardLayer.ALPHA) KeyboardLayer.SYMBOLS else KeyboardLayer.ALPHA
            },
            onClearAll = {
                GlfwKeyboardDispatcher.selectAllAndClear(hostBridgeLoaded) { onDraftChange("") }
            },
            onPaste = {
                GlfwKeyboardDispatcher.pasteClipboard(
                    ctx = ctx,
                    hostBridgeLoaded = hostBridgeLoaded,
                    sendLiveChars = true,
                    currentDraft = chatDraft,
                    onDraftChange = onDraftChange
                )
            },
            onSwitchToSystemIme = { useSystemIme = true },
            onDragOffset = onBuiltInDragOffset,
            onClose = onClose,
            bounds = bounds
        )
        return
    }

    Surface(
        color = HudPalette.InkEC,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .align(Alignment.TopStart)
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .zIndex(40f)
            .onSizeChanged { barSize = it }
            .padding(top = 8.dp, start = 10.dp)
            .fillMaxWidth(0.54f)
            .widthIn(min = 300.dp, max = 480.dp)
            .border(1.dp, HudPalette.Sky66, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "⠿",
                    color = HudPalette.Slate400,
                    fontSize = 16.sp,
                    // I-38: the handle was a 16 sp glyph with 2 dp of padding — a ~20 dp
                    // target, and the only way to move the bar. It is a 48 dp box now.
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .panelDrag(
                            offsetX = offsetX,
                            offsetY = offsetY,
                            panelSize = barSize,
                            bounds = bounds,
                            onDragTo = onDragOffset
                        )
                        .wrapContentHeight(Alignment.CenterVertically)
                )

                if (isGrabbed) {
                    SmallHudPill("/", bgColor = HudPalette.SlateBlue80066) {
                        if (!chatDraft.startsWith("/")) {
                            onDraftChange("/$chatDraft")
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(HudPalette.InkSurface)
                        .border(1.dp, HudPalette.Slate40044, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp)
                ) {
                    if (chatDraft.isEmpty()) {
                        Text(
                            text = if (isGrabbed) "Chat or /command..." else "Type text...",
                            // §8 of the interface audit: placeholder text has to be
                            // readable, not decorative — Slate400 clears AA on the panel.
                            color = HudPalette.Slate400,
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
                                    GlfwKeyboardDispatcher.tapKey(true, KEY_BACKSPACE)
                                }
                                for (i in prefix until newText.length - suffix) {
                                    CallbackBridge.sendChar(newText[i])
                                }
                            }
                            onDraftChange(newText)
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = HudPalette.TextPrimary, fontSize = 13.sp),
                        cursorBrush = SolidColor(HudPalette.Sky),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submitInput() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { textFieldFocused = it.isFocused }
                            .focusRequester(focusRequester)
                    )
                }

                CompactBarIconBtn(Icons.Default.ContentPaste, "Paste") {
                    GlfwKeyboardDispatcher.pasteClipboard(
                        ctx = ctx,
                        hostBridgeLoaded = hostBridgeLoaded,
                        sendLiveChars = !isGrabbed,
                        currentDraft = chatDraft,
                        onDraftChange = onDraftChange
                    )
                }
                CompactBarIconBtn(
                    icon = if (isGrabbed) Icons.AutoMirrored.Filled.Send else Icons.Default.Check,
                    contentDescription = if (isGrabbed) "Send" else "Done",
                    bgColor = HudPalette.EmeraldCC,
                    tint = Color.Black
                ) { submitInput() }
                // Always reachable: if the system IME never shows (immersive mode, broken
                // keyboards), one tap switches to the built-in soft keyboard in every state.
                CompactBarIconBtn(Icons.Default.Keyboard, "Built-in keyboard") { useSystemIme = false }
                CompactBarIconBtn(Icons.Default.MoreHoriz, "More Keys") {
                    showExtraKeys = !showExtraKeys
                }
                CompactBarIconBtn(Icons.Default.Close, "Close") {
                    keyboardController?.hide()
                    onClose()
                }
            }

            if (showExtraKeys) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SmallHudPill("Send") {
                        GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, KEY_ENTER)
                        onDraftChange("")
                        keyboardController?.hide()
                        onClose()
                    }
                    SmallHudPill("Esc") {
                        GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, KEY_ESCAPE)
                        onDraftChange("")
                        keyboardController?.hide()
                        onClose()
                    }
                    SmallHudPill("Tab") {
                        GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, KEY_TAB)
                    }
                    SmallHudPill("Ctrl+V") {
                        GlfwKeyboardDispatcher.pasteShortcut(hostBridgeLoaded)
                    }
                    SmallHudPill("↑") { GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, KEY_UP) }
                    SmallHudPill("↓") { GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, KEY_DOWN) }
                    SmallHudPill("F3") { GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, KEY_F3) }
                    SmallHudPill("F1") { GlfwKeyboardDispatcher.tapKey(hostBridgeLoaded, KEY_F1) }
                    SmallHudPill("Clear") {
                        GlfwKeyboardDispatcher.selectAllAndClear(hostBridgeLoaded) { onDraftChange("") }
                    }
                }
            }
        }
    }
}

private val LocalKeyboardKeyHeightDp = compositionLocalOf { 33f }

@Composable
private fun BoxScope.ProBuiltInSoftKeyboard(
    offsetX: Float,
    offsetY: Float,
    keyboardScale: Float,
    shiftState: KeyboardShiftState,
    layer: KeyboardLayer,
    onResizeKeyboard: (Float) -> Unit,
    onChar: (Char) -> Unit,
    onTapKey: (Int) -> Unit,
    onCycleShift: () -> Unit,
    onToggleLayer: () -> Unit,
    onClearAll: () -> Unit,
    onPaste: () -> Unit,
    onSwitchToSystemIme: () -> Unit,
    onDragOffset: (Float, Float) -> Unit,
    onClose: () -> Unit,
    bounds: IntSize = IntSize.Zero
) {
    val upper = shiftState != KeyboardShiftState.OFF
    var panelSize by remember { mutableStateOf(IntSize.Zero) }
    val widthFraction = (0.76f * keyboardScale).coerceIn(0.56f, 0.96f)
    val keyHeight = (33f * keyboardScale).coerceIn(25f, 44f)
    LaunchedEffect(bounds, panelSize, offsetX, offsetY) {
        if (bounds.width <= 0 || bounds.height <= 0 ||
            panelSize.width <= 0 || panelSize.height <= 0
        ) return@LaunchedEffect
        val clampedX = clampBottomPanelX(
            offsetX,
            panelSize.width.toFloat(),
            bounds.width.toFloat()
        )
        val clampedY = clampBottomPanelY(
            offsetY,
            panelSize.height.toFloat(),
            bounds.height.toFloat()
        )
        if (clampedX != offsetX || clampedY != offsetY) {
            onDragOffset(clampedX, clampedY)
        }
    }
    CompositionLocalProvider(LocalKeyboardKeyHeightDp provides keyHeight) {
        Surface(
            color = HudPalette.InkEC,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                // Keep the menu keyboard anchored to the bottom. Its saved Y is upward
                // travel, not the chat bar's top-left Y coordinate.
                .align(Alignment.BottomCenter)
                .offset { IntOffset(offsetX.roundToInt(), -offsetY.roundToInt()) }
                .zIndex(40f)
                .onSizeChanged { panelSize = it }
                .padding(bottom = 8.dp)
                .fillMaxWidth(widthFraction)
                .widthIn(min = 310.dp, max = 660.dp)
                .border(1.dp, HudPalette.Sky66, RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Header: drag handle + quick actions. Keyboard size is a
                // line control on its own row, not +/- pills.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Only the grip drags. A detector on the whole header used to compete
                    // with Clear/Paste/System/Done and could turn a tap into a panel move.
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .panelDrag(
                                offsetX = offsetX,
                                offsetY = offsetY,
                                panelSize = panelSize,
                                bounds = bounds,
                                bottomAnchored = true,
                                onDragTo = onDragOffset
                            )
                    ) {
                        Text(
                            text = "\u283F",
                            color = HudPalette.Slate400,
                            fontSize = 16.sp
                        )
                    }
                    Text(
                        text = "Keyboard",
                        color = HudPalette.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    SmallHudPill("Clear", bgColor = HudPalette.Danger66, textColor = HudPalette.RoseTint, onClick = onClearAll)
                    SmallHudPill("Paste", bgColor = HudPalette.SlateBlue80066, onClick = onPaste)
                    SmallHudPill("System", bgColor = HudPalette.Slate70055, onClick = onSwitchToSystemIme)
                    SmallHudPill("Done", bgColor = HudPalette.EmeraldCC, textColor = Color.Black, onClick = onClose)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Size",
                        color = HudPalette.Slate400,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Slider(
                        value = keyboardScale.coerceIn(0.70f, 1.35f),
                        onValueChange = { onResizeKeyboard(it.coerceIn(0.70f, 1.35f)) },
                        valueRange = 0.70f..1.35f,
                        steps = 6,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(keyboardScale * 100).roundToInt()}%",
                        color = HudPalette.Slate400,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.widthIn(min = 40.dp)
                    )
                }

                if (layer == KeyboardLayer.ALPHA) {
                    // Standard QWERTY: 10 / 10+backspace / 9 / shift+9 / function row.
                    val row1 = if (upper) {
                        listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")")
                    } else {
                        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
                    }
                    KeyRow(row1, onChar)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p").forEach { key ->
                            val ch = if (upper) key.uppercase()[0] else key[0]
                            MiniKeyButton(ch.toString(), Modifier.weight(1f)) { onChar(ch) }
                        }
                        RepeatableKeyButton(
                            label = "\u232B",
                            bgColor = HudPalette.Danger88,
                            modifier = Modifier.weight(1.45f),
                            onRepeat = { onTapKey(KEY_BACKSPACE) }
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").forEach { key ->
                            val ch = if (upper) key.uppercase()[0] else key[0]
                            MiniKeyButton(ch.toString(), Modifier.weight(1f)) { onChar(ch) }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val shiftLabel = when (shiftState) {
                            KeyboardShiftState.OFF -> "\u21E7"
                            KeyboardShiftState.ONCE -> "\u21E7 1"
                            KeyboardShiftState.CAPS_LOCK -> "CAPS"
                        }
                        MiniKeyButton(
                            label = shiftLabel,
                            bgColor = if (upper) HudPalette.SkyCC else HudPalette.Slate70066,
                            textColor = if (upper) Color.Black else HudPalette.TextPrimary,
                            modifier = Modifier.weight(1.45f),
                            onClick = onCycleShift
                        )
                        listOf("z", "x", "c", "v", "b", "n", "m", ",", ".").forEach { key ->
                            val ch = if (upper && key[0].isLetter()) key.uppercase()[0] else key[0]
                            MiniKeyButton(ch.toString(), Modifier.weight(1f)) { onChar(ch) }
                        }
                    }
                } else {
                    // Symbol layer: punctuation, brackets, digits — same
                    // geometry as the letter layer so thumbs stay put.
                    KeyRow(listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")", "0"), onChar)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("-", "/", ":", ";", ".", ",", "?", "!", "+").forEach { key ->
                            MiniKeyButton(key, Modifier.weight(1f)) { onChar(key[0]) }
                        }
                        RepeatableKeyButton(
                            label = "\u232B",
                            bgColor = HudPalette.Danger88,
                            modifier = Modifier.weight(1.45f),
                            onRepeat = { onTapKey(KEY_BACKSPACE) }
                        )
                    }
                    KeyRow(listOf("[", "]", "{", "}", "<", ">", "=", "+", "_", "|", "`", "~"), onChar)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniKeyButton(
                        label = if (layer == KeyboardLayer.ALPHA) "?123" else "ABC",
                        bgColor = HudPalette.SlateBlue80066,
                        modifier = Modifier.weight(1.35f),
                        onClick = onToggleLayer
                    )
                    MiniKeyButton(
                        label = "Esc",
                        bgColor = HudPalette.Slate70066,
                        modifier = Modifier.weight(1.1f),
                        onClick = {
                            onTapKey(KEY_ESCAPE)
                            onClose()
                        }
                    )
                    RepeatableKeyButton(
                        label = "\u2190",
                        bgColor = HudPalette.Slate70066,
                        modifier = Modifier.weight(1f),
                        onRepeat = { onTapKey(KEY_LEFT) }
                    )
                    MiniKeyButton(
                        label = "Space",
                        modifier = Modifier.weight(3.2f),
                        onClick = { onChar(' ') }
                    )
                    RepeatableKeyButton(
                        label = "\u2192",
                        bgColor = HudPalette.Slate70066,
                        modifier = Modifier.weight(1f),
                        onRepeat = { onTapKey(KEY_RIGHT) }
                    )
                    MiniKeyButton(
                        label = "Send",
                        bgColor = HudPalette.EmeraldCC,
                        textColor = Color.Black,
                        icon = Icons.AutoMirrored.Filled.Send,
                        modifier = Modifier.weight(1.55f),
                        onClick = {
                            onTapKey(KEY_ENTER)
                            onClose()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyRow(keys: List<String>, onChar: (Char) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        keys.forEach { key ->
            MiniKeyButton(key, Modifier.weight(1f)) { onChar(key[0]) }
        }
    }
}

@Composable
private fun MiniKeyButton(
    label: String,
    modifier: Modifier = Modifier,
    bgColor: Color = HudPalette.Slate800B3,
    textColor: Color = HudPalette.TextPrimary,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    val keyHeight = LocalKeyboardKeyHeightDp.current
    var pressed by remember { mutableStateOf(false) }
    val onClickStable by rememberUpdatedState(onClick)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(keyHeight.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (pressed) HudPalette.Slate600 else bgColor)
            .border(0.6.dp, HudPalette.Slate4004D, RoundedCornerShape(7.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                    }
                    onClickStable()
                }
            }
    ) {
        if (icon != null) {
            // Icon + label keys (e.g. the green Send key): a paper-plane glyph reads
            // as "send message" instantly where a bare "Enter" did not.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(icon, contentDescription = null, tint = textColor, modifier = Modifier.size(13.dp))
                Text(
                    text = label,
                    color = textColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        } else {
            Text(
                text = label,
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RepeatableKeyButton(
    label: String,
    modifier: Modifier = Modifier,
    bgColor: Color = HudPalette.Slate800B3,
    textColor: Color = HudPalette.TextPrimary,
    onRepeat: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var pressed by remember { mutableStateOf(false) }
    val onRepeatStable by rememberUpdatedState(onRepeat)

    val keyHeight = LocalKeyboardKeyHeightDp.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(keyHeight.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (pressed) HudPalette.Slate600 else bgColor)
            .border(0.6.dp, HudPalette.Slate4004D, RoundedCornerShape(7.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onRepeatStable()
                    val job = scope.launch {
                        delay(340L)
                        while (true) {
                            onRepeatStable()
                            delay(55L)
                        }
                    }
                    waitForUpOrCancellation()
                    job.cancel()
                    pressed = false
                }
            }
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactBarIconBtn(
    icon: ImageVector,
    contentDescription: String,
    bgColor: Color = HudPalette.Slate70066,
    tint: Color = HudPalette.TextPrimary,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(16.dp))
    }
}
