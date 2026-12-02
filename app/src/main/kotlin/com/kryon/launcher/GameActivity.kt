package com.kryon.launcher

import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kryon.launcher.core.runtime.NativeBridge
import kotlin.concurrent.thread

class GameActivity : ComponentActivity() {

    private var jvmStarted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NativeBridge.startLogRedirect()

        val instanceName = intent.getStringExtra(EXTRA_INSTANCE_NAME) ?: "Minecraft"
        val rendererId = intent.getStringExtra(EXTRA_RENDERER_ID) ?: "gl4es"
        val scalePercent = intent.getIntExtra(EXTRA_SCALE_PERCENT, 75).coerceIn(50, 100)
        val workingDir = intent.getStringExtra(EXTRA_WORKING_DIR).orEmpty()
        val jreRoot = intent.getStringExtra(EXTRA_JRE_ROOT).orEmpty()
        val libJliPath = intent.getStringExtra(EXTRA_LIB_JLI_PATH).orEmpty()
        val launchArgs = intent.getStringArrayListExtra(EXTRA_LAUNCH_ARGS).orEmpty()
        val envKeys = intent.getStringArrayListExtra(EXTRA_ENV_KEYS).orEmpty()
        val envValues = intent.getStringArrayListExtra(EXTRA_ENV_VALUES).orEmpty()

