package com.kryon.launcher

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.system.Os
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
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
import androidx.compose.foundation.layout.safeDrawingPadding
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
import androidx.compose.material.icons.filled.ControlCamera
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.runtime.AbiUtils
import com.kryon.launcher.core.runtime.GlfwInputMapper
import com.kryon.launcher.core.runtime.JavaLaunchDiagnostics
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.SurfaceScaleHelper
import com.kryon.launcher.ui.ControlLayoutStore
import com.kryon.launcher.core.runtime.LaunchEventTimeline
import com.kryon.launcher.core.runtime.LibraryDiagnostics
import com.movtery.zalithlauncher.bridge.LoggerBridge
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader
import com.movtery.zalithlauncher.bridge.ZLBridge
import com.movtery.zalithlauncher.bridge.ZLNativeInvoker
import com.oracle.dalvik.VMLauncher
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.lwjgl.glfw.CallbackBridge
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.system.exitProcess

@Serializable
data class PendingLaunchConfig(
    val instanceId: String = "",
    val instanceName: String = "Minecraft",
    val minecraftVersion: String = "",
    val javaMajor: Int = 21,
    val rendererId: String = "gl4es",
    val rendererLibPath: String = "",
    val scalePercent: Int = 75,
    val workingDir: String = "",
    val jreRoot: String = "",
    val libJliPath: String = "",
    val nativeEngineDir: String = "",
    /** Process LD_LIBRARY_PATH must not contain the JRE's lib/server directory. */
    val ldLibraryPath: String = "",
    /** Separate Android linker search path; this may include JRE lib/server for dlopen only. */
    val runtimeLibraryPath: String = "",
    val relaunchLauncherOnExit: Boolean = false,
    /**
     * The exact argv handed to JLI: `jvmArgs + mainClass + gameArgs`, in that order. This is the
     * only list that starts the VM, so it is the one that stays flat - JLI takes a single argv.
     */
    val launchArgs: List<String> = emptyList(),
    /**
     * The game arguments on their own (`--username ... --uuid ...`), without the JVM flags and
     * without the main class.
     *
     * These used to be recoverable only by re-deriving them, because `launchArgs` concatenated the
     * JVM flags and the game arguments and the boundary between them was lost. Anything that needs
     * to reason about the game arguments specifically - redacting credentials positionally, or
     * checking which fields the game will actually receive - cannot split that list reliably, since
     * a JVM flag can take a separate value token and a value can look like a game argument.
     *
     * Defaults to empty so configs written before this field existed still decode (the reader sets
     * `ignoreUnknownKeys` and every field has a default).
     */
    val gameArgs: List<String> = emptyList(),
    val environment: Map<String, String> = emptyMap(),
    /** Account identity used to re-read the token at launch time; tokens are never written here. */
    val accountId: String = "",
    /** True when the launch needs a Microsoft/Ely.by session token from the account store. */
    val needsSessionToken: Boolean = false
)

class GameActivity : ComponentActivity() {

    @Volatile
    private var jvmStarted = false
    @Volatile
    private var launchStage = "Game activity setup"
    @Volatile
    private var isExiting = false

    /** Exit status produced by `-XX:+ExitOnOutOfMemoryError` (the flags we pass to the game JVM). */
    private val EXIT_CODE_OUT_OF_MEMORY = 3
    /** Non-secret facts that can stop JLI from starting, written into the crash report. */
    private val processJliBlockers = java.util.Collections.synchronizedList(mutableListOf<String>())

    /**
     * One id and one timeline per launch. Every stage transition is timestamped and attributed, so
     * an exit code can be tied to the stage that produced it instead of being compared against a
     * generic Java-launcher table. This is what distinguishes "libjvm.so never loaded" from "the
     * running VM exited with 6", which the earlier report could not tell apart.
     */
    private val launchId: String = "L" + java.lang.Long.toHexString(System.currentTimeMillis())
    private val timeline = LaunchEventTimeline(launchId)
    private val libraryLoadLog = LibraryDiagnostics.LoadLog()

    /** Latest value the native exit hook reported, and where it came from. */
    @Volatile private var exitHookCode: Int? = null
    @Volatile private var exitHookWasSignal: Boolean = false

    /** Device facts collected once; the diagnostics ZIP needs them and they never change. */
    private val glesVersion: String by lazy {
        runCatching {
            (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                .deviceConfigurationInfo.glEsVersion
        }.getOrDefault("")
    }
    private val gpuRenderer: String by lazy {
        runCatching {
            android.opengl.GLES20.glGetString(android.opengl.GLES20.GL_RENDERER).orEmpty()
        }.getOrDefault("")
    }
    private var availableRamBytes: Long = 0L
    private var totalRamBytes: Long = 0L
    private var effectiveHeapMb: Int = 0
    private var relaunchOnExit = false
    private var hostBridgeLoaded = false
    private var releaseAllInputsAction: (() -> Unit)? = null
    private var backAction: (() -> Unit)? = null
    private var gamepadDirectEnabled = false
    private var lastPointerButtons = 0
    // GLFW key codes currently held (touch, joystick, hardware keyboard) so that pause,
    // focus loss or surface teardown can release exactly those instead of a hardcoded list.
    private val heldGlfwKeys = mutableSetOf<Int>()
    /** Held in memory only for the launch call; never written to disk or logs. */
    private var gameSessionToken: String? = null
    private val json = Json { ignoreUnknownKeys = true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        DiagnosticsCollector.libraryLoadLog = libraryLoadLog
        DiagnosticsCollector.jliReturnCode = null
        timeline.mark(LaunchEventTimeline.Stage.PREPARING, "GameActivity.onCreate launchId=$launchId")
        runCatching {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            availableRamBytes = mi.availMem
            totalRamBytes = mi.totalMem
        }

        val configPath = intent.getStringExtra(EXTRA_CONFIG_PATH).orEmpty()
        var config = readAndDeleteConfig(configPath)
        if (config.needsSessionToken) {
            // The launch config file never holds the session token; it is injected in memory only.
            val account = (application as? KryonApplication)?.accountRepository
                ?.loadAccounts()
                ?.find { it.id == config.accountId }
            val token = account?.accessToken
            if (token.isNullOrBlank()) {
                writeCrashReport(
                    config = config,
                    header = "Login session unavailable",
                    body = "The account selected for this launch (${config.accountId}) has no stored session token. " +
                        "Sign in again from Settings, then press Play."
                )
                finish()
                return
            }
            gameSessionToken = token
            // Substitute in both lists. They are separate fields now, so updating only argv
            // would leave the token-bearing game argument unreplaced in `gameArgs`.
            val inject: (String) -> String = { arg ->
                if (arg == LaunchArgsBuilder.TOKEN_PLACEHOLDER) token else arg
            }
            config = config.copy(
                launchArgs = config.launchArgs.map(inject),
                gameArgs = config.gameArgs.map(inject)
            )
        }
        relaunchOnExit = config.relaunchLauncherOnExit

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            timeline.mark(LaunchEventTimeline.Stage.UNCAUGHT_EXCEPTION, "${t.name}: ${e::class.java.simpleName}")
            writeCrashReport(
                config = config,
                header = "Android Uncaught Exception on thread ${t.name}",
                body = e.stackTraceToString()
            )
            previousHandler?.uncaughtException(t, e)
        }

        if (config.nativeEngineDir.isNotBlank()) {
            NativeLibraryLoader.configureEngineDir(config.nativeEngineDir)
            hostBridgeLoaded = NativeLibraryLoader.ensureLoaded()
            val engineError = NativeLibraryLoader.getLastError()
            LibraryDiagnostics.REQUIRED_ENGINE_LIBS.forEach { name ->
                libraryLoadLog.record(
                    name,
                    if (hostBridgeLoaded) LibraryDiagnostics.LoadResult.Loaded
                    else LibraryDiagnostics.LoadResult.Failed(engineError ?: "ensureLoaded() returned false")
                )
            }
        }
        android.util.Log.e("KryonGame", "onCreate: hostBridgeLoaded=$hostBridgeLoaded err=${NativeLibraryLoader.getLastError()} jli=${config.libJliPath} args=${config.launchArgs.size}")

        val logFile = File(config.workingDir.ifBlank { filesDir.absolutePath }, "latest_kryon.log")
        if (hostBridgeLoaded) {
            setupClipboardBridge()
            setupLinkBridge()
            runCatching {
                logFile.parentFile?.mkdirs()
                logFile.writeText("")
                LoggerBridge.start(logFile.absolutePath)
                android.util.Log.e("KryonGame", "LoggerBridge.start ok: ${logFile.absolutePath}")
            }.onFailure { err ->
                android.util.Log.e("KryonGame", "LoggerBridge.start failed: ${err.message}", err)
            }
            ZLNativeInvoker.sExitListener = ZLNativeInvoker.ExitListener { code, isSignal ->
                android.util.Log.e("KryonGame", "sExitListener(early): code=$code isSignal=$isSignal")
                exitHookCode = code
                exitHookWasSignal = isSignal
                timeline.markExit(code, isSignal, origin = "libexithook (early listener)")
                if (code != 0 || isSignal) {
                    val logTail = runCatching {
                        crashLogExcerpt(logFile)
                    }.getOrDefault("")
                    writeCrashReport(config, "Minecraft JVM Exit ($code)", "Early JVM exit code=$code isSignal=$isSignal\n\n$logTail")
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                backAction?.invoke()
            }
        })

        val initialLayout = ControlLayoutStore.load(filesDir)
        val isPreviewOnly = config.libJliPath.isBlank()

        setContent {
            var layoutConfig by remember { mutableStateOf(initialLayout) }
            var editMode by remember { mutableStateOf(false) }
            var showControls by remember { mutableStateOf(true) }
            var showConsole by remember { mutableStateOf(false) }
            var showDiagnostics by remember { mutableStateOf(false) }
            var diagnosticsState by remember { mutableStateOf<DiagnosticsUiState>(DiagnosticsUiState.Idle) }
            var diagnosticsZip by remember { mutableStateOf<java.io.File?>(null) }
            var showChatIme by remember { mutableStateOf(false) }
            var showExitConfirm by remember { mutableStateOf(false) }
            var chatDraft by remember { mutableStateOf("") }
            var sneakLocked by remember { mutableStateOf(false) }
            var sprintLocked by remember { mutableStateOf(false) }
            var selectedSlot by remember { mutableIntStateOf(0) }
            var firstFrameRendered by remember { mutableStateOf(false) }
            var jvmExitedCode by remember { mutableStateOf<Int?>(null) }
            var jvmStatus by remember {
                mutableStateOf(
                    when {
                        isPreviewOnly -> "Controls Layout Editor"
                        !hostBridgeLoaded -> "Engine load failed"
                        else -> "${config.instanceName} • Starting JVM..."
                    }
                )
            }
            val consoleLines = remember { mutableStateListOf<String>() }

            fun appendLog(line: String) {
                runOnUiThread {
                    if (consoleLines.size >= 200) consoleLines.removeAt(0)
                    consoleLines.add(line)
                }
            }

            fun releaseAllKeys() {
                // Release everything actually held (touch buttons, joystick, hardware keyboard),
                // not a fixed list: otherwise a key pressed before pause stays "down" in-game.
                val held = heldGlfwKeys.toList()
                if (hostBridgeLoaded) {
                    held.forEach { CallbackBridge.sendKeyPress(it, false) }
                    CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false)
                    CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false)
                    CallbackBridge.resetInputState()
                }
                heldGlfwKeys.clear()
                // The game no longer thinks any mouse button is down; drop the stale mirror so the
                // next hover/press after resuming re-sends real state instead of a bogus diff.
                lastPointerButtons = 0
                sneakLocked = false
                sprintLocked = false
            }

