package com.kryon.launcher

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.system.Os
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ControlCamera
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.ui.ControlLayoutStore
import com.movtery.zalithlauncher.bridge.LoggerBridge
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader
import com.movtery.zalithlauncher.bridge.ZLBridge
import com.movtery.zalithlauncher.bridge.ZLNativeInvoker
import com.oracle.dalvik.VMLauncher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.hypot
import kotlin.math.roundToInt

@Serializable
data class PendingLaunchConfig(
    val instanceName: String = "Minecraft",
    val rendererId: String = "gl4es",
    val rendererLibPath: String = "",
    val scalePercent: Int = 75,
    val workingDir: String = "",
    val jreRoot: String = "",
    val libJliPath: String = "",
    val nativeEngineDir: String = "",
    val ldLibraryPath: String = "",
    val relaunchLauncherOnExit: Boolean = false,
    val launchArgs: List<String> = emptyList(),
    val environment: Map<String, String> = emptyMap()
)

class GameActivity : ComponentActivity() {

    private var jvmStarted = false
    private var relaunchOnExit = false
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
            val file = File(configPath)
            if (configPath.isNotBlank() && file.exists()) {
                val decoded = json.decodeFromString<PendingLaunchConfig>(file.readText())
                file.delete()
                decoded
            } else {
                PendingLaunchConfig()
            }
        }.getOrDefault(PendingLaunchConfig())

        relaunchOnExit = config.relaunchLauncherOnExit

        if (config.nativeEngineDir.isNotBlank()) {
            NativeLibraryLoader.configureEngineDir(config.nativeEngineDir)
        }
        val hostBridgeLoaded = NativeLibraryLoader.ensureLoaded()

        setupClipboardBridge()

        val initialLayout = ControlLayoutStore.load(filesDir)

        setContent {
            var layoutConfig by remember { mutableStateOf(initialLayout) }
            var editMode by remember { mutableStateOf(false) }
            var showControls by remember { mutableStateOf(true) }
            var showConsole by remember { mutableStateOf(false) }
            var showChatIme by remember { mutableStateOf(false) }
            var chatDraft by remember { mutableStateOf("") }
            var sneakLocked by remember { mutableStateOf(false) }
            var sprintLocked by remember { mutableStateOf(false) }
            var selectedSlot by remember { mutableIntStateOf(0) }
            var jvmStatus by remember {
                mutableStateOf(
                    when {
                        config.libJliPath.isBlank() -> "Controls Preview (${config.rendererId})"
                        !hostBridgeLoaded -> "Engine missing — check Settings"
                        else -> "${config.instanceName} • Running"
                    }
                )
            }
            val consoleLines = remember { mutableStateListOf<String>() }

            fun appendLog(line: String) {
                runOnUiThread {
                    if (consoleLines.size >= 140) consoleLines.removeAt(0)
                    consoleLines.add(line)
                }
            }

            fun releaseAllKeys() {
                listOf(GLFW_KEY_W, GLFW_KEY_A, GLFW_KEY_S, GLFW_KEY_D, GLFW_KEY_SPACE, GLFW_KEY_LEFT_SHIFT, GLFW_KEY_LEFT_CONTROL).forEach {
                    CallbackBridge.sendKeyPress(it, false)
                }
                CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false)
                CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false)
                sneakLocked = false
                sprintLocked = false
            }

            LaunchedEffect(hostBridgeLoaded) {
                if (hostBridgeLoaded) {
                    runCatching {
                        LoggerBridge.start(File(config.workingDir.ifBlank { filesDir.absolutePath }, "latest_kryon.log").absolutePath)
                        LoggerBridge.setListener { text ->
                            text.lineSequence().filter { it.isNotBlank() }.forEach(::appendLog)
                        }
                        ZLNativeInvoker.sExitListener = ZLNativeInvoker.ExitListener { code, isSignal ->
                            appendLog("JVM exited (code=$code, signal=$isSignal)")
                            runOnUiThread {
                                jvmStatus = "Exited ($code)"
                                showConsole = true
                            }
                        }
                    }
                } else {
                    appendLog("Host engine (libpojavexec.so) not found in ${config.nativeEngineDir}. Run 1-Tap Engine Setup.")
                }
            }

            val scalePercent = config.scalePercent.coerceIn(50, 100)

            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    val w = (width * (scalePercent / 100f)).toInt().coerceAtLeast(640)
                                    val h = (height * (scalePercent / 100f)).toInt().coerceAtLeast(360)
                                    holder.setFixedSize(w, h)

                                    if (hostBridgeLoaded) {
                                        runCatching {
                                            ZLBridge.setupBridgeWindow(holder.surface)
                                            CallbackBridge.windowWidth = w
                                            CallbackBridge.windowHeight = h
                                            CallbackBridge.physicalWidth = width
                                            CallbackBridge.physicalHeight = height
                                            CallbackBridge.nativeSendScreenSize(w, h)
                                        }.onFailure { err ->
                                            appendLog("Surface setup failed: ${err.message}")
                                        }
                                    }

                                    if (hostBridgeLoaded && config.libJliPath.isNotBlank() && config.launchArgs.isNotEmpty() && !jvmStarted) {
                                        jvmStarted = true
                                        thread(name = "KryonJvmThread") {
                                            bootJvmThroughZalithBridge(config, w, h, ::appendLog) { exitCode ->
                                                runOnUiThread {
                                                    jvmStatus = "Exited ($exitCode)"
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
                                ) {
                                    if (hostBridgeLoaded) {
                                        val w = (width * (scalePercent / 100f)).toInt().coerceAtLeast(640)
                                        val h = (height * (scalePercent / 100f)).toInt().coerceAtLeast(360)
                                        CallbackBridge.windowWidth = w
                                        CallbackBridge.windowHeight = h
                                        CallbackBridge.physicalWidth = width
                                        CallbackBridge.physicalHeight = height
                                        runCatching { CallbackBridge.nativeSendScreenSize(w, h) }
                                    }
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    releaseAllKeys()
                                    if (hostBridgeLoaded) {
                                        runCatching { ZLBridge.releaseBridgeWindow() }
                                    }
                                }
                            })
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(editMode) {
                            if (!editMode) {
                                detectDragGestures { _, dragAmount ->
                                    CallbackBridge.sendCursorDelta(dragAmount.x, dragAmount.y)
                                }
                            }
                        }
                )

                // Bedrock Top-Center 3 Icon Cluster (Camera F5 | Chat IME | Pause Menu)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BedrockSquareIconBtn(
                        icon = Icons.Default.Videocam,
                        contentDescription = "Camera F5",
                        alpha = layoutConfig.opacity
                    ) {
                        CallbackBridge.sendKeyPress(GLFW_KEY_F5, true)
                        CallbackBridge.sendKeyPress(GLFW_KEY_F5, false)
                    }
                    BedrockSquareIconBtn(
                        icon = Icons.Default.ChatBubbleOutline,
                        contentDescription = "Chat",
                        alpha = layoutConfig.opacity
                    ) {
                        CallbackBridge.sendKeyPress(GLFW_KEY_T, true)
                        CallbackBridge.sendKeyPress(GLFW_KEY_T, false)
                        showChatIme = !showChatIme
                    }
                    BedrockSquareIconBtn(
                        icon = Icons.Default.Menu,
                        contentDescription = "Pause",
                        alpha = layoutConfig.opacity
                    ) {
                        CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, true)
                        CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, false)
                    }
                }

                // Compact Top-Right Utility Strip
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallHudPill(if (editMode) "Done Edit" else "Edit Controls") {
                        releaseAllKeys()
                        if (editMode) ControlLayoutStore.save(filesDir, layoutConfig)
                        editMode = !editMode
                    }
                    SmallHudPill(if (showConsole) "Hide Logs" else "Logs") {
                        showConsole = !showConsole
                    }
                    SmallHudPill(if (showControls) "Hide Pad" else "Show Pad") {
                        releaseAllKeys()
                        showControls = !showControls
                    }
                    SmallHudPill(
                        label = "Exit",
                        bgColor = Color(0xCCFB7185),
                        textColor = Color.Black
                    ) {
                        exitToLauncher()
                    }
                }

                // Compact Status Chip Top-Left
                Surface(
                    color = Color(0x880B0D14),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 10.dp, start = 12.dp)
                ) {
                    Text(
                        text = jvmStatus,
                        color = Color(0xFFE2E8F0),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                // Android Soft Keyboard Chat Input Overlay
                if (showChatIme) {
                    Surface(
                        color = Color(0xDD0B0D14),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 60.dp)
                            .fillMaxWidth(0.58f)
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = chatDraft,
                                onValueChange = { chatDraft = it },
                                placeholder = { Text("Type chat or /command...") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = {
                                    chatDraft.forEach { CallbackBridge.sendChar(it) }
                                    CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
                                    CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
                                    chatDraft = ""
                                    showChatIme = false
                                }),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            Button(onClick = {
                                chatDraft.forEach { CallbackBridge.sendChar(it) }
                                CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
                                CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
                                chatDraft = ""
                                showChatIme = false
                            }) { Text("Send") }
                        }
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
                            .height(220.dp)
                            .border(1.dp, Color(0x66B794F6), RoundedCornerShape(14.dp))
                    ) {
                        LazyColumn(modifier = Modifier.padding(12.dp)) {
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

                // Control Layout Customizer Panel
                if (editMode) {
                    Surface(
                        color = Color(0xE6131724),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(0.55f)
                            .border(1.dp, Color(0x8838BDF8), RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Drag Controls to Reposition",
                                color = Color(0xFFF1F5F9),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Size: ${(layoutConfig.buttonScale * 100).roundToInt()}%",
                                color = Color(0xFFA8B3CF),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Slider(
                                value = layoutConfig.buttonScale,
                                onValueChange = { layoutConfig = layoutConfig.copy(buttonScale = it) },
                                valueRange = 0.7f..1.4f
                            )
                            Text(
                                text = "Opacity: ${(layoutConfig.opacity * 100).roundToInt()}%",
                                color = Color(0xFFA8B3CF),
                                style = MaterialTheme.typography.labelSmall
                            )
                            Slider(
                                value = layoutConfig.opacity,
                                onValueChange = { layoutConfig = layoutConfig.copy(opacity = it) },
                                valueRange = 0.3f..1.0f
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { layoutConfig = layoutConfig.copy(leftHanded = !layoutConfig.leftHanded) },
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (layoutConfig.leftHanded) "Left-Handed" else "Right-Handed") }
                                OutlinedButton(
                                    onClick = { layoutConfig = ControlLayoutConfig() },
                                    modifier = Modifier.weight(1f)
                                ) { Text("Reset") }
                            }
                            Button(
                                onClick = {
                                    ControlLayoutStore.save(filesDir, layoutConfig)
                                    editMode = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Save Layout") }
                        }
                    }
                }

                // Bedrock-Style Controls Overlay
                if (showControls) {
                    val stickAlignment = if (layoutConfig.leftHanded) Alignment.BottomEnd else Alignment.BottomStart
                    val actionsAlignment = if (layoutConfig.leftHanded) Alignment.BottomStart else Alignment.BottomEnd

                    // 1. Bedrock Translucent Rounded-Square Joystick
                    Box(
                        modifier = Modifier
                            .align(stickAlignment)
                            .offset {
                                IntOffset(
                                    layoutConfig.joystickOffsetX.roundToInt(),
                                    layoutConfig.joystickOffsetY.roundToInt()
                                )
                            }
                            .padding(24.dp)
                            .alpha(layoutConfig.opacity)
                            .then(
                                if (editMode) {
                                    Modifier.pointerInput("dragStick") {
                                        detectDragGestures { _, dragAmount ->
                                            layoutConfig = layoutConfig.copy(
                                                joystickOffsetX = layoutConfig.joystickOffsetX + dragAmount.x,
                                                joystickOffsetY = layoutConfig.joystickOffsetY + dragAmount.y
                                            )
                                        }
                                    }
                                } else Modifier
                            )
                    ) {
                        BedrockJoystickPad(
                            size = (128 * layoutConfig.buttonScale).dp,
                            editMode = editMode
                        )
                    }

                    // 2. Bedrock Bottom-Center 9-Slot Hotbar + Bag (...)
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset { IntOffset(0, layoutConfig.hotbarOffsetY.roundToInt()) }
                            .padding(bottom = 10.dp)
                            .alpha(layoutConfig.opacity)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x991E222D))
                            .border(1.5.dp, Color(0x88475569), RoundedCornerShape(8.dp))
                            .then(
                                if (editMode) {
                                    Modifier.pointerInput("dragHotbar") {
                                        detectDragGestures { _, dragAmount ->
                                            layoutConfig = layoutConfig.copy(
                                                hotbarOffsetY = layoutConfig.hotbarOffsetY + dragAmount.y
                                            )
                                        }
                                    }
                                } else Modifier
                            )
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        for (slot in 0..8) {
                            val isSelected = selectedSlot == slot
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size((32 * layoutConfig.buttonScale).dp)
                                    .background(if (isSelected) Color(0x55FFFFFF) else Color(0x440B0D14))
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) Color.White else Color(0x5564748B)
                                    )
                                    .clickable(enabled = !editMode) {
                                        selectedSlot = slot
                                        val key = GLFW_KEY_1 + slot
                                        CallbackBridge.sendKeyPress(key, true)
                                        CallbackBridge.sendKeyPress(key, false)
                                    }
                            ) {
                                Text(
                                    text = "${slot + 1}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        // Inventory "..." button like Bedrock Pocket UI
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size((32 * layoutConfig.buttonScale).dp)
                                .background(Color(0x661C2235))
                                .border(1.dp, Color(0x8864748B))
                                .clickable(enabled = !editMode) {
                                    CallbackBridge.sendKeyPress(GLFW_KEY_E, true)
                                    CallbackBridge.sendKeyPress(GLFW_KEY_E, false)
                                }
                        ) {
                            Icon(
                                Icons.Default.MoreHoriz,
                                contentDescription = "Inventory",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // 3. Bedrock Right Action Cluster (Sprint >>, Attack Sword, Jump Up, Crouch Down, Place +)
                    Row(
                        modifier = Modifier
                            .align(actionsAlignment)
                            .offset {
                                IntOffset(
                                    layoutConfig.actionsOffsetX.roundToInt(),
                                    layoutConfig.actionsOffsetY.roundToInt()
                                )
                            }
                            .padding(20.dp)
                            .alpha(layoutConfig.opacity)
                            .then(
                                if (editMode) {
                                    Modifier.pointerInput("dragActions") {
                                        detectDragGestures { _, dragAmount ->
                                            layoutConfig = layoutConfig.copy(
                                                actionsOffsetX = layoutConfig.actionsOffsetX + dragAmount.x,
                                                actionsOffsetY = layoutConfig.actionsOffsetY + dragAmount.y
                                            )
                                        }
                                    }
                                } else Modifier
                            ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        val btnSize = (54 * layoutConfig.buttonScale).dp

                        // Inner column: Sprint (>>) + Attack (Sword)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(bottom = 18.dp)
                        ) {
                            BedrockSquareAction(
                                icon = Icons.Default.DoubleArrow,
                                label = "Sprint",
                                size = btnSize,
                                active = sprintLocked,
                                enabled = !editMode,
                                onTapToggle = {
                                    sprintLocked = !sprintLocked
                                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, sprintLocked)
                                }
                            )
                            BedrockHoldAction(
                                icon = Icons.Default.SportsEsports,
                                label = "Hit",
                                size = btnSize,
                                enabled = !editMode,
                                onPress = { CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true) },
                                onRelease = { CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false) }
                            )
                        }

                        // Outer column: Jump (Up) + Sneak (Down) + Use/Place (+)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            BedrockHoldAction(
                                icon = Icons.Default.ArrowUpward,
                                label = "Jump",
                                size = btnSize,
                                enabled = !editMode,
                                onPress = { CallbackBridge.sendKeyPress(GLFW_KEY_SPACE, true) },
                                onRelease = { CallbackBridge.sendKeyPress(GLFW_KEY_SPACE, false) }
                            )
                            BedrockSquareAction(
                                icon = Icons.Default.ArrowDownward,
                                label = "Crouch",
                                size = btnSize,
                                active = sneakLocked,
                                enabled = !editMode,
                                onTapToggle = {
                                    sneakLocked = !sneakLocked
                                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, sneakLocked)
                                }
                            )
                            BedrockHoldAction(
                                icon = Icons.Default.ControlCamera,
                                label = "Use",
                                size = btnSize,
                                enabled = !editMode,
                                onPress = { CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, true) },
                                onRelease = { CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false) }
                            )
                        }
                    }
                }
            }
        }

        window.decorView.post {
            runCatching { hideSystemBars() }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val glfwCode = mapAndroidKeyToGlfw(event.keyCode)
        if (glfwCode != null) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    CallbackBridge.sendKeyPress(glfwCode, true)
                }
                KeyEvent.ACTION_UP -> CallbackBridge.sendKeyPress(glfwCode, false)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun setupClipboardBridge() {
        ZLNativeInvoker.sClipboardHandler = object : ZLNativeInvoker.ClipboardBridgeHandler {
            override fun getClipboardText(): String {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                return cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            }

            override fun setClipboardText(text: String) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("KryonLauncher", text))
            }
        }
    }

    private fun bootJvmThroughZalithBridge(
        config: PendingLaunchConfig,
        width: Int,
        height: Int,
        log: (String) -> Unit,
        onFinished: (Int) -> Unit
    ) {
        runCatching {
            ZLBridge.setLdLibraryPath(config.ldLibraryPath)

            config.environment.forEach { (k, v) ->
                runCatching { Os.setenv(k, v, true) }
            }
            runCatching { Os.setenv("AWTSTUB_WIDTH", width.toString(), true) }
            runCatching { Os.setenv("AWTSTUB_HEIGHT", height.toString(), true) }
            runCatching { Os.setenv("DALVIK_JAVAVM", ZLBridge.getJavaVMPointer().toString(), true) }
            runCatching { Os.setenv("DALVIK_APPLICATION", ZLBridge.jObjectToString(applicationContext), true) }

            // Dlopen JRE shared libs inside host namespace
            if (config.jreRoot.isNotBlank()) {
                File(config.jreRoot).walkTopDown()
                    .filter { it.isFile && it.name.endsWith(".so") }
                    .forEach { so -> ZLBridge.dlopen(so.absolutePath) }
            }
            if (config.nativeEngineDir.isNotBlank()) {
                val openAl = File(config.nativeEngineDir, "libopenal.so")
                if (openAl.exists()) ZLBridge.dlopen(openAl.absolutePath)
            }
            if (config.rendererLibPath.isNotBlank()) {
                ZLBridge.dlopen(config.rendererLibPath)
            }

            ZLBridge.setupExitMethod(applicationContext)
            ZLBridge.initializeGameExitHook()
            if (config.workingDir.isNotBlank()) {
                ZLBridge.chdir(config.workingDir)
            }

            log("Launching JVM with ${config.launchArgs.size} arguments...")
            val code = VMLauncher.launchJVM(config.launchArgs.toTypedArray())
            log("VMLauncher returned code $code")
            onFinished(code)
        }.onFailure { err ->
            log("Boot exception: ${err.stackTraceToString()}")
            onFinished(-1)
        }
    }

    private fun exitToLauncher() {
        if (relaunchOnExit) {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
        }
        finish()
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

    private fun mapAndroidKeyToGlfw(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_W -> GLFW_KEY_W
        KeyEvent.KEYCODE_A -> GLFW_KEY_A
        KeyEvent.KEYCODE_S -> GLFW_KEY_S
        KeyEvent.KEYCODE_D -> GLFW_KEY_D
        KeyEvent.KEYCODE_SPACE -> GLFW_KEY_SPACE
        KeyEvent.KEYCODE_SHIFT_LEFT -> GLFW_KEY_LEFT_SHIFT
        KeyEvent.KEYCODE_CTRL_LEFT -> GLFW_KEY_LEFT_CONTROL
        KeyEvent.KEYCODE_E -> GLFW_KEY_E
        KeyEvent.KEYCODE_T -> GLFW_KEY_T
        KeyEvent.KEYCODE_ESCAPE -> GLFW_KEY_ESCAPE
        KeyEvent.KEYCODE_ENTER -> GLFW_KEY_ENTER
        else -> null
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
        private const val GLFW_KEY_ENTER = 257
        private const val GLFW_KEY_F5 = 294
        private const val GLFW_KEY_LEFT_SHIFT = 340
        private const val GLFW_KEY_LEFT_CONTROL = 341
        private const val GLFW_MOUSE_BUTTON_LEFT = 0
        private const val GLFW_MOUSE_BUTTON_RIGHT = 1
    }
}

