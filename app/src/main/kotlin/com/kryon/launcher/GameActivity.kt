package com.kryon.launcher

import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kryon.launcher.core.runtime.NativeBridge
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.hypot

@Serializable
data class PendingLaunchConfig(
    val instanceName: String = "Minecraft",
    val rendererId: String = "gl4es",
    val scalePercent: Int = 75,
    val workingDir: String = "",
    val jreRoot: String = "",
    val libJliPath: String = "",
    val launchArgs: List<String> = emptyList(),
    val environment: Map<String, String> = emptyMap()
)

class GameActivity : ComponentActivity() {

    private var jvmStarted = false
    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                File(filesDir, "last_game_crash.txt").writeText(
                    "Thread ${t.name}: ${e.stackTraceToString()}"
                )
            }
            previousHandler?.uncaughtException(t, e)
        }

        val configPath = intent.getStringExtra(EXTRA_CONFIG_PATH).orEmpty()
        val config = runCatching {
            if (configPath.isNotBlank() && File(configPath).exists()) {
                json.decodeFromString<PendingLaunchConfig>(File(configPath).readText())
            } else {
                PendingLaunchConfig()
            }
        }.getOrDefault(PendingLaunchConfig())

        val instanceName = config.instanceName
        val rendererId = config.rendererId
        val scalePercent = config.scalePercent.coerceIn(50, 100)
        val workingDir = config.workingDir
        val jreRoot = config.jreRoot
        val libJliPath = config.libJliPath
        val launchArgs = config.launchArgs
        val envMap = config.environment

        runCatching { NativeBridge.startLogRedirect() }

        setContent {
            var eglStatus by remember { mutableStateOf("Initializing EGL...") }
            var jvmStatus by remember {
                mutableStateOf(
                    if (libJliPath.isNotBlank()) "Running ($rendererId @ $scalePercent%)"
                    else "Touch Preview ($rendererId @ $scalePercent%)"
                )
            }
            var showControls by remember { mutableStateOf(true) }
            var useJoystick by remember { mutableStateOf(true) }
            var sneakLocked by remember { mutableStateOf(false) }
            var selectedSlot by remember { mutableIntStateOf(0) }
            var showConsole by remember { mutableStateOf(false) }
            var activeInputLabel by remember { mutableStateOf("Touch & drag to look") }
            val consoleLines = remember { mutableStateListOf<String>() }

            LaunchedEffect(Unit) {
                NativeBridge.logLines.collect { line ->
                    if (consoleLines.size >= 140) {
                        consoleLines.removeAt(0)
                    }
                    consoleLines.add(line)
                }
            }

            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    runCatching {
                                        val w = (width * (scalePercent / 100f)).toInt().coerceAtLeast(640)
                                        val h = (height * (scalePercent / 100f)).toInt().coerceAtLeast(360)
                                        holder.setFixedSize(w, h)
                                        NativeBridge.attachSurface(holder.surface)
                                        val probe = NativeBridge.probeEglSurface()
                                        runOnUiThread { eglStatus = probe }
                                    }.onFailure { err ->
                                        runOnUiThread { eglStatus = "Surface error: ${err.message}" }
                                    }

                                    if (libJliPath.isNotBlank() && launchArgs.isNotEmpty() && !jvmStarted) {
                                        jvmStarted = true
                                        thread(name = "KryonJvmThread") {
                                            runCatching {
                                                NativeBridge.setEnvironment(envMap)
                                                NativeBridge.launchJvm(workingDir, jreRoot, libJliPath, launchArgs)
                                            }.onSuccess { code ->
                                                runOnUiThread {
                                                    jvmStatus = "JVM exited (code $code)"
                                                    showConsole = true
                                                }
                                            }.onFailure { err ->
                                                runOnUiThread {
                                                    jvmStatus = "JVM error: ${err.message}"
                                                    showConsole = true
                                                }
                                            }
                                        }
                                    }
                                }

                                override fun surfaceChanged(
                                    holder: SurfaceHolder,
                                    format: Int,
                                    width: Int,
                                    height: Int
                                ) = Unit

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    runCatching { NativeBridge.releaseSurface() }
                                }
                            })
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures { _, dragAmount ->
                                NativeBridge.sendCursorDelta(dragAmount.x, dragAmount.y)
                                activeInputLabel = "Look Δ(${dragAmount.x.toInt()}, ${dragAmount.y.toInt()})"
                            }
                        }
                )

                // Futuristic Translucent Top Gaming Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color(0xAA0B0D14),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.border(1.dp, Color(0x5538BDF8), RoundedCornerShape(12.dp))
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            Text(
                                text = "$instanceName • $jvmStatus",
                                color = Color(0xFFF1F5F9),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeInputLabel,
                                color = Color(0xFF34D399),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HudActionButton("Bag") {
                            NativeBridge.sendKeyEvent(GLFW_KEY_E, true)
                            NativeBridge.sendKeyEvent(GLFW_KEY_E, false)
                            activeInputLabel = "Inventory (E)"
                        }
                        HudActionButton("Chat") {
                            NativeBridge.sendKeyEvent(GLFW_KEY_T, true)
                            NativeBridge.sendKeyEvent(GLFW_KEY_T, false)
                            activeInputLabel = "Chat (T)"
                        }
                        HudActionButton("F5") {
                            NativeBridge.sendKeyEvent(GLFW_KEY_F5, true)
                            NativeBridge.sendKeyEvent(GLFW_KEY_F5, false)
                            activeInputLabel = "Camera View (F5)"
                        }
                        HudActionButton("Esc") {
                            NativeBridge.sendKeyEvent(GLFW_KEY_ESCAPE, true)
                            NativeBridge.sendKeyEvent(GLFW_KEY_ESCAPE, false)
                            activeInputLabel = "Pause Menu"
                        }
                        HudActionButton(if (useJoystick) "D-Pad" else "Stick") {
                            useJoystick = !useJoystick
                        }
                        HudActionButton(if (showConsole) "Hide Logs" else "Logs") {
                            showConsole = !showConsole
                        }
                        HudActionButton(if (showControls) "Hide HUD" else "HUD") {
                            showControls = !showControls
                        }
                        HudActionButton(
                            label = "Exit",
                            containerColor = Color(0xCCFB7185),
                            contentColor = Color.Black
                        ) { finish() }
                    }
                }

                // Live Console Drawer
                if (showConsole) {
                    Surface(
                        color = Color(0xE80B0D14),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(0.84f)
                            .height(230.dp)
                            .border(1.dp, Color(0x66B794F6), RoundedCornerShape(14.dp))
                    ) {
                        LazyColumn(modifier = Modifier.padding(12.dp)) {
                            item {
                                Text(
                                    text = "$eglStatus • ${NativeBridge.bridgeVersion()}",
                                    color = Color(0xFF34D399),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (consoleLines.isEmpty()) {
                                item {
                                    Text(
                                        text = "Waiting for JVM / Minecraft output...",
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

                // Bedrock-Style Ergonomic Touch Controls
                if (showControls) {
                    // Left Side: Smooth Analog Joystick (or Classic D-Pad)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 24.dp, bottom = 22.dp)
                    ) {
                        if (useJoystick) {
                            VirtualThumbstick(
                                size = 136.dp,
                                onDirectionChange = { w, a, s, d, sprint ->
                                    NativeBridge.sendKeyEvent(GLFW_KEY_W, w)
                                    NativeBridge.sendKeyEvent(GLFW_KEY_A, a)
                                    NativeBridge.sendKeyEvent(GLFW_KEY_S, s)
                                    NativeBridge.sendKeyEvent(GLFW_KEY_D, d)
                                    NativeBridge.sendKeyEvent(GLFW_KEY_LEFT_CONTROL, sprint)
                                    val dirs = buildList {
                                        if (w) add("W")
                                        if (a) add("A")
                                        if (s) add("S")
                                        if (d) add("D")
                                    }.joinToString("+")
                                    activeInputLabel = when {
                                        dirs.isEmpty() -> "Idle"
                                        sprint -> "Sprint ($dirs)"
                                        else -> "Move ($dirs)"
                                    }
                                }
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                HoldTouchKey(
                                    label = "▲",
                                    onPress = {
                                        NativeBridge.sendKeyEvent(GLFW_KEY_W, true)
                                        activeInputLabel = "Forward"
                                    },
                                    onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_W, false) }
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    HoldTouchKey(
                                        label = "◀",
                                        onPress = {
                                            NativeBridge.sendKeyEvent(GLFW_KEY_A, true)
                                            activeInputLabel = "Left"
                                        },
                                        onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_A, false) }
                                    )
                                    HoldTouchKey(
                                        label = "▼",
                                        onPress = {
                                            NativeBridge.sendKeyEvent(GLFW_KEY_S, true)
                                            activeInputLabel = "Back"
                                        },
                                        onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_S, false) }
                                    )
                                    HoldTouchKey(
                                        label = "▶",
                                        onPress = {
                                            NativeBridge.sendKeyEvent(GLFW_KEY_D, true)
                                            activeInputLabel = "Right"
                                        },
                                        onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_D, false) }
                                    )
                                }
                            }
                        }
                    }

                    // Bottom-Center 9-Slot Quick Hotbar (1–9)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x990B0D14))
                            .border(1.dp, Color(0x4438BDF8), RoundedCornerShape(12.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (slot in 0..8) {
                            val isSelected = selectedSlot == slot
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) Color(0x9938BDF8) else Color(0x441C2235))
                                    .clickable {
                                        selectedSlot = slot
                                        val key = GLFW_KEY_1 + slot
                                        NativeBridge.sendKeyEvent(key, true)
                                        NativeBridge.sendKeyEvent(key, false)
                                        activeInputLabel = "Hotbar Slot ${slot + 1}"
                                    }
                            ) {
                                Text(
                                    text = "${slot + 1}",
                                    color = if (isSelected) Color.Black else Color(0xFFE2E8F0),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Right Side: Ergonomic Thumb Arc (Attack / Use / Sneak Lock / Jump)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 24.dp, bottom = 22.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            HoldTouchKey(
                                label = "MINE",
                                containerColor = Color(0xAA1C2235),
                                onPress = {
                                    NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true)
                                    activeInputLabel = "Mining / Attack"
                                },
                                onRelease = { NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false) }
                            )
                            HoldTouchKey(
                                label = "USE",
                                containerColor = Color(0xAA1C2235),
                                onPress = {
                                    NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, true)
                                    activeInputLabel = "Place / Use"
                                },
                                onRelease = { NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false) }
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    sneakLocked = !sneakLocked
                                    NativeBridge.sendKeyEvent(GLFW_KEY_LEFT_SHIFT, sneakLocked)
                                    activeInputLabel = if (sneakLocked) "Crouch Locked" else "Standing"
                                },
                                shape = CircleShape,
                                color = if (sneakLocked) Color(0xCC34D399) else Color(0xAA1C2235),
                                modifier = Modifier
                                    .size(54.dp)
                                    .border(1.dp, Color(0x66B794F6), CircleShape)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (sneakLocked) "CROUCH" else "SNEAK",
                                        color = if (sneakLocked) Color.Black else Color(0xFFF1F5F9),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Big Primary Jump Circle
                            var jumpPressed by remember { mutableStateOf(false) }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(if (jumpPressed) Color(0xFF38BDF8) else Color(0xBB38BDF8))
                                    .border(2.dp, Color(0xFFE0F2FE), CircleShape)
                                    .pointerInput("jump") {
                                        awaitEachGesture {
                                            awaitFirstDown(requireUnconsumed = false)
                                            jumpPressed = true
                                            NativeBridge.sendKeyEvent(GLFW_KEY_SPACE, true)
                                            activeInputLabel = "Jump"
                                            waitForUpOrCancellation()
                                            jumpPressed = false
                                            NativeBridge.sendKeyEvent(GLFW_KEY_SPACE, false)
                                        }
                                    }
                            ) {
                                Text(
                                    text = "JUMP",
                                    color = Color.Black,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }

        window.decorView.post {
            runCatching { hideSystemBars() }
        }
    }

    private fun hideSystemBars() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                )
        }
    }

    companion object {
        const val EXTRA_CONFIG_PATH = "config_path"

        private const val GLFW_KEY_SPACE = 32
        private const val GLFW_KEY_1 = 49
        private const val GLFW_KEY_A = 65
        private const val GLFW_KEY_D = 68
        private const val GLFW_KEY_E = 69
        private const val GLFW_KEY_S = 83
        private const val GLFW_KEY_T = 84
        private const val GLFW_KEY_W = 87
        private const val GLFW_KEY_ESCAPE = 256
        private const val GLFW_KEY_F5 = 294
        private const val GLFW_KEY_LEFT_SHIFT = 340
        private const val GLFW_KEY_LEFT_CONTROL = 341
        private const val GLFW_MOUSE_BUTTON_LEFT = 0
        private const val GLFW_MOUSE_BUTTON_RIGHT = 1
    }
}