            DisposableEffect(Unit) {
                releaseAllInputsAction = ::releaseAllKeys
                backAction = {
                    when {
                        // A second Escape/back must close the dialog instead of re-sending Escape
                        // to the game while the dialog is already on screen.
                        showExitConfirm -> showExitConfirm = false
                        showChatIme -> showChatIme = false
                        showDiagnostics -> showDiagnostics = false
                        showConsole -> showConsole = false
                        editMode -> {
                            ControlLayoutStore.save(filesDir, layoutConfig)
                            editMode = false
                        }
                        isPreviewOnly -> exitToLauncher(config)
                        jvmExitedCode != null -> exitToLauncher(config)
                        else -> {
                            if (hostBridgeLoaded) {
                                CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, true)
                                CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, false)
                            }
                            showExitConfirm = true
                        }
                    }
                }
                onDispose {
                    releaseAllInputsAction = null
                    backAction = null
                }
            }

            LaunchedEffect(hostBridgeLoaded) {
                if (hostBridgeLoaded) {
                    runCatching {
                        LoggerBridge.setListener { text ->
                            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                                android.util.Log.e("KryonJvmLog", line.take(800))
                                appendLog(line)
                            }
                        }
                        CallbackBridge.setGraphicOutputListener(
                            CallbackBridge.GraphicOutputListener {
                                firstFrameRendered = true
                                jvmStatus = "${config.instanceName} • Rendering"
                            }
                        )
                        ZLNativeInvoker.sExitListener = ZLNativeInvoker.ExitListener { code, isSignal ->
                            appendLog("JVM exit signal received (code=$code, isSignal=$isSignal)")
                            exitHookCode = code
                            exitHookWasSignal = isSignal
                            timeline.markExit(code, isSignal, origin = "libexithook")
                            if (code != 0 || isSignal) {
                                val note = if (isSignal) {
                                    "Terminated by native signal ($code). Note: raw GPU/C native signals do not produce a Java stack trace; check hs_err.log and latest_kryon.log below."
                                } else if (code == EXIT_CODE_OUT_OF_MEMORY) {
                                    // -XX:+ExitOnOutOfMemoryError makes the JVM shut down immediately: it prints
                                    // only "Terminating due to java.lang.OutOfMemoryError" and writes no stack
                                    // trace and no hs_err file. Without this mapping the user just sees "Exited (3)".
                                    "Minecraft ran out of memory (-Xmx is too small for this instance and renderer). " +
                                        "Lower Render Distance/Simulation Distance or the mod count, close other apps, " +
                                        "or pick a lower memory preset. Exit code $code is the JVM's out-of-memory shutdown."
                                } else {
                                    "JVM exited with non-zero code $code."
                                }
                                val logTail = runCatching {
                                    crashLogExcerpt(logFile)
                                }.getOrDefault("")
                                writeCrashReport(config, "Minecraft JVM Exit ($code)", "$note\n\n$logTail")
                            }
                            runOnUiThread {
                                jvmExitedCode = code
                                jvmStatus = if (code == 0 && !isSignal) "Exited cleanly" else "Exited ($code)"
                                if (code != 0 || isSignal) {
                                    // A crash is exactly when the user needs the export, so surface
                                    // it instead of leaving them to hunt for a HUD button. Opening
                                    // it also hides the console panel (see the showConsole && !showDiagnostics
                                    // guard), so only one centred panel is ever visible.
                                    showDiagnostics = true
                                }
                            }
                        }
                    }.onFailure { err ->
                        appendLog("LoggerBridge init error: ${err.message}")
                    }
                } else if (!isPreviewOnly) {
                    val reason = NativeLibraryLoader.getLastError()
                        ?: "Host engine missing in ${config.nativeEngineDir}"
                    appendLog("NATIVE ENGINE ERROR: $reason")
                    showConsole = true
                }
            }

            val scalePercent = config.scalePercent.coerceIn(50, 100)

            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                var gameSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }

                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            var lastSetGameW = -1
                            var lastSetGameH = -1

                            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                                val physW = v.width
                                val physH = v.height
                                if (physW > 0 && physH > 0) {
                                    val scaled = SurfaceScaleHelper.computeScaledSize(physW, physH, scalePercent)
                                    if (scaled.gameWidth != lastSetGameW || scaled.gameHeight != lastSetGameH) {
                                        lastSetGameW = scaled.gameWidth
                                        lastSetGameH = scaled.gameHeight
                                        holder.setFixedSize(scaled.gameWidth, scaled.gameHeight)
                                    }
                                    CallbackBridge.physicalWidth = physW
                                    CallbackBridge.physicalHeight = physH
                                }
                            }

                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    val physW = width.coerceAtLeast(1)
                                    val physH = height.coerceAtLeast(1)
                                    val scaled = SurfaceScaleHelper.computeScaledSize(physW, physH, scalePercent)
                                    if (scaled.gameWidth != lastSetGameW || scaled.gameHeight != lastSetGameH) {
                                        lastSetGameW = scaled.gameWidth
                                        lastSetGameH = scaled.gameHeight
                                        holder.setFixedSize(scaled.gameWidth, scaled.gameHeight)
                                    }

                                    if (hostBridgeLoaded) {
                                        runCatching {
                                            ZLBridge.setupBridgeWindow(holder.surface)
                                            CallbackBridge.windowWidth = scaled.gameWidth
                                            CallbackBridge.windowHeight = scaled.gameHeight
                                            CallbackBridge.physicalWidth = physW
                                            CallbackBridge.physicalHeight = physH
                                            CallbackBridge.nativeSendScreenSize(scaled.gameWidth, scaled.gameHeight)
                                        }.onFailure { err ->
                                            // Never let this look like a renderer/EGL crash: surface wiring
                                            // happens in Kotlin before the game draws a single frame.
                                            appendLog(
                                                "Could not attach the game surface to the engine: ${err.message}. " +
                                                    "This is a launcher surface-setup error, not a renderer or GPU error."
                                            )
                                            android.util.Log.e("KryonGame", "setupBridgeWindow failed", err)
                                        }
                                    }

                                    if (hostBridgeLoaded && !isPreviewOnly && config.launchArgs.isNotEmpty() && !jvmStarted) {
                                        jvmStarted = true
                                        timeline.mark(
                                            LaunchEventTimeline.Stage.SURFACE_READY,
                                            "surface ${scaled.gameWidth}x${scaled.gameHeight}, starting JVM thread"
                                        )
                                        android.util.Log.e("KryonGame", "surfaceCreated: starting KryonJvmThread ${scaled.gameWidth}x${scaled.gameHeight}")
                                        thread(name = "KryonJvmThread") {
                                            bootJvmThroughZalithBridge(
                                                config = config,
                                                width = scaled.gameWidth,
                                                height = scaled.gameHeight,
                                                log = ::appendLog
                                            ) { exitCode ->
                                                runOnUiThread {
                                                    jvmExitedCode = exitCode
                                                    jvmStatus = when (exitCode) {
                                                        0 -> "Exited cleanly"
                                                        EXIT_CODE_OUT_OF_MEMORY -> "Out of memory (JVM exit 3)"
                                                        else -> "Exited ($exitCode)"
                                                    }
                                                    if (exitCode != 0) {
                                                        showDiagnostics = true
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                override fun surfaceChanged(
                                    holder: SurfaceHolder,
                                    format: Int,
                                    surfaceWidth: Int,
                                    surfaceHeight: Int
                                ) {
                                    if (surfaceWidth <= 0 || surfaceHeight <= 0) {
                                        appendLog("Ignoring surface resize to ${surfaceWidth}x$surfaceHeight")
                                        return
                                    }
                                    // Do NOT re-multiply by scalePercent here; surfaceWidth/Height is already the scaled buffer size!
                                    if (hostBridgeLoaded && surfaceWidth > 0 && surfaceHeight > 0) {
                                        CallbackBridge.windowWidth = surfaceWidth
                                        CallbackBridge.windowHeight = surfaceHeight
                                        CallbackBridge.physicalWidth = width.coerceAtLeast(surfaceWidth)
                                        CallbackBridge.physicalHeight = height.coerceAtLeast(surfaceHeight)
                                        runCatching {
                                            CallbackBridge.nativeSendScreenSize(surfaceWidth, surfaceHeight)
                                        }
                                    }
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    releaseAllKeys()
                                    if (hostBridgeLoaded) {
                                        runCatching { ZLBridge.releaseBridgeWindow() }
                                            .onFailure { err ->
                                                appendLog("Could not detach the game surface: ${err.message}")
                                            }
                                    }
                                }
                            })
                        }.also { gameSurfaceView = it }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(editMode, hostBridgeLoaded) {
                            if (editMode || !hostBridgeLoaded) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val viewW = size.width.toFloat().coerceAtLeast(1f)
                                val viewH = size.height.toFloat().coerceAtLeast(1f)
                                val gameW = CallbackBridge.windowWidth.coerceAtLeast(1)
                                val gameH = CallbackBridge.windowHeight.coerceAtLeast(1)

                                if (!CallbackBridge.isGrabbing) {
                                    // Menu/GUI mode: absolute cursor coordinates + left click
                                    val (gx, gy) = SurfaceScaleHelper.viewToGameCoords(
                                        down.position.x, down.position.y, viewW, viewH, gameW, gameH
                                    )
                                    CallbackBridge.sendCursorPos(gx, gy)
                                    CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true)
                                    var prevPos = down.position
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            val (rx, ry) = SurfaceScaleHelper.viewToGameCoords(
                                                change.position.x, change.position.y, viewW, viewH, gameW, gameH
                                            )
                                            CallbackBridge.sendCursorPos(rx, ry)
                                            CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false)
                                            break
                                        }
                                        if (change.position != prevPos) {
                                            val (mx, my) = SurfaceScaleHelper.viewToGameCoords(
                                                change.position.x, change.position.y, viewW, viewH, gameW, gameH
                                            )
                                            CallbackBridge.sendCursorPos(mx, my)
                                            prevPos = change.position
                                        }
                                    }
                                } else {
                                    // In-world grabbed camera mode: relative look delta
                                    var prevPos = down.position
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Move) {
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            val dx = (change.position.x - prevPos.x) * (gameW / viewW)
                                            val dy = (change.position.y - prevPos.y) * (gameH / viewH)
                                            if (dx != 0f || dy != 0f) {
                                                CallbackBridge.sendCursorDelta(dx, dy)
                                            }
                                            prevPos = change.position
                                            change.consume()
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                    }
                                }
                            }
                        }
                )

                // Top HUD layer respecting cutouts/insets
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
                    // Bedrock Top-Center 3 Icon Cluster (Camera F5 | Chat IME | Pause Menu)
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BedrockSquareIconBtn(
                            icon = Icons.Default.Videocam,
                            contentDescription = "Toggle Camera Perspective F5",
                            alpha = layoutConfig.opacity
                        ) {
                            if (hostBridgeLoaded) {
                                CallbackBridge.sendKeyPress(GLFW_KEY_F5, true)
                                CallbackBridge.sendKeyPress(GLFW_KEY_F5, false)
                            }
                        }
                        BedrockSquareIconBtn(
                            icon = Icons.Default.ChatBubbleOutline,
                            contentDescription = "Open Chat Keyboard",
                            alpha = layoutConfig.opacity
                        ) {
                            if (hostBridgeLoaded && !showChatIme) {
                                CallbackBridge.sendKeyPress(GLFW_KEY_T, true)
                                CallbackBridge.sendKeyPress(GLFW_KEY_T, false)
                            }
                            showChatIme = !showChatIme
                        }
                        BedrockSquareIconBtn(
                            icon = Icons.Default.Menu,
                            contentDescription = "Game Pause Menu",
                            alpha = layoutConfig.opacity
                        ) {
                            if (hostBridgeLoaded) {
                                CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, true)
                                CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, false)
                            }
                        }
                    }

                    // Compact Top-Right Utility Strip
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 8.dp),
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
                        SmallHudPill(
                            label = "Diagnostics",
                            bgColor = if (diagnosticsState is DiagnosticsUiState.Ready) Color(0xCC86EFAC)
                            else Color(0x99131724),
                            textColor = if (diagnosticsState is DiagnosticsUiState.Ready) Color.Black
                            else Color(0xFFF1F5F9)
                        ) {
                            showDiagnostics = !showDiagnostics
                            if (showDiagnostics) showConsole = false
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
                            if (isPreviewOnly || jvmExitedCode != null) {
                                exitToLauncher(config)
                            } else {
                                showExitConfirm = true
                            }
                        }
                    }

                    // Compact Status Chip Top-Left
                    Surface(
                        color = Color(0x990B0D14),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 8.dp, start = 8.dp)
                    ) {
                        Text(
                            text = if (firstFrameRendered) "${config.instanceName} • Active" else jvmStatus,
                            color = Color(0xFFE2E8F0),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    // Android Soft Keyboard Chat Input Overlay
                    if (showChatIme) {
                        Surface(
                            color = Color(0xEE0B0D14),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 56.dp)
                                .fillMaxWidth(0.62f)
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
                                        if (hostBridgeLoaded) {
                                            chatDraft.forEach { CallbackBridge.sendChar(it) }
                                            CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
                                        }
                                        chatDraft = ""
                                        showChatIme = false
                                    }),
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Button(onClick = {
                                    if (hostBridgeLoaded) {
                                        chatDraft.forEach { CallbackBridge.sendChar(it) }
                                        CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
                                    }
                                    chatDraft = ""
                                    showChatIme = false
                                }) { Text("Send") }
                            }
                        }
                    }

                    // Live Console Drawer (hidden while the diagnostics panel is open, otherwise
                    // both sit centred and overlap right when the user needs the export button).
                    if (showConsole && !showDiagnostics) {
                        Surface(
                            color = Color(0xEE0B0D14),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth(0.86f)
                                .height(230.dp)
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

                    // Diagnostics panel: build and share the ZIP without leaving the game view.
                    if (showDiagnostics) {
                        DiagnosticsSharePanel(
                            state = diagnosticsState,
                            modifier = Modifier.align(Alignment.Center),
                            onExport = {
                                diagnosticsState = DiagnosticsUiState.Working("Collecting logs and library facts...")
                                DiagnosticsCollector.consoleSnapshot = consoleLines.toList()
                                val collector = DiagnosticsCollector(
                                    context = this@GameActivity,
                                    config = config,
                                    timeline = timeline,
                                    jliBlockers = synchronized(processJliBlockers) { processJliBlockers.toList() },
                                    activeAbi = AbiUtils.activeProcessAbi(),
                                    rendererId = config.rendererId,
                                    glesVersion = glesVersion,
                                    gpuRenderer = gpuRenderer,
                                    effectiveHeapMb = effectiveHeapMb,
                                    availableRamBytes = availableRamBytes,
                                    totalRamBytes = totalRamBytes
                                )
                                thread(name = "KryonDiagnosticsExport") {
                                    val outcome = collector.collect()
                                    // The export can take seconds on a large log. If the user left
                                    // while it ran, this Activity is gone and posting state back
                                    // would leak it (and update a composition that no longer
                                    // exists). The ZIP itself is still written to filesDir, so it
                                    // can be rebuilt from the next launch.
                                    if (isFinishing || isDestroyed) return@thread
                                    runOnUiThread {
                                        diagnosticsState = when (outcome) {
                                            is DiagnosticsCollector.Outcome.Success -> {
                                                diagnosticsZip = outcome.zipFile
                                                DiagnosticsUiState.Ready(
                                                    fileName = outcome.zipFile.name,
                                                    sizeKb = outcome.zipFile.length() / 1024L,
                                                    summary = outcome.summary,
                                                    skipped = outcome.skipped
                                                )
                                            }
                                            is DiagnosticsCollector.Outcome.Failure ->
                                                DiagnosticsUiState.Failed(outcome.message)
                                        }
                                    }
                                }
                            },
                            onShare = {
                                val zip = diagnosticsZip
                                if (zip == null) {
                                    diagnosticsState = DiagnosticsUiState.Failed("Build the ZIP first.")
                                } else {
                                    val intent = DiagnosticsShare.intentFor(this@GameActivity, zip)
                                    if (intent == null) {
                                        diagnosticsState = DiagnosticsUiState.Failed(
                                            "Could not hand the ZIP to the share sheet. " +
                                                "The file may have been deleted; tap Rebuild."
                                        )
                                    } else {
                                        runCatching { startActivity(intent) }.onFailure { err ->
                                            diagnosticsState = DiagnosticsUiState.Failed(
                                                "No app accepted the share request: ${err.message}"
                                            )
                                        }
                                    }
                                }
                            },
                            onDismiss = { showDiagnostics = false }
                        )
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
                                .padding(16.dp)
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
                                editMode = editMode,
                                hostBridgeLoaded = hostBridgeLoaded,
                                heldGlfwKeys = heldGlfwKeys
                            )
                        }

                        // 2. Bedrock Bottom-Center 9-Slot Hotbar + Bag (...)
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset { IntOffset(0, layoutConfig.hotbarOffsetY.roundToInt()) }
                                .padding(bottom = 8.dp)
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
                                        .size((30 * layoutConfig.buttonScale).dp)
                                        .background(if (isSelected) Color(0x55FFFFFF) else Color(0x440B0D14))
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) Color.White else Color(0x5564748B)
                                        )
                                        .semantics {
                                            role = Role.Button
                                            contentDescription = "Hotbar Slot ${slot + 1}"
                                        }
                                        .clickable(enabled = !editMode) {
                                            selectedSlot = slot
                                            if (hostBridgeLoaded) {
                                                val key = GLFW_KEY_1 + slot
                                                CallbackBridge.sendKeyPress(key, true)
                                                CallbackBridge.sendKeyPress(key, false)
                                            }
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
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size((30 * layoutConfig.buttonScale).dp)
                                    .background(Color(0x661C2235))
                                    .border(1.dp, Color(0x8864748B))
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = "Open Inventory"
                                    }
                                    .clickable(enabled = !editMode) {
                                        if (hostBridgeLoaded) {
                                            CallbackBridge.sendKeyPress(GLFW_KEY_E, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_E, false)
                                        }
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

                        // 3. Bedrock Right Action Cluster
                        Row(
                            modifier = Modifier
                                .align(actionsAlignment)
                                .offset {
                                    IntOffset(
                                        layoutConfig.actionsOffsetX.roundToInt(),
                                        layoutConfig.actionsOffsetY.roundToInt()
                                    )
                                }
                                .padding(14.dp)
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
                            val btnSize = (52 * layoutConfig.buttonScale).dp

                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 16.dp)
                            ) {
                                BedrockSquareAction(
                                    icon = Icons.Default.DoubleArrow,
                                    label = "Sprint",
                                    size = btnSize,
                                    active = sprintLocked,
                                    enabled = !editMode,
                                    onTapToggle = {
                                        sprintLocked = !sprintLocked
                                        if (hostBridgeLoaded) {
                                            CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, sprintLocked)
                                        }
                                        if (sprintLocked) heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL)
                                        else heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                                    }
                                )
                                BedrockHoldAction(
                                    icon = Icons.Default.SportsEsports,
                                    label = "Attack or Mine",
                                    size = btnSize,
                                    enabled = !editMode,
                                    onPress = { if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true) },
                                    onRelease = { if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false) }
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                BedrockHoldAction(
                                    icon = Icons.Default.ArrowUpward,
                                    label = "Jump",
                                    size = btnSize,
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
                                BedrockSquareAction(
                                    icon = Icons.Default.ArrowDownward,
                                    label = "Crouch",
                                    size = btnSize,
                                    active = sneakLocked,
                                    enabled = !editMode,
                                    onTapToggle = {
                                        sneakLocked = !sneakLocked
                                        if (hostBridgeLoaded) {
                                            CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, sneakLocked)
                                        }
                                        if (sneakLocked) heldGlfwKeys.add(GLFW_KEY_LEFT_SHIFT)
                                        else heldGlfwKeys.remove(GLFW_KEY_LEFT_SHIFT)
                                    }
                                )
                                BedrockHoldAction(
                                    icon = Icons.Default.ControlCamera,
                                    label = "Use or Place",
                                    size = btnSize,
                                    enabled = !editMode,
                                    onPress = { if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, true) },
                                    onRelease = { if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false) }
                                )
                            }
                        }
                    }

                    if (showExitConfirm) {
                        AlertDialog(
                            onDismissRequest = { showExitConfirm = false },
                            title = { Text("Exit Minecraft?", fontWeight = FontWeight.Bold) },
                            text = { Text("Save your world in the pause menu first to avoid losing progress. Exiting stops the game JVM process.") },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        showExitConfirm = false
                                        exitToLauncher(config)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) { Text("Stop & Exit") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showExitConfirm = false }) { Text("Resume") }
                            }
                        )
                    }
                }
            }
        }

        window.decorView.post {
            runCatching { hideSystemBars() }
        }
    }

    override fun onPause() {
        releaseAllInputsAction?.invoke()
        if (hostBridgeLoaded) {
            runCatching { CallbackBridge.nativeSetWindowAttrib(CallbackBridge.GLFW_FOCUSED, 0) }
        }
        super.onPause()
    }

    override fun onStop() {
        releaseAllInputsAction?.invoke()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        runCatching { hideSystemBars() }
        if (hostBridgeLoaded) {
            runCatching { CallbackBridge.nativeSetWindowAttrib(CallbackBridge.GLFW_FOCUSED, 1) }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            runCatching { hideSystemBars() }
            if (hostBridgeLoaded) {
                runCatching { CallbackBridge.nativeSetWindowAttrib(CallbackBridge.GLFW_FOCUSED, 1) }
            }
        } else {
            releaseAllInputsAction?.invoke()
            if (hostBridgeLoaded) {
                runCatching { CallbackBridge.nativeSetWindowAttrib(CallbackBridge.GLFW_FOCUSED, 0) }
            }
        }
    }

    override fun onDestroy() {
        android.util.Log.e("KryonGame", "onDestroy: isExiting=$isExiting jvmStarted=$jvmStarted")
        releaseAllInputsAction?.invoke()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ZLNativeInvoker.sExitListener = null
        ZLNativeInvoker.sClipboardHandler = null
        ZLNativeInvoker.sLinkHandler = null
        if (hostBridgeLoaded) {
            CallbackBridge.setGraphicOutputListener(null)
        }
        super.onDestroy()
        if (isExiting && jvmStarted) {
            Process.killProcess(Process.myPid())
        }
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!hostBridgeLoaded) return super.dispatchKeyEvent(event)

        // Handle gamepad buttons
        val isGamepad = (event.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (isGamepad) {
            val btnIdx = GlfwInputMapper.mapGamepadButtonIndex(event.keyCode)
            if (btnIdx != null) {
                ensureGamepadDirectInputEnabled()
                val pressed: Byte = if (event.action == KeyEvent.ACTION_DOWN) 1 else 0
                CallbackBridge.sGamepadButtonBuffer.put(btnIdx, pressed)
                return true
            }
        }

        // A physical Escape key must reach Kryon's own pause/exit dialog, not only the game.
        // backAction() already forwards one Escape to the game (so the game shows its pause menu)
        // and then opens the confirm dialog, which is exactly what the on-screen back gesture does.
        // Without this a keyboard user could not reach the dialog at all, because Escape is mapped
        // and every mapped key is consumed before onKeyDown/onBackPressed can see it.
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE && event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
            if (event.repeatCount == 0) {
                val hadEscape = heldGlfwKeys.contains(GLFW_KEY_ESCAPE)
                if (hadEscape) {
                    CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, '\u0000', event.scanCode, false)
                    heldGlfwKeys.remove(GLFW_KEY_ESCAPE)
                }
                backAction?.invoke()
                return true
            }
        }

        val glfwCode = GlfwInputMapper.mapAndroidKeyToGlfw(event.keyCode)
        if (glfwCode != null) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    val unicode = event.unicodeChar
                    val ch = if (unicode > 0) unicode.toChar() else '\u0000'
                    if (event.repeatCount == 0) {
                        CallbackBridge.sendKeyPress(glfwCode, ch, event.scanCode, true)
                        heldGlfwKeys.add(glfwCode)
                    } else if (ch != '\u0000') {
                        CallbackBridge.sendChar(ch)
                    }
                }
                KeyEvent.ACTION_UP -> {
                    CallbackBridge.sendKeyPress(glfwCode, '\u0000', event.scanCode, false)
                    heldGlfwKeys.remove(glfwCode)
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!hostBridgeLoaded) return super.onGenericMotionEvent(event)

        if ((event.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE) {
            val viewW = window.decorView.width.toFloat().coerceAtLeast(1f)
            val viewH = window.decorView.height.toFloat().coerceAtLeast(1f)
            val gameW = CallbackBridge.windowWidth.coerceAtLeast(1)
            val gameH = CallbackBridge.windowHeight.coerceAtLeast(1)

            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_MOVE -> {
                    val (gx, gy) = SurfaceScaleHelper.viewToGameCoords(event.x, event.y, viewW, viewH, gameW, gameH)
                    CallbackBridge.sendCursorPos(gx, gy)
                    return true
                }
                MotionEvent.ACTION_SCROLL -> {
                    val hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL).toDouble()
                    val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL).toDouble()
                    CallbackBridge.sendScroll(hScroll, vScroll)
                    return true
                }
                MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_BUTTON_RELEASE -> {
                    val currentButtons = event.buttonState
                    val changed = currentButtons xor lastPointerButtons
                    if ((changed and MotionEvent.BUTTON_PRIMARY) != 0) {
                        CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, (currentButtons and MotionEvent.BUTTON_PRIMARY) != 0)
                    }
                    if ((changed and MotionEvent.BUTTON_SECONDARY) != 0) {
                        CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, (currentButtons and MotionEvent.BUTTON_SECONDARY) != 0)
                    }
                    if ((changed and MotionEvent.BUTTON_TERTIARY) != 0) {
                        CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_MIDDLE, (currentButtons and MotionEvent.BUTTON_TERTIARY) != 0)
                    }
                    lastPointerButtons = currentButtons
                    return true
                }
            }
        }

        if ((event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.actionMasked == MotionEvent.ACTION_MOVE
        ) {
            ensureGamepadDirectInputEnabled()
            CallbackBridge.sGamepadAxisBuffer.put(
                GlfwInputMapper.GLFW_GAMEPAD_AXIS_LEFT_X,
                GlfwInputMapper.applyDeadzone(event.getAxisValue(MotionEvent.AXIS_X))
            )
            CallbackBridge.sGamepadAxisBuffer.put(
                GlfwInputMapper.GLFW_GAMEPAD_AXIS_LEFT_Y,
                GlfwInputMapper.applyDeadzone(event.getAxisValue(MotionEvent.AXIS_Y))
            )
            val rx = event.getAxisValue(MotionEvent.AXIS_Z).takeIf { it != 0f }
                ?: event.getAxisValue(MotionEvent.AXIS_RX)
            val ry = event.getAxisValue(MotionEvent.AXIS_RZ).takeIf { it != 0f }
                ?: event.getAxisValue(MotionEvent.AXIS_RY)
            CallbackBridge.sGamepadAxisBuffer.put(
                GlfwInputMapper.GLFW_GAMEPAD_AXIS_RIGHT_X,
                GlfwInputMapper.applyDeadzone(rx)
            )
            CallbackBridge.sGamepadAxisBuffer.put(
                GlfwInputMapper.GLFW_GAMEPAD_AXIS_RIGHT_Y,
                GlfwInputMapper.applyDeadzone(ry)
            )
            val lt = event.getAxisValue(MotionEvent.AXIS_LTRIGGER).coerceAtLeast(event.getAxisValue(MotionEvent.AXIS_BRAKE))
            val rt = event.getAxisValue(MotionEvent.AXIS_RTRIGGER).coerceAtLeast(event.getAxisValue(MotionEvent.AXIS_GAS))
            CallbackBridge.sGamepadAxisBuffer.put(
                GlfwInputMapper.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER,
                (lt * 2f - 1f).coerceIn(-1f, 1f)
            )
            CallbackBridge.sGamepadAxisBuffer.put(
                GlfwInputMapper.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER,
                (rt * 2f - 1f).coerceIn(-1f, 1f)
            )

            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
            CallbackBridge.sGamepadButtonBuffer.put(GlfwInputMapper.GLFW_GAMEPAD_BUTTON_DPAD_LEFT, if (hatX < -0.5f) 1 else 0)
            CallbackBridge.sGamepadButtonBuffer.put(GlfwInputMapper.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT, if (hatX > 0.5f) 1 else 0)
            CallbackBridge.sGamepadButtonBuffer.put(GlfwInputMapper.GLFW_GAMEPAD_BUTTON_DPAD_UP, if (hatY < -0.5f) 1 else 0)
            CallbackBridge.sGamepadButtonBuffer.put(GlfwInputMapper.GLFW_GAMEPAD_BUTTON_DPAD_DOWN, if (hatY > 0.5f) 1 else 0)
            return true
        }

        return super.onGenericMotionEvent(event)
    }

    private fun ensureGamepadDirectInputEnabled() {
        if (!gamepadDirectEnabled) {
            gamepadDirectEnabled = true
            runCatching { CallbackBridge.nativeEnableGamepadDirectInput() }
        }
    }

    private fun readAndDeleteConfig(configPath: String): PendingLaunchConfig {
        if (configPath.isBlank()) return PendingLaunchConfig()
        val file = File(configPath)
        return try {
            if (file.isFile) {
                json.decodeFromString<PendingLaunchConfig>(file.readText())
            } else {
                PendingLaunchConfig()
            }
        } catch (_: Throwable) {
            PendingLaunchConfig()
        } finally {
            runCatching {
                if (file.exists()) file.delete()
            }
        }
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

    private fun setupLinkBridge() {
        ZLNativeInvoker.sLinkHandler = ZLNativeInvoker.LinkOpenHandler { link ->
            runCatching {
                if (link.startsWith("https://") || link.startsWith("http://")) {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(link)))
                }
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
        val activeAbi = AbiUtils.activeProcessAbi()
        launchStage = "JVM boot started"
        android.util.Log.e("KryonGame", "bootJvm start: abi=$activeAbi java=${config.javaMajor} renderer=${config.rendererId}")
        log("Phase 1/5: Booting '${config.instanceName}' (${config.minecraftVersion.ifBlank { "unknown" }})")
        log("ABI=$activeAbi | Java=${config.javaMajor} | Renderer=${config.rendererId} | POJAV_RENDERER=${config.environment["POJAV_RENDERER"]}")
        // The heap actually granted is only knowable from the argv that will be handed to JLI.
        effectiveHeapMb = config.launchArgs.firstOrNull { it.startsWith("-Xmx") }
            ?.removePrefix("-Xmx")?.removeSuffix("M")?.toIntOrNull() ?: 0
        timeline.mark(LaunchEventTimeline.Stage.PREPARING, "bootJvm start, effective heap=${effectiveHeapMb}MB")
        log("Paths: engine=${config.nativeEngineDir} | jre=${config.jreRoot} | workDir=${config.workingDir}")

        runCatching {
            val runtimeLibraryPath = config.runtimeLibraryPath.ifBlank { config.ldLibraryPath }
            if (runtimeLibraryPath.isNotBlank()) {
                ZLBridge.setLdLibraryPath(runtimeLibraryPath)
            }
            val processLibraryPath = config.environment["LD_LIBRARY_PATH"] ?: config.ldLibraryPath
            val processPathHasJreServer = containsJreServerPath(processLibraryPath, config.jreRoot)
            val runtimePathHasJreServer = containsJreServerPath(runtimeLibraryPath, config.jreRoot)
            log("Library path split: process entries=${processLibraryPath.split(File.pathSeparator).count { it.isNotBlank() }} containsJreServer=$processPathHasJreServer; Android-linker entries=${runtimeLibraryPath.split(File.pathSeparator).count { it.isNotBlank() }} containsJreServer=$runtimePathHasJreServer")
            log("JLI argv[0] = '${config.launchArgs.firstOrNull().orEmpty().take(160)}' (a label in the in-process dlopen(JLI_Launch) form; JLI re-exec targets /proc/self/exe, so the load-bearing guard is keeping lib/server out of the process LD_LIBRARY_PATH)")
            if (processPathHasJreServer) {
                error("Unsafe LD_LIBRARY_PATH includes the JRE lib/server directory; refusing JLI re-exec from app-private storage.")
            }

            // Ensure MobileGlues directory exists if MG_DIR_PATH is configured
            config.environment["MG_DIR_PATH"]?.takeIf { it.isNotBlank() }?.let { mgPath ->
                val mgDir = File(mgPath)
                mgDir.mkdirs()
                val mgConfig = File(mgDir, "config.json")
                if (!mgConfig.exists()) {
                    mgConfig.writeText("""{"enableExtTimerQuery":true,"maxGlslCacheSize":32}""")
                }
            }

            launchStage = "Applying process environment"
            timeline.mark(LaunchEventTimeline.Stage.PREPARING, "applying process environment")
            log("Phase 2/5: Applying process environment variables...")
            config.environment.forEach { (k, v) ->
                Os.setenv(k, v, true)
            }
            Os.setenv("AWTSTUB_WIDTH", width.toString(), true)
            Os.setenv("AWTSTUB_HEIGHT", height.toString(), true)
            Os.setenv("DALVIK_JAVAVM", ZLBridge.getJavaVMPointer().toString(), true)
            Os.setenv("DALVIK_APPLICATION", ZLBridge.jObjectToString(applicationContext), true)

            // OpenJDK 21 re-execs argv[0] only if LD_LIBRARY_PATH is set AND contains libjvm.so.
            // Android denies exec of app-private files, so remove that trigger entirely instead of
            // relying on the OS error. The bridge keeps its own JRE search path for dlopen().
            // Defensive: whatever inherited the process env, JLI must not see a JVM dir in it.
            val exportedLibraryPath = runCatching { Os.getenv("LD_LIBRARY_PATH") }.getOrNull()
            val reexecTriggers = LaunchArgsBuilder.jliReexecTriggers(exportedLibraryPath)
            if (reexecTriggers.isNotEmpty()) {
                runCatching { Os.unsetenv("LD_LIBRARY_PATH") }
                log(
                    "Removed LD_LIBRARY_PATH before JLI because it contained libjvm.so in " +
                        reexecTriggers.joinToString() + "; leaving it would make JLI re-exec bin/java, " +
                        "which Android blocks for app-private files."
                )
                processJliBlockers.add("LD_LIBRARY_PATH contained libjvm.so: ${reexecTriggers.joinToString()}")
            }

            launchStage = "Checking Java launcher and loading JRE libraries"
            timeline.mark(LaunchEventTimeline.Stage.JRE_DLOPEN, "prepareJavaLauncher + dlopenJreInOrder")
            log("Phase 3/5: Checking the Java launcher path and preloading JRE libraries...")
            prepareJavaLauncher(config, activeAbi, log)
            dlopenJreInOrder(config.jreRoot, config.libJliPath, activeAbi)

            if (config.nativeEngineDir.isNotBlank()) {
                val openAl = File(config.nativeEngineDir, "libopenal.so")
                if (!openAl.isFile || !ZLBridge.dlopen(openAl.absolutePath)) {
                    error("Failed to dlopen required OpenAL library: ${openAl.absolutePath}")
                }
            }
            if (config.rendererLibPath.isNotBlank()) {
                val rendererLoaded = ZLBridge.dlopen(config.rendererLibPath)
                libraryLoadLog.recordFromPath(
                    config.rendererLibPath,
                    if (rendererLoaded) LibraryDiagnostics.LoadResult.Loaded
                    else LibraryDiagnostics.LoadResult.Failed("dlopen returned false")
                )
                if (!rendererLoaded) {
                    error("Failed to dlopen selected renderer library: ${config.rendererLibPath}")
                }
            }

            launchStage = "Installing JVM exit hook and selecting working directory"
            timeline.mark(LaunchEventTimeline.Stage.EXIT_HOOK, "install exit method / chdir")
            log("Phase 4/5: Installing exit hook and working directory...")
            ZLBridge.setupExitMethod(applicationContext)
            ZLBridge.initializeGameExitHook()
            if (config.workingDir.isNotBlank()) {
                val rc = ZLBridge.chdir(config.workingDir)
                if (rc != 0) error("chdir failed ($rc) for ${config.workingDir}")
            }

            CallbackBridge.nativeSetUseInputStackQueue(true)

            val safeSummary = LaunchArgsBuilder.redactSensitiveArgs(config.launchArgs)
                .filterNot { it.startsWith("-cp") || it.endsWith(".jar") }
                .take(20)
                .joinToString(" ")
            launchStage = "Calling VMLauncher.launchJVM / JLI_Launch"
            timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START, "VMLauncher.launchJVM args=${config.launchArgs.size}")
            log("Phase 5/5: Launching JVM (${config.launchArgs.size} args): $safeSummary ...")
            android.util.Log.e("KryonGame", "Phase 5/5 args(${config.launchArgs.size}): $safeSummary")

            val code = VMLauncher.launchJVM(config.launchArgs.toTypedArray())
            launchStage = "VMLauncher returned with code $code"
            // Recorded separately from the exit hook: only the combination tells us whether this
            // number came from libjli's own return path or from inside the running VM.
            DiagnosticsCollector.jliReturnCode = code
            timeline.mark(LaunchEventTimeline.Stage.JLI_RETURNED, "code=$code")
            android.util.Log.e("KryonGame", "VMLauncher returned code=$code")
            log("VMLauncher returned code $code")
            onFinished(code)
        }.onFailure { err ->
            val stack = err.stackTraceToString()
            timeline.mark(LaunchEventTimeline.Stage.BOOT_EXCEPTION, "${err::class.java.simpleName}: ${err.message}")
            android.util.Log.e("KryonGame", "Boot exception: ${err.message}", err)
            log("Boot exception: $stack")
            writeCrashReport(config, "JVM Boot Exception", stack)
            onFinished(-1)
        }
    }

    private fun containsJreServerPath(pathValue: String, jreRoot: String): Boolean {
        if (pathValue.isBlank() || jreRoot.isBlank()) return false
        val root = runCatching { File(jreRoot).canonicalPath }.getOrDefault(jreRoot)
        return pathValue.split(File.pathSeparator).any { entry ->
            val path = runCatching { File(entry).canonicalPath }.getOrDefault(entry)
            path == "$root/lib/server" || path == "$root/jre/lib/server" ||
                path.startsWith("$root/lib/") && path.contains("/server") ||
                path.startsWith("$root/jre/lib/") && path.contains("/server")
        }
    }

    private fun prepareJavaLauncher(config: PendingLaunchConfig, activeAbi: String, log: (String) -> Unit) {
        val root = File(config.jreRoot)
        val candidates = listOf(File(root, "bin/java"), File(root, "jre/bin/java"))
        val javaFile = candidates.firstOrNull { candidate ->
            candidate.exists() || runCatching { Files.isSymbolicLink(candidate.toPath()) }.getOrDefault(false)
        } ?: candidates.first()
        val appInfo = applicationInfo
        val before = JavaLaunchDiagnostics.inspect(
            javaFile = javaFile,
            expectedAbi = activeAbi,
            androidApi = Build.VERSION.SDK_INT,
            targetSdk = appInfo.targetSdkVersion
        )
        log("Java launcher preflight (expected ABI=$activeAbi):\n${before.toReportString()}")

        if (!before.exists || !before.isRegularFile ||
            before.elfAbi?.let { AbiUtils.normalizeAbi(it) } != AbiUtils.normalizeAbi(activeAbi)
        ) {
            error("Invalid Java launcher: expected a regular ELF executable for $activeAbi.\n${before.toReportString()}")
        }
        if (before.noExecMount == true) {
            log("Java runtime is on a noexec mount. This does not by itself prevent in-process dlopen/JLI; if RequiresSetenv() turns TRUE, JLI will execve(/proc/self/exe) and the OS may deny it. Continuing with the separated process library path.\n${before.toReportString()}")
        }

        if (!before.ownerExecuteBit && !JavaLaunchDiagnostics.restoreOwnerExecute(javaFile)) {
            error("Java launcher is missing its owner execute bit and it could not be restored.\n${before.toReportString()}")
        }
        var directory = javaFile.absoluteFile.parentFile
        while (directory != null && directory != root.absoluteFile.parentFile) {
            if (!directory.canExecute() && !directory.setExecutable(true, true)) {
                error("Java launcher parent directory is not traversable: ${directory.absolutePath}")
            }
            if (directory == root.absoluteFile) break
            directory = directory.parentFile
        }

        val after = JavaLaunchDiagnostics.inspect(
            javaFile = javaFile,
            expectedAbi = activeAbi,
            androidApi = Build.VERSION.SDK_INT,
            targetSdk = appInfo.targetSdkVersion
        )
        log("Java launcher postflight (expected ABI=$activeAbi):\n${after.toReportString()}")
        if (!after.ownerExecuteBit || !after.parentDirectoriesTraversable || !JavaLaunchDiagnostics.isValidForAbi(after, activeAbi)) {
            error("Java launcher preflight failed after permission repair.\n${after.toReportString()}")
        }
        if (after.androidDataExecPolicyMayDeny) {
            log("Android policy note: targetSdk=${appInfo.targetSdkVersion} may deny execve() from app-private storage even when canExecute=true; JLI re-exec is avoided by keeping JRE lib/server out of process LD_LIBRARY_PATH (execname resolves to /proc/self/exe, i.e. app_process, not bin/java).")
        }
    }

    private fun dlopenJreInOrder(jreRootPath: String, libJliPath: String, activeAbi: String) {
        if (libJliPath.isNotBlank()) {
            val ok = ZLBridge.dlopen(libJliPath)
            libraryLoadLog.recordFromPath(
                libJliPath,
                if (ok) LibraryDiagnostics.LoadResult.Loaded
                else LibraryDiagnostics.LoadResult.Failed("dlopen returned false for $libJliPath")
            )
            if (!ok) {
                error("Failed to dlopen libjli.so at $libJliPath")
            }
        }
        if (jreRootPath.isBlank()) return
        val jreRoot = File(jreRootPath)
        val isJdk8 = File(jreRoot, "jre").isDirectory
        val libBase = if (isJdk8) File(jreRoot, "jre/lib") else File(jreRoot, "lib")
        val archDir = AbiUtils.jreArchSubdirs(activeAbi)
            .map { File(libBase, it) }
            .firstOrNull { it.isDirectory }
            ?: libBase

        val jvmLib = listOf(File(archDir, "server/libjvm.so"), File(archDir, "client/libjvm.so"))
            .firstOrNull { it.isFile }
            ?: error("Missing libjvm.so under ${archDir.absolutePath}")
        val jvmLoaded = ZLBridge.dlopen(jvmLib.absolutePath)
        libraryLoadLog.recordFromPath(
            jvmLib.absolutePath,
            if (jvmLoaded) LibraryDiagnostics.LoadResult.Loaded
            else LibraryDiagnostics.LoadResult.Failed("dlopen returned false for ${jvmLib.absolutePath}")
        )
        if (!jvmLoaded) {
            error("Failed to dlopen libjvm.so at ${jvmLib.absolutePath}")
        }

        val orderedNames = listOf(
            "libfreetype.so",
            "libverify.so",
            "libjava.so",
            "libnet.so",
            "libnio.so",
            "libawt.so",
            "libawt_headless.so",
            "libawt_xawt.so",
            "libjsound.so",
            "libfontmanager.so"
        )
        val loadedCanonical = mutableSetOf<String>()
        if (libJliPath.isNotBlank()) loadedCanonical.add(File(libJliPath).canonicalPath)
        loadedCanonical.add(jvmLib.canonicalPath)

        orderedNames.forEach { name ->
            val candidate = File(archDir, name)
            if (candidate.isFile) {
                loadedCanonical.add(candidate.canonicalPath)
                ZLBridge.dlopen(candidate.absolutePath)
            }
        }

        jreRoot.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".so") }
            .forEach { so ->
                val canon = so.canonicalPath
                if (canon !in loadedCanonical) {
                    loadedCanonical.add(canon)
                    ZLBridge.dlopen(so.absolutePath)
                }
            }
    }

    /**
     * The old report kept only the last 60 lines, which is why the reported exit 6 could not be
     * diagnosed: the interesting part (what the JVM printed *before* dying) was already gone.
     *
     * This keeps the whole file up to 8000 lines and, when the file is larger, says so explicitly
     * and keeps both the head and the tail - a Java stack trace starts at the throw site near the
     * end, while the launch preamble at the top identifies the environment.
     */
    private fun crashLogExcerpt(logFile: File, maxLines: Int = 8000): String {
        if (!logFile.isFile) return ""
        val lines = runCatching { logFile.readLines() }.getOrElse { return "" }
        if (lines.size <= maxLines) return lines.joinToString("\n")
        val head = maxLines / 4
        val tail = maxLines - head
        return buildString {
            appendLine("--- log truncated for the inline crash file (${lines.size} lines total) ---")
            appendLine("--- the full log is in the diagnostics ZIP: Share -> Diagnostics ---")
            appendLine()
            appendLine(lines.take(head).joinToString("\n"))
            appendLine()
            appendLine("... ${lines.size - maxLines} lines omitted in the middle ...")
            appendLine()
            append(lines.takeLast(tail).joinToString("\n"))
        }
    }

    private fun writeCrashReport(config: PendingLaunchConfig, header: String, body: String) {
        runCatching {
            val crashDir = File(filesDir, "crashes").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            val outFile = File(crashDir, "crash_$stamp.txt")
            val content = buildString {
                appendLine("=== $header ===")
                appendLine("TimestampMs: $stamp")
                appendLine("Instance: ${config.instanceName} (${config.instanceId.ifBlank { "preview" }})")
                appendLine("Minecraft: ${config.minecraftVersion.ifBlank { "unknown" }} | Java ${config.javaMajor}")
                appendLine("Renderer: ${config.rendererId} | ABI: ${AbiUtils.activeProcessAbi()}")
                appendLine("Launch id: $launchId")
                appendLine("Launch stage: $launchStage")
                appendLine("Exit hook code: ${exitHookCode ?: "none"} (isSignal=$exitHookWasSignal)")
                appendLine("VMLauncher.launchJVM returned: ${DiagnosticsCollector.jliReturnCode ?: "did not return"}")
                runCatching {
                    val attribution = timeline.attribute(exitHookCode, exitHookWasSignal, DiagnosticsCollector.jliReturnCode)
                    appendLine("Exit attribution: ${attribution.origin}")
                    appendLine("Implies LoadJavaVM failure: ${attribution.impliesLoadJavaVmFailure}")
                    appendLine(timeline.render())
                }
                if (processJliBlockers.isNotEmpty()) {
                    appendLine("JLI pre-launch adjustments:")
                    synchronized(processJliBlockers) { processJliBlockers.toList() }.forEach { appendLine("  $it") }
                }
                appendLine("argv[0] passed to JLI: ${config.launchArgs.firstOrNull()?.take(120) ?: "(none)"}")
                if (config.jreRoot.isNotBlank()) {
                    val expectedAbi = AbiUtils.activeProcessAbi()
                    val root = File(config.jreRoot)
                    val libJli = File(config.libJliPath)
                    appendLine("JRE root: ${root.absolutePath} (canonical=${runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)}, exists=${root.isDirectory})")
                    appendLine("libjli: ${libJli.absolutePath} (exists=${libJli.isFile}, ELF_ABI=${AbiUtils.readElfAbi(libJli) ?: "unknown"})")
                    val javaCandidates = listOf(File(root, "bin/java"), File(root, "jre/bin/java"))
                    val javaFile = javaCandidates.firstOrNull { it.exists() || runCatching { Files.isSymbolicLink(it.toPath()) }.getOrDefault(false) }
                        ?: javaCandidates.first()
                    appendLine("Android API: ${Build.VERSION.SDK_INT} | targetSdk: ${applicationInfo.targetSdkVersion}")
                    appendLine(JavaLaunchDiagnostics.inspect(javaFile, expectedAbi, Build.VERSION.SDK_INT, applicationInfo.targetSdkVersion).toReportString())
                    val processPath = config.environment["LD_LIBRARY_PATH"] ?: config.ldLibraryPath
                    appendLine("Process LD_LIBRARY_PATH contains JRE lib/server: ${containsJreServerPath(processPath, config.jreRoot)}")
                    val runtimePath = config.runtimeLibraryPath.ifBlank { config.ldLibraryPath }
                    appendLine("Android linker path contains JRE lib/server: ${containsJreServerPath(runtimePath, config.jreRoot)}")
                    appendLine("Process LD_LIBRARY_PATH entries:")
                    processPath.split(File.pathSeparator).filter { it.isNotBlank() }.take(32)
                        .forEach { appendLine("  ${it.take(240)}") }
                    appendLine("Android linker search path entries:")
                    runtimePath.split(File.pathSeparator).filter { it.isNotBlank() }.take(40)
                        .forEach { appendLine("  ${it.take(240)}") }
                }
                appendLine()
                appendLine(body)
            }
            outFile.writeText(content)
        }
    }

    private fun exitToLauncher(config: PendingLaunchConfig) {
        android.util.Log.e("KryonGame", "exitToLauncher: isExiting=$isExiting jvmStarted=$jvmStarted")
        if (isExiting) return
        isExiting = true
        releaseAllInputsAction?.invoke()
        ZLNativeInvoker.sExitListener = null
        ZLNativeInvoker.sClipboardHandler = null
        ZLNativeInvoker.sLinkHandler = null
        if (hostBridgeLoaded) {
            CallbackBridge.setGraphicOutputListener(null)
        }
        if (relaunchOnExit) {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
        }
        finishAndRemoveTask()
        if (jvmStarted) {
            Process.killProcess(Process.myPid())
            exitProcess(0)
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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
        private const val GLFW_KEY_ENTER = 257
        private const val GLFW_KEY_F5 = 294
        private const val GLFW_KEY_LEFT_SHIFT = 340
        private const val GLFW_KEY_LEFT_CONTROL = 341
        private const val GLFW_MOUSE_BUTTON_LEFT = 0
        private const val GLFW_MOUSE_BUTTON_RIGHT = 1
        private const val GLFW_MOUSE_BUTTON_MIDDLE = 2
    }
}