        setContent {
            var eglStatus by remember { mutableStateOf("Initializing EGL...") }
            var jvmStatus by remember {
                mutableStateOf(
                    if (libJliPath.isNotBlank()) "Booting JVM ($rendererId @ $scalePercent%)"
                    else "Surface Ready ($rendererId @ $scalePercent%, no JRE)"
                )
            }
            var showControls by remember { mutableStateOf(true) }
            var showConsole by remember { mutableStateOf(false) }
            var activeInputLabel by remember { mutableStateOf("Idle") }
            val consoleLines = remember { mutableStateListOf<String>() }

            LaunchedEffect(Unit) {
                NativeBridge.logLines.collect { line ->
                    if (consoleLines.size >= 120) {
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
                                    // Hardware resolution scaling for potato phones
                                    val w = (width * (scalePercent / 100f)).toInt().coerceAtLeast(640)
                                    val h = (height * (scalePercent / 100f)).toInt().coerceAtLeast(360)
                                    holder.setFixedSize(w, h)
                                    NativeBridge.attachSurface(holder.surface)
                                    val probe = NativeBridge.probeEglSurface()
                                    runOnUiThread { eglStatus = probe }

                                    if (libJliPath.isNotBlank() && launchArgs.isNotEmpty() && !jvmStarted) {
                                        jvmStarted = true
                                        val envMap = envKeys.zip(envValues).toMap()
                                        thread(name = "KryonJvmThread") {
                                            runCatching {
                                                NativeBridge.setEnvironment(envMap)
                                                NativeBridge.launchJvm(workingDir, jreRoot, libJliPath, launchArgs)
                                            }.onSuccess { code ->
                                                runOnUiThread {
                                                    jvmStatus = "JVM exited (code $code) — check Logs"
                                                }
                                            }.onFailure { err ->
                                                runOnUiThread {
                                                    jvmStatus = "JVM error: ${err.message}"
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
                                    NativeBridge.releaseSurface()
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

                // Clean Translucent Top HUD Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = Color(0x9911111B),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            Text(
                                text = "$instanceName • $jvmStatus",
                                color = Color(0xFFCDD6F4),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = activeInputLabel,
                                color = Color(0xFFA6E3A1),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudActionButton(
                            label = if (showConsole) "Hide Logs" else "Logs",
                            onClick = { showConsole = !showConsole }
                        )
                        HudActionButton(
                            label = if (showControls) "Hide Pad" else "Controls",
                            onClick = { showControls = !showControls }
                        )
                        HudActionButton(
                            label = "Exit",
                            containerColor = Color(0xCCF38BA8),
                            contentColor = Color.Black,
                            onClick = { finish() }
                        )
                    }
                }

                // Live Console Drawer
                if (showConsole) {
                    Surface(
                        color = Color(0xE011111B),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth(0.82f)
                            .height(220.dp)
                    ) {
                        LazyColumn(modifier = Modifier.padding(12.dp)) {
                            item {
                                Text(
                                    text = "$eglStatus • ${NativeBridge.bridgeVersion()}",
                                    color = Color(0xFFA6E3A1),
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (consoleLines.isEmpty()) {
                                item {
                                    Text(
                                        text = "Waiting for game output...",
                                        color = Color(0xFFBAC2DE),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            } else {
                                items(consoleLines) { line ->
                                    Text(
                                        text = line,
                                        color = Color(0xFFCDD6F4),
                                        fontFamily = FontFamily.Monospace,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }

                // Holdable Potato-Friendly Virtual Touch Controls (GLFW Key/Mouse Events)
                if (showControls) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HoldTouchKey(
                            label = "W",
                            onPress = {
                                NativeBridge.sendKeyEvent(GLFW_KEY_W, true)
                                activeInputLabel = "Forward (W)"
                            },
                            onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_W, false) }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HoldTouchKey(
                                label = "A",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_A, true)
                                    activeInputLabel = "Left (A)"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_A, false) }
                            )
                            HoldTouchKey(
                                label = "S",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_S, true)
                                    activeInputLabel = "Back (S)"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_S, false) }
                            )
                            HoldTouchKey(
                                label = "D",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_D, true)
                                    activeInputLabel = "Right (D)"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_D, false) }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            HoldTouchKey(
                                label = "Sneak",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_LEFT_SHIFT, true)
                                    activeInputLabel = "Sneak"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_LEFT_SHIFT, false) }
                            )
                            HoldTouchKey(
                                label = "Sprint",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_LEFT_CONTROL, true)
                                    activeInputLabel = "Sprint"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_LEFT_CONTROL, false) }
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HoldTouchKey(
                                label = "Chat",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_T, true)
                                    activeInputLabel = "Chat (T)"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_T, false) }
                            )
                            HoldTouchKey(
                                label = "Inv (E)",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_E, true)
                                    activeInputLabel = "Inventory (E)"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_E, false) }
                            )
                            HoldTouchKey(
                                label = "Esc",
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_ESCAPE, true)
                                    activeInputLabel = "Pause (Esc)"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_ESCAPE, false) }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HoldTouchKey(
                                label = "Attack",
                                onPress = {
                                    NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true)
                                    activeInputLabel = "Attack (LMB)"
                                },
                                onRelease = { NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false) }
                            )
                            HoldTouchKey(
                                label = "Use",
                                onPress = {
                                    NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, true)
                                    activeInputLabel = "Use (RMB)"
                                },
                                onRelease = { NativeBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false) }
                            )
                            HoldTouchKey(
                                label = "Jump",
                                containerColor = Color(0xCC89B4FA),
                                contentColor = Color.Black,
                                onPress = {
                                    NativeBridge.sendKeyEvent(GLFW_KEY_SPACE, true)
                                    activeInputLabel = "Jump (Space)"
                                },
                                onRelease = { NativeBridge.sendKeyEvent(GLFW_KEY_SPACE, false) }
                            )
                        }
                    }
                }
            }
        }

        hideSystemBars()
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
        const val EXTRA_INSTANCE_NAME = "instance_name"
        const val EXTRA_RENDERER_ID = "renderer_id"
        const val EXTRA_SCALE_PERCENT = "scale_percent"
        const val EXTRA_WORKING_DIR = "working_dir"
        const val EXTRA_JRE_ROOT = "jre_root"
        const val EXTRA_LIB_JLI_PATH = "lib_jli_path"
        const val EXTRA_LAUNCH_ARGS = "launch_args"
        const val EXTRA_ENV_KEYS = "env_keys"
        const val EXTRA_ENV_VALUES = "env_values"

        private const val GLFW_KEY_SPACE = 32
        private const val GLFW_KEY_A = 65
        private const val GLFW_KEY_D = 68
        private const val GLFW_KEY_E = 69
        private const val GLFW_KEY_S = 83
        private const val GLFW_KEY_T = 84
        private const val GLFW_KEY_W = 87
        private const val GLFW_KEY_ESCAPE = 256
        private const val GLFW_KEY_LEFT_SHIFT = 340
        private const val GLFW_KEY_LEFT_CONTROL = 341
        private const val GLFW_MOUSE_BUTTON_LEFT = 0
        private const val GLFW_MOUSE_BUTTON_RIGHT = 1
    }
}

@Composable
private fun HoldTouchKey(
    label: String,
    containerColor: Color = Color(0x99313244),
    contentColor: Color = Color(0xFFCDD6F4),
    onPress: () -> Unit,
    onRelease: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val bgColor = if (pressed) Color(0xDDCBA6F7) else containerColor
    val textColor = if (pressed) Color.Black else contentColor

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .widthIn(min = 56.dp)
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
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
    containerColor: Color = Color(0x99313244),
    contentColor: Color = Color(0xFFCDD6F4),
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = containerColor,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = label,
            color = contentColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