/**
 * Bedrock-style rounded-square virtual joystick pad.
 * Emits key events ONLY on direction state transitions and animates the thumb via graphicsLayer.
 */
@Composable
private fun BedrockJoystickPad(
    size: Dp,
    editMode: Boolean
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { (size / 2).toPx() }
    val knobSize = size * 0.42f
    val knobRadiusPx = with(density) { (knobSize / 2).toPx() }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var activeMask by remember { mutableIntStateOf(0) }

    fun applyMask(newMask: Int) {
        if (newMask == activeMask) return
        val diff = newMask xor activeMask
        if ((diff and 1) != 0) CallbackBridge.sendKeyPress(65 + 22, (newMask and 1) != 0) // W=87
        if ((diff and 2) != 0) CallbackBridge.sendKeyPress(65, (newMask and 2) != 0)      // A=65
        if ((diff and 4) != 0) CallbackBridge.sendKeyPress(83, (newMask and 4) != 0)      // S=83
        if ((diff and 8) != 0) CallbackBridge.sendKeyPress(68, (newMask and 8) != 0)      // D=68
        if ((diff and 16) != 0) CallbackBridge.sendKeyPress(341, (newMask and 16) != 0)   // Sprint Ctrl=341
        activeMask = newMask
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
        val dz = 0.25f
        var mask = 0
        if (ny < -dz) mask = mask or 1
        if (nx < -dz) mask = mask or 2
        if (ny > dz) mask = mask or 4
        if (nx > dz) mask = mask or 8
        if ((dist / maxMove) > 0.85f && (mask and 1) != 0) mask = mask or 16
        applyMask(mask)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x551E222D))
            .border(2.dp, Color(0x8894A3B8), RoundedCornerShape(18.dp))
            .then(
                if (!editMode) {
                    Modifier.pointerInput("stick") {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            updateFromPos(down.position)
                            drag(down.id) { change ->
                                change.consume()
                                updateFromPos(change.position)
                            }
                            knobOffset = Offset.Zero
                            applyMask(0)
                        }
                    }
                } else Modifier
            )
    ) {
        Box(
            modifier = Modifier
                .size(knobSize)
                .graphicsLayer {
                    translationX = knobOffset.x
                    translationY = knobOffset.y
                }
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xAA334155))
                .border(2.dp, Color(0xCCE2E8F0), RoundedCornerShape(12.dp))
        )
    }
}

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
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) Color(0xCC38BDF8) else Color(0x771E222D))
            .border(2.dp, if (pressed) Color.White else Color(0x8894A3B8), RoundedCornerShape(10.dp))
            .then(
                if (enabled) {
                    Modifier.pointerInput(label) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            pressed = true
                            onPress()
                            waitForUpOrCancellation()
                            pressed = false
                            onRelease()
                        }
                    }
                } else Modifier
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (pressed) Color.Black else Color.White,
            modifier = Modifier.size(size * 0.48f)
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
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) Color(0xCC34D399) else Color(0x771E222D))
            .border(2.dp, if (active) Color.White else Color(0x8894A3B8), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onTapToggle)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color.Black else Color.White,
            modifier = Modifier.size(size * 0.48f)
        )
    }
}

@Composable
private fun BedrockSquareIconBtn(
    icon: ImageVector,
    contentDescription: String,
    alpha: Float,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .alpha(alpha)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x881E222D))
            .border(1.5.dp, Color(0x8894A3B8), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SmallHudPill(
    label: String,
    bgColor: Color = Color(0x99131724),
    textColor: Color = Color(0xFFF1F5F9),
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.border(1.dp, Color(0x5564748B), RoundedCornerShape(8.dp))
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        )
    }
}