@Composable
private fun BedrockJoystickPad(
    size: Dp,
    editMode: Boolean,
    hostBridgeLoaded: Boolean,
    heldGlfwKeys: MutableSet<Int>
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
        if (hostBridgeLoaded) {
            if ((diff and 1) != 0) {
                CallbackBridge.sendKeyPress(87, (newMask and 1) != 0)
                if ((newMask and 1) != 0) heldGlfwKeys.add(87) else heldGlfwKeys.remove(87)
            }
            if ((diff and 2) != 0) {
                CallbackBridge.sendKeyPress(65, (newMask and 2) != 0)
                if ((newMask and 2) != 0) heldGlfwKeys.add(65) else heldGlfwKeys.remove(65)
            }
            if ((diff and 4) != 0) {
                CallbackBridge.sendKeyPress(83, (newMask and 4) != 0)
                if ((newMask and 4) != 0) heldGlfwKeys.add(83) else heldGlfwKeys.remove(83)
            }
            if ((diff and 8) != 0) {
                CallbackBridge.sendKeyPress(68, (newMask and 8) != 0)
                if ((newMask and 8) != 0) heldGlfwKeys.add(68) else heldGlfwKeys.remove(68)
            }
            if ((diff and 16) != 0) {
                CallbackBridge.sendKeyPress(341, (newMask and 16) != 0)
                if ((newMask and 16) != 0) heldGlfwKeys.add(341) else heldGlfwKeys.remove(341)
            }
        }
        activeMask = newMask
    }

    DisposableEffect(Unit) {
        onDispose {
            applyMask(0)
        }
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
            .semantics { contentDescription = "Movement Joystick" }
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

    DisposableEffect(enabled) {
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
            .clip(RoundedCornerShape(10.dp))
            .background(if (pressed) Color(0xCC38BDF8) else Color(0x771E222D))
            .border(2.dp, if (pressed) Color.White else Color(0x8894A3B8), RoundedCornerShape(10.dp))
            .semantics {
                role = Role.Button
                contentDescription = label
            }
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
            .semantics {
                role = Role.Button
                contentDescription = "$label toggle"
            }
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
            .size(44.dp)
            .alpha(alpha)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x881E222D))
            .border(1.5.dp, Color(0x8894A3B8), RoundedCornerShape(8.dp))
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            }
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