@Composable
private fun VirtualThumbstick(
    size: Dp,
    onDirectionChange: (w: Boolean, a: Boolean, s: Boolean, d: Boolean, sprint: Boolean) -> Unit
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { (size / 2).toPx() }
    val knobRadiusPx = radiusPx * 0.38f
    var knobOffset by remember { mutableStateOf(Offset.Zero) }

    fun updateKnob(rawOffset: Offset) {
        val center = Offset(radiusPx, radiusPx)
        val delta = rawOffset - center
        val dist = hypot(delta.x, delta.y)
        val maxMove = radiusPx - knobRadiusPx
        val clamped = if (dist > maxMove && dist > 0f) {
            delta * (maxMove / dist)
        } else {
            delta
        }
        knobOffset = clamped

        val normX = clamped.x / maxMove
        val normY = clamped.y / maxMove
        val deadzone = 0.25f
        val w = normY < -deadzone
        val s = normY > deadzone
        val a = normX < -deadzone
        val d = normX > deadzone
        val sprint = (dist / maxMove) > 0.85f && w
        onDirectionChange(w, a, s, d, sprint)
    }

    Box(
        modifier = Modifier
            .size(size)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    updateKnob(down.position)
                    drag(down.id) { change ->
                        change.consume()
                        updateKnob(change.position)
                    }
                    knobOffset = Offset.Zero
                    onDirectionChange(false, false, false, false, false)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            drawCircle(
                color = Color(0x550B0D14),
                radius = radiusPx,
                center = center
            )
            drawCircle(
                color = Color(0x8838BDF8),
                radius = radiusPx - 2f,
                center = center,
                style = Stroke(width = 3f)
            )
            drawCircle(
                color = Color(0xCC38BDF8),
                radius = knobRadiusPx,
                center = center + knobOffset
            )
            drawCircle(
                color = Color(0xFFFFFFFF),
                radius = knobRadiusPx * 0.45f,
                center = center + knobOffset
            )
        }
    }
}

@Composable
private fun HoldTouchKey(
    label: String,
    containerColor: Color = Color(0xAA1C2235),
    contentColor: Color = Color(0xFFF1F5F9),
    onPress: () -> Unit,
    onRelease: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val bgColor = if (pressed) Color(0xDDB794F6) else containerColor
    val textColor = if (pressed) Color.Black else contentColor

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(min = 58.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(1.dp, Color(0x5538BDF8), RoundedCornerShape(14.dp))
            .pointerInput(label) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onPress()
                    waitForUpOrCancellation()
                    pressed = false
                    onRelease()
                }
            }
            .padding(horizontal = 14.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun HudActionButton(
    label: String,
    containerColor: Color = Color(0xAA131724),
    contentColor: Color = Color(0xFFF1F5F9),
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = containerColor,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.border(1.dp, Color(0x443B435E), RoundedCornerShape(10.dp))
    ) {
        Text(
            text = label,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }
}
