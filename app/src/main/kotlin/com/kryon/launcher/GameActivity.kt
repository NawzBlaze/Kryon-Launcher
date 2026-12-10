package com.kryon.launcher

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ControlCamera
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kryon.launcher.core.model.AxisHysteresis
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.model.HudButtonSlot
import com.kryon.launcher.core.model.HudLayoutSpec
import com.kryon.launcher.core.model.HudRect
import com.kryon.launcher.core.model.SprintFlickDetector
import com.kryon.launcher.core.model.TouchInputPolicy
import com.kryon.launcher.ui.HudHaptics
import com.kryon.launcher.core.model.ToggleMode
import com.kryon.launcher.core.runtime.AbiUtils
import com.kryon.launcher.core.runtime.GlfwInputMapper
import com.kryon.launcher.core.runtime.JavaLaunchDiagnostics
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.SurfaceScaleHelper
import com.kryon.launcher.ui.ControlLayoutStore
import com.movtery.zalithlauncher.bridge.LoggerBridge
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader
import com.movtery.zalithlauncher.bridge.ZLBridge
import com.movtery.zalithlauncher.bridge.ZLNativeInvoker
import com.oracle.dalvik.VMLauncher
import kotlinx.coroutines.delay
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
    val launchArgs: List<String> = emptyList(),
    val environment: Map<String, String> = emptyMap(),
    /** Account identity used to re-read the token at launch time; tokens are never written here. */
    val accountId: String = "",
    /** True when the launch needs a Microsoft/Ely.by session token from the account store. */
    val needsSessionToken: Boolean = false
)

class GameActivity : ComponentActivity() {

    @Volatile
    private var jvmStarted = false
    /** True while a valid game surface is attached; JVM boot aborts if it disappears. */
    @Volatile
    private var surfaceAlive = false
    @Volatile
    private var launchStage = "Game activity setup"
    @Volatile
    private var isExiting = false
    /** Non-secret facts that can stop JLI from starting, written into the crash report. */
    private val processJliBlockers = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var relaunchOnExit = false
    private var hostBridgeLoaded = false
    /** The extra-key button is removed entirely unless a voice-chat mod is installed. */
    private var voiceChatModPresent = false
    /** Native engine directory actually used this session; falls back when the config value is blank. */
    private var resolvedEngineDir: String = ""
    private var releaseAllInputsAction: (() -> Unit)? = null
    private var backAction: (() -> Unit)? = null
    private var gamepadDirectEnabled = false
    private var lastPointerButtons = 0
    /** Previous process crash handler, restored in [onDestroy] so recreation cannot stack handlers. */
    private var previousUncaughtHandler: Thread.UncaughtExceptionHandler? = null
    /** Mirrors the Compose keyboard bar so dispatchKeyEvent can let text fields consume keys. */
    @Volatile
    private var isTextInputOpen = false
    // GLFW key codes currently held (touch, joystick, hardware keyboard) so that pause,
    // focus loss or surface teardown can release exactly those instead of a hardcoded list.
    private val heldGlfwKeys = mutableSetOf<Int>()
    /** Held in memory only for the launch call; never written to disk or logs. */
    private var gameSessionToken: String? = null
    /** Non-null once the JVM log shows an OpenAL/sound-engine failure; surfaced in HUD + crash reports. */
    @Volatile
    private var audioFailureHint: String? = null
    @Volatile
    private var exitListenerHandled = false
    private val json = Json { ignoreUnknownKeys = true }

    /** Wall-clock origin for startup stage measurements (Activity construction). */
    private val bootStartedAtMs = android.os.SystemClock.elapsedRealtime()
    private var bootLogFile: File? = null

    /**
     * Records one startup stage with elapsed milliseconds, to logcat and the Kryon log.
     * Users reporting a slow boot can share these lines to show exactly where time goes.
     */
    @Synchronized
    private fun bootMark(stage: String) {
        val line = "BOOT[+${android.os.SystemClock.elapsedRealtime() - bootStartedAtMs}ms] $stage"
        android.util.Log.i("KryonBoot", line)
        runCatching {
            bootLogFile?.let { file ->
                file.parentFile?.mkdirs()
                file.appendText(line + "\n")
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // KR-05: Ignore duplicate launch intents while a JVM is already active in :game.
        if (jvmStarted || jvmStartedProcessWide) {
            android.util.Log.w("KryonGame", "Ignoring duplicate GameActivity intent while JVM is active")
            return
        }
        setIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC

        val previewRequested = intent.getBooleanExtra(EXTRA_PREVIEW_ONLY, false)
        voiceChatModPresent = intent.getBooleanExtra(EXTRA_VOICE_CHAT_PRESENT, false)
        val configPath = intent.getStringExtra(EXTRA_CONFIG_PATH).orEmpty()
        var config = if (previewRequested) {
            PendingLaunchConfig()
        } else {
            readOrReuseConfig(configPath) ?: run {
                finish()
                return
            }
        }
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
            config = config.copy(
                launchArgs = config.launchArgs.map { arg ->
                    if (arg == LaunchArgsBuilder.TOKEN_PLACEHOLDER) token else arg
                }
            )
        }
        relaunchOnExit = config.relaunchLauncherOnExit
        if (config.libJliPath.isNotBlank()) {
            saveLaunchCheckpoint(config, "GameActivity opened; preparing Minecraft runtime")
        }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler().also { previousUncaughtHandler = it }
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            writeCrashReport(
                config = config,
                header = "Android Uncaught Exception on thread ${t.name}",
                body = e.stackTraceToString()
            )
            previousHandler?.uncaughtException(t, e)
        }

        // Resolve the native engine directory BEFORE Compose's first layout pass: the
        // SurfaceView layout listener references CallbackBridge, and the CallbackBridge/
        // ZLBridge/LoggerBridge <clinit>s load libpojavexec.so through NativeLibraryLoader.
        // A corrupt or missing config file, or a stale pending launch JSON, can leave
        // nativeEngineDir blank; fall back to the standard runtimes path (mirrors
        // RendererPackManager.nativeEngineDir) so the loader is never left unconfigured -
        // otherwise the static initializers threw UnsatisfiedLinkError("Native engine
        // directory is not configured.") and killed the activity before the first frame.
        resolvedEngineDir = config.nativeEngineDir.ifBlank {
            File(filesDir, "runtimes/native_engine").absolutePath
        }
        if (config.libJliPath.isNotBlank()) {
            NativeLibraryLoader.configureEngineDir(resolvedEngineDir)
            hostBridgeLoaded = NativeLibraryLoader.ensureLoaded()
            saveLaunchCheckpoint(
                config,
                if (hostBridgeLoaded) "Native engine libraries loaded" else "Native engine load failed: ${NativeLibraryLoader.getLastError() ?: "unknown error"}"
            )
            android.util.Log.e("KryonGame", "onCreate: hostBridgeLoaded=$hostBridgeLoaded err=${NativeLibraryLoader.getLastError()} engine=$resolvedEngineDir jli=${config.libJliPath} args=${config.launchArgs.size}")
        } else {
            // Touch controls editor preview: stays native-free (no engine load, no surface
            // bridge attach, no JVM boot). The bridge static initializers are load-tolerant,
            // so the first layout pass cannot crash on a missing engine pack.
            android.util.Log.e("KryonGame", "onCreate: preview-only session (touch controls editor), host bridge not loaded")
        }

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
                exitListenerHandled = true
                android.util.Log.e("KryonGame", "sExitListener(early): code=$code isSignal=$isSignal")
                if (code != 0 || isSignal) {
                    val logTail = runCatching {
                        if (logFile.isFile) logFile.readLines().takeLast(60).joinToString("\n") else ""
                    }.getOrDefault("")
                    writeCrashReport(config, "Minecraft JVM Exit ($code)", "Early JVM exit code=$code isSignal=$isSignal\n\n$logTail")
                }
            }
        }

        bootLogFile = logFile
        bootMark("GameActivity.onCreate: launch config ready (preview=$previewRequested)")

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
            var selectedHudId by remember { mutableStateOf("joystick") }
            var showControls by remember { mutableStateOf(true) }
            var isGrabbed by remember { mutableStateOf(false) }
            var lookPointerDown by remember { mutableStateOf(false) }
            var showConsole by remember { mutableStateOf(false) }
            var showHudMenu by remember { mutableStateOf(false) }
            // Only optional chrome may dim while looking; primary controls NEVER fade.
            // Floored at 0.45 and disabled when a menu, the editor or a text field is open.
            val hudFadeAlpha by animateFloatAsState(
                targetValue = if (lookPointerDown && isGrabbed && !editMode && !showHudMenu && !isTextInputOpen) 0.45f else 1f,
                animationSpec = tween(durationMillis = 120),
                label = "hudFade"
            )
            var showChatIme by remember { mutableStateOf(false) }
            SideEffect { isTextInputOpen = showChatIme }
            // One flag: while any HUD panel or the keyboard bar is open, gameplay pads
            // must not consume touches (they are drawn UNDER the panel).
            val hudInteractive = !showHudMenu && !showChatIme
            var showExitConfirm by remember { mutableStateOf(false) }
            var chatDraft by remember { mutableStateOf("") }
            // Floating keyboard bar position (drag handle), remembered while the activity lives.
            var keyboardBarOffsetX by remember { mutableStateOf(0f) }
            var keyboardBarOffsetY by remember { mutableStateOf(0f) }
            var sneakLocked by remember { mutableStateOf(false) }
            var sprintLocked by remember { mutableStateOf(false) }
            var selectedSlot by remember { mutableIntStateOf(0) }
            var currentFps by remember { mutableIntStateOf(0) }
            var firstFrameRendered by remember { mutableStateOf(false) }
            var jvmExitedCode by remember { mutableStateOf<Int?>(null) }
            var audioIssue by remember { mutableStateOf<String?>(null) }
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
                    // Ring buffer: cap at 200 lines without O(n) shift + full recompose.
                    // The old removeAt(0) on a mutableStateListOf is O(n) and triggers a
                    // recompose of the whole LazyColumn on every log line under verbose JVM
                    // logging, which can stutter the game HUD on low-end devices.
                    if (consoleLines.size >= 200) {
                        consoleLines.removeAt(0)
                    }
                    consoleLines.add(line)
                }
            }

            fun detectAudioIssue(line: String) {
                if (audioFailureHint != null) return
                val normalized = line.lowercase()
                val hint = when {
                    "unsatisfiedlinkerror" in normalized && "openal" in normalized ->
                        "OpenAL library failed to load; game audio is unavailable."
                    "al lib" in normalized && ("error" in normalized || "failed" in normalized) ->
                        "OpenAL reported a device error; game audio may be silent."
                    "failed to open" in normalized && ("audio" in normalized || "sound" in normalized || "device" in normalized || "openal" in normalized) ->
                        "Minecraft could not open an audio device; game audio may be silent."
                    "sound engine" in normalized && ("error" in normalized || "fail" in normalized || "shut down" in normalized || "stopped" in normalized) ->
                        "Minecraft's sound engine failed; game audio may be silent."
                    else -> null
                } ?: return
                audioFailureHint = hint
                appendLog("[Kryon Audio] $hint If the game stays silent, check media volume; if it persists, share latest_kryon.log.")
                runOnUiThread { audioIssue = hint }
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

            // Short label for a GLFW key code, used by the custom "Key" HUD button.
            fun glfwKeyLabel(code: Int): String = when {
                code == GLFW_KEY_TAB -> "Tab"
                code == GLFW_KEY_ENTER -> "Enter"
                code in GLFW_KEY_A..(GLFW_KEY_A + 25) -> ('A' + (code - GLFW_KEY_A)).toString()
                else -> "Key"
            }

            val hapticView = LocalView.current
            // Central haptic entry point: respects the user's toggle/intensity and never
            // fires while editing the HUD.
            fun haptic(key: String, longPulse: Boolean = false) {
                if (!layoutConfig.hapticsEnabled || editMode) return
                HudHaptics.perform(hapticView, key, layoutConfig.hapticIntensity, longPulse)
            }

            /**
             * Puts [text] on the clipboard and pastes it into the focused field as ONE
             * atomic event: Unicode/IME-safe, cursor-aware, and it works in chat, signs,
             * books and anvils - unlike replaying characters one by one.
             */
            fun injectTextFromClipboard(text: String): Boolean {
                if (!hostBridgeLoaded) return false
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("KryonType", text))
                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
                    CallbackBridge.sendKeyPress(86 /* GLFW_KEY_V */, true)
                    CallbackBridge.sendKeyPress(86 /* GLFW_KEY_V */, false)
                    CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                    return true
                }
                // Clipboard unavailable: fall back to character replay.
                text.forEach { CallbackBridge.sendChar(it) }
                return text.isNotEmpty()
            }

            /** Select-all + delete instead of a storm of synthetic backspaces. */
            fun clearFocusedField() {
                if (!hostBridgeLoaded) return
                CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
                CallbackBridge.sendKeyPress(GLFW_KEY_A, true)
                CallbackBridge.sendKeyPress(GLFW_KEY_A, false)
                CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                CallbackBridge.sendKeyPress(GLFW_KEY_BACKSPACE, true)
                CallbackBridge.sendKeyPress(GLFW_KEY_BACKSPACE, false)
            }

            // Single effective accessor (defined in ControlLayoutConfig): optional buttons
            // stay hidden until enabled, and editing them never flips them visible.
            fun hudSlot(id: String): HudButtonSlot = layoutConfig.hudSlot(id)

            DisposableEffect(Unit) {
                releaseAllInputsAction = ::releaseAllKeys
                backAction = {
                    when {
                        showChatIme -> showChatIme = false
                        showConsole -> showConsole = false
                        showHudMenu -> showHudMenu = false
                        editMode -> {
                            ControlLayoutStore.save(filesDir, layoutConfig)
                            editMode = false
                        }
                        isPreviewOnly -> exitToLauncher(config)
                        jvmExitedCode != null -> exitToLauncher(config)
                        !isGrabbed -> {
                            // Inside Minecraft menus/settings/inventory: Back goes back one screen
                            if (hostBridgeLoaded) {
                                CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, true)
                                CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, false)
                            }
                        }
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

            // Track the native pointer grab state so the hotbar touch strip can detach
            // whenever the game releases the pointer (inventory, chests, menus): with the
            // pointer free, taps must reach the game surface as native clicks.
            DisposableEffect(Unit) {
                CallbackBridge.sGrabStateListener = CallbackBridge.GrabStateListener { grabbed ->
                    isGrabbed = grabbed
                }
                onDispose {
                    CallbackBridge.sGrabStateListener = null
                }
            }

            LaunchedEffect(hostBridgeLoaded) {
                if (hostBridgeLoaded) {
                    runCatching {
                        LoggerBridge.setListener { text ->
                            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                                android.util.Log.e("KryonJvmLog", line.take(800))
                                appendLog(line)
                                detectAudioIssue(line)
                            }
                        }
                        CallbackBridge.setGraphicOutputListener(
                            CallbackBridge.GraphicOutputListener {
                                if (!firstFrameRendered) {
                                    firstFrameRendered = true
                                    bootMark("Minecraft rendered its first frame")
                                    saveLaunchCheckpoint(config, "Minecraft rendered its first frame")
                                }
                                jvmStatus = "${config.instanceName} • Rendering"
                            }
                        )
                        ZLNativeInvoker.sExitListener = ZLNativeInvoker.ExitListener { code, isSignal ->
                            exitListenerHandled = true
                            appendLog("JVM exit signal received (code=$code, isSignal=$isSignal)")
                            if (code != 0 || isSignal) {
                                val note = if (isSignal) {
                                    "Terminated by native signal ($code). Note: raw GPU/C native signals do not produce a Java stack trace; check hs_err.log and latest_kryon.log below."
                                } else {
                                    "JVM exited with non-zero code $code."
                                }
                                val logTail = runCatching {
                                    if (logFile.isFile) logFile.readLines().takeLast(60).joinToString("\n") else ""
                                }.getOrDefault("")
                                writeCrashReport(config, "Minecraft JVM Exit ($code)", "$note\n\n$logTail")
                            }
                            runOnUiThread {
                                jvmExitedCode = code
                                jvmStatus = if (code == 0 && !isSignal) "Exited cleanly" else "Exited ($code)"
                                if (code != 0 || isSignal) showConsole = true
                            }
                        }
                    }.onFailure { err ->
                        appendLog("LoggerBridge init error: ${err.message}")
                    }
                } else if (!isPreviewOnly) {
                    val reason = NativeLibraryLoader.getLastError()
                        ?: "Host engine missing in $resolvedEngineDir"
                    appendLog("NATIVE ENGINE ERROR: $reason")
                    showConsole = true
                }
            }

            // Live FPS chip: the native engine already tracks real rendered frames
            // (CallbackBridge.getCurrentFps), so poll it cheaply instead of faking a counter.
            LaunchedEffect(layoutConfig.showFps, hostBridgeLoaded) {
                if (!layoutConfig.showFps || !hostBridgeLoaded) return@LaunchedEffect
                while (true) {
                    currentFps = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)
                    delay(500)
                }
            }

            // Auto-open the keyboard bar when the game focuses a text field. Minecraft
            // signals this by switching to an I-beam cursor; we only react to the
            // transition into I-beam so closing the bar does not immediately reopen it.
            LaunchedEffect(isGrabbed, hostBridgeLoaded) {
                if (isGrabbed || !hostBridgeLoaded) return@LaunchedEffect
                var lastShape = runCatching { CallbackBridge.sCursorShape }.getOrDefault(0)
                while (true) {
                    val shape = runCatching { CallbackBridge.sCursorShape }.getOrDefault(0)
                    if (shape != lastShape) {
                        if (shape == GLFW_IBEAM_CURSOR && !showChatIme) {
                            chatDraft = ""
                            showChatIme = true
                        }
                        lastShape = shape
                    }
                    delay(250)
                }
            }

            // Live render scale: the surface plumbing already supports resizing, so the
            // setting is no longer captured once per launch.
            var liveScalePercent by remember { mutableIntStateOf(config.scalePercent.coerceIn(50, 100)) }
            val scaleState = rememberUpdatedState(liveScalePercent)

            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                var gameSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }
                var lastSetGameW by remember { mutableIntStateOf(-1) }
                var lastSetGameH by remember { mutableIntStateOf(-1) }

                /**
                 * Resizes the live game surface: buffer size, bridge window size and the
                 * native screen-size event all move together.
                 */
                fun applyLiveScale(percent: Int) {
                    val clamped = percent.coerceIn(50, 100)
                    liveScalePercent = clamped
                    val surfaceView = gameSurfaceView ?: return
                    val physW = surfaceView.width.coerceAtLeast(1)
                    val physH = surfaceView.height.coerceAtLeast(1)
                    val scaled = SurfaceScaleHelper.computeScaledSize(physW, physH, clamped)
                    if (scaled.gameWidth == lastSetGameW && scaled.gameHeight == lastSetGameH) return
                    lastSetGameW = scaled.gameWidth
                    lastSetGameH = scaled.gameHeight
                    surfaceView.holder.setFixedSize(scaled.gameWidth, scaled.gameHeight)
                    CallbackBridge.windowWidth = scaled.gameWidth
                    CallbackBridge.windowHeight = scaled.gameHeight
                    CallbackBridge.physicalWidth = physW
                    CallbackBridge.physicalHeight = physH
                    runCatching { CallbackBridge.nativeSendScreenSize(scaled.gameWidth, scaled.gameHeight) }
                    bootMark("live scale $clamped% -> ${scaled.gameWidth}x${scaled.gameHeight}")
                }

                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                                val physW = v.width
                                val physH = v.height
                                if (physW > 0 && physH > 0) {
                                    val scaled = SurfaceScaleHelper.computeScaledSize(physW, physH, scaleState.value)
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
                                    val scaled = SurfaceScaleHelper.computeScaledSize(physW, physH, scaleState.value)
                                    if (scaled.gameWidth != lastSetGameW || scaled.gameHeight != lastSetGameH) {
                                        lastSetGameW = scaled.gameWidth
                                        lastSetGameH = scaled.gameHeight
                                        holder.setFixedSize(scaled.gameWidth, scaled.gameHeight)
                                    }

                                    var surfaceAttached = false
                                    if (hostBridgeLoaded) {
                                        runCatching {
                                            ZLBridge.setupBridgeWindow(holder.surface)
                                            surfaceAttached = true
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
                                        bootMark("game surface ${if (surfaceAttached) "attached" else "attach FAILED"} ${scaled.gameWidth}x${scaled.gameHeight}")
                                    }
                                    surfaceAlive = surfaceAttached

                                    if (hostBridgeLoaded && surfaceAlive && !isPreviewOnly && config.launchArgs.isNotEmpty() && !jvmStarted && !jvmStartedProcessWide) {
                                        saveLaunchCheckpoint(config, "Android surface ready; starting JVM")
                                        jvmStarted = true
                                        jvmStartedProcessWide = true
                                        exitListenerHandled = false
                                        android.util.Log.e("KryonGame", "surfaceCreated: starting KryonJvmThread ${scaled.gameWidth}x${scaled.gameHeight}")
                                        bootMark("starting KryonJvmThread")
                                        thread(name = "KryonJvmThread") {
                                            bootJvmThroughZalithBridge(
                                                config = config,
                                                width = scaled.gameWidth,
                                                height = scaled.gameHeight,
                                                log = ::appendLog
                                            ) { exitCode ->
                                                runOnUiThread {
                                                    jvmExitedCode = exitCode
                                                    jvmStatus = if (exitCode == 0) "Exited cleanly" else "Exited ($exitCode)"
                                                    if (exitCode != 0) showConsole = true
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
                                        appendLog("Ignoring surface resize to ${surfaceWidth}x${surfaceHeight}")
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
                                    surfaceAlive = false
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
                        .pointerInput(editMode, hostBridgeLoaded, layoutConfig.lookSensitivity, layoutConfig.invertY) {
                            if (editMode || !hostBridgeLoaded) return@pointerInput
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val viewW = size.width.toFloat().coerceAtLeast(1f)
                                val viewH = size.height.toFloat().coerceAtLeast(1f)
                                val gameW = CallbackBridge.windowWidth.coerceAtLeast(1)
                                val gameH = CallbackBridge.windowHeight.coerceAtLeast(1)

                                if (!CallbackBridge.isGrabbing) {
                                    // Menu / Inventory / GUI mode:
                                    // Move cursor to touch point first, then handle tap, drag, or long-press right-click.
                                    val (gx, gy) = SurfaceScaleHelper.viewToGameCoords(
                                        down.position.x, down.position.y, viewW, viewH, gameW, gameH
                                    )
                                    CallbackBridge.sendCursorPos(gx, gy)
                                    val downTimeMs = System.currentTimeMillis()
                                    var prevPos = down.position
                                    var movedSignificantly = false
                                    var leftButtonDown = false
                                    var rightClickSent = false
                                    var scrollPrevY = 0f
                                    var isScrolling = false
                                    var didMultiTouchScroll = false

                                    try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        // Two-finger drag = mouse-wheel scroll (server list, settings,
                                        // inventory). Minecraft's Java GUI does not scroll by dragging
                                        // like a native Android list, so forward it as a wheel event.
                                        if (event.changes.size >= 2) {
                                            val avgY = event.changes.map { it.position.y }.average().toFloat()
                                            if (!isScrolling) {
                                                isScrolling = true
                                                didMultiTouchScroll = true
                                                scrollPrevY = avgY
                                            } else {
                                                val dy = avgY - scrollPrevY
                                                scrollPrevY = avgY
                                                if (kotlin.math.abs(dy) >= 1f) {
                                                    CallbackBridge.sendScroll(0.0, (dy / 24f).toDouble())
                                                }
                                            }
                                            event.changes.forEach { it.consume() }
                                            continue
                                        }
                                        isScrolling = false
                                        if (didMultiTouchScroll) {
                                            // Never turn the end of a scroll gesture into a tap.
                                            if (!change.pressed) break
                                            continue
                                        }
                                        val (cx, cy) = SurfaceScaleHelper.viewToGameCoords(
                                            change.position.x, change.position.y, viewW, viewH, gameW, gameH
                                        )
                                        if (!change.pressed) {
                                            // A tap must click where the finger went DOWN. The lift
                                            // point drifts a few pixels and used to land on the
                                            // neighbouring inventory slot or text field
                                            // ("tapped the 5th slot, the 4th activated").
                                            if (!movedSignificantly) {
                                                CallbackBridge.sendCursorPos(gx, gy)
                                            } else {
                                                CallbackBridge.sendCursorPos(cx, cy)
                                            }
                                            if (!rightClickSent) {
                                                if (!leftButtonDown) {
                                                    CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true)
                                                }
                                                CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false)
                                            }
                                            break
                                        }
                                        val distFromDown = hypot(
                                            change.position.x - down.position.x,
                                            change.position.y - down.position.y
                                        )
                                        if (!movedSignificantly && distFromDown > 12f) {
                                            movedSignificantly = true
                                            if (!rightClickSent && !leftButtonDown) {
                                                CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true)
                                                leftButtonDown = true
                                            }
                                        }
                                        if (!movedSignificantly && !rightClickSent &&
                                            System.currentTimeMillis() - downTimeMs >= 380L
                                        ) {
                                            // Long-press without drag = Right-Click (split stack / half-stack)
                                            rightClickSent = true
                                            CallbackBridge.sendCursorPos(cx, cy)
                                            CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, true)
                                            CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false)
                                        }
                                        if (change.position != prevPos) {
                                            CallbackBridge.sendCursorPos(cx, cy)
                                            prevPos = change.position
                                        }
                                    }
                                    } finally {
                                        // Pointer cancellation (edit mode, changed keys, surface loss)
                                        // must not leave the game with the left button stuck down.
                                        if (leftButtonDown) {
                                            CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false)
                                        }
                                    }
                                } else {
                                    // In-world grabbed camera mode: relative look delta.
                                    // Apply the user-configured sensitivity multiplier and optional
                                    // Y-axis inversion. Before Phase 3, the raw delta was sent
                                    // with no multiplier (fixed 1.0x sensitivity, no invert option).
                                    val sensitivity = layoutConfig.lookSensitivity.coerceIn(0.1f, 5.0f)
                                    val invert = layoutConfig.invertY
                                    var prevPos = down.position
                                    val downAtMs = System.currentTimeMillis()
                                    var travelPx = 0f
                                    var lifted = false
                                    lookPointerDown = true
                                    try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Move) {
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            travelPx += kotlin.math.abs(change.position.x - prevPos.x) +
                                                kotlin.math.abs(change.position.y - prevPos.y)
                                            val rawDx = (change.position.x - prevPos.x) * (gameW / viewW)
                                            val rawDy = (change.position.y - prevPos.y) * (gameH / viewH)
                                            val dx = rawDx * sensitivity
                                            val dy = if (invert) -rawDy * sensitivity else rawDy * sensitivity
                                            if (dx != 0f || dy != 0f) {
                                                CallbackBridge.sendCursorDelta(dx, dy)
                                            }
                                            prevPos = change.position
                                            change.consume()
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) {
                                            lifted = true
                                            break
                                        }
                                    }
                                    } finally {
                                        lookPointerDown = false
                                    }
                                    // MCPE behaviour: a short, still touch in the world is one
                                    // attack swing. Dragging to look never swings.
                                    if (lifted && layoutConfig.tapToAttack &&
                                        TouchInputPolicy.isAttackTap(travelPx, System.currentTimeMillis() - downAtMs)
                                    ) {
                                        CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true)
                                        CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false)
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
                    // Top-Centre Quick Bar: a single Back/Pause (Esc) button. F5, Inventory,
                    // Drop and the keyboard live in the HUD menu to keep the screen clean.
                    val topBarSlot = hudSlot("topbar")
                    Surface(
                        color = Color(0x880B0D14),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset {
                                IntOffset(topBarSlot.offsetX.roundToInt(), topBarSlot.offsetY.roundToInt())
                            }
                            .padding(top = 6.dp, end = 56.dp)
                            .alpha(topBarSlot.opacity.coerceIn(0.10f, 1.0f))
                            .border(
                                width = if (editMode && selectedHudId == "topbar") 2.dp else 1.dp,
                                color = if (editMode && selectedHudId == "topbar") Color(0xFF38BDF8) else Color(0x4494A3B8),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .then(
                                if (editMode) {
                                    Modifier.pointerInput("dragTopbar") {
                                        detectDragGestures(
                                            onDragStart = { selectedHudId = "topbar" },
                                            onDrag = { _, dragAmount ->
                                                val cur = hudSlot("topbar")
                                                val updated = cur.copy(
                                                    offsetX = cur.offsetX + dragAmount.x,
                                                    offsetY = cur.offsetY + dragAmount.y
                                                )
                                                layoutConfig = layoutConfig.copy(
                                                    buttonSlots = layoutConfig.buttonSlots + ("topbar" to updated)
                                                )
                                            }
                                        )
                                    }
                                } else Modifier
                            )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!editMode) {
                                BedrockSquareIconBtn(
                                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back / Pause (Esc)",
                                    alpha = 1f
                                ) {
                                    if (hostBridgeLoaded) {
                                        CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, true)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, false)
                                    }
                                }
                            }
                        }
                    }

                    // Minimal Top-Right Controls: Eye toggle + single Menu pill
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 6.dp, end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                onClick = {
                                    releaseAllKeys()
                                    showControls = !showControls
                                },
                                color = Color(0x770B0D14),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(32.dp)
                                    .border(1.dp, Color(0x4494A3B8), CircleShape)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (showControls) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (showControls) "Hide Pad" else "Show Pad",
                                        tint = Color(0xFFE2E8F0),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (editMode) {
                                Surface(
                                    onClick = {
                                        releaseAllKeys()
                                        ControlLayoutStore.save(filesDir, layoutConfig)
                                        editMode = false
                                    },
                                    color = Color(0xCC34D399),
                                    shape = CircleShape,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = "Done editing HUD",
                                            tint = Color.Black,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    onClick = { showHudMenu = !showHudMenu },
                                    color = Color(0x770B0D14),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .border(1.dp, Color(0x4494A3B8), CircleShape)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (showHudMenu) Icons.Default.Close else Icons.Default.Menu,
                                            contentDescription = if (showHudMenu) "Close menu" else "Open game menu",
                                            tint = Color(0xFFE2E8F0),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (layoutConfig.showFps) {
                            Surface(
                                color = Color(0x880B0D14),
                                shape = RoundedCornerShape(10.dp)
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

                        if (showHudMenu && !editMode) {
                            // Left-side sheet: never covers x > 0.60 of the screen.
                            Surface(
                                color = Color(0xEB0B0D14),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .align(Alignment.Start)
                                    .fillMaxWidth(0.58f)
                                    .border(1.dp, Color(0x5564748B), RoundedCornerShape(14.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    HudMenuRow("Customize HUD") {
                                        showHudMenu = false
                                        releaseAllKeys()
                                        editMode = true
                                    }
                                    HudMenuRow(if (layoutConfig.showFps) "FPS Counter: On" else "FPS Counter: Off") {
                                        layoutConfig = layoutConfig.copy(showFps = !layoutConfig.showFps)
                                        ControlLayoutStore.save(filesDir, layoutConfig)
                                    }
                                    HudMenuRow("Keyboard / Type") {
                                        showHudMenu = false
                                        chatDraft = ""
                                        showChatIme = true
                                    }
                                    HudMenuRow("Inventory (E)") {
                                        showHudMenu = false
                                        if (hostBridgeLoaded) {
                                            CallbackBridge.sendKeyPress(GLFW_KEY_E, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_E, false)
                                        }
                                    }
                                    HudMenuRow("Drop Item (Q)") {
                                        showHudMenu = false
                                        if (hostBridgeLoaded) {
                                            CallbackBridge.sendKeyPress(81 /* GLFW_KEY_Q */, true)
                                            CallbackBridge.sendKeyPress(81 /* GLFW_KEY_Q */, false)
                                        }
                                    }
                                    HudMenuRow("Perspective (F5)") {
                                        showHudMenu = false
                                        if (hostBridgeLoaded) {
                                            CallbackBridge.sendKeyPress(GLFW_KEY_F5, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_F5, false)
                                        }
                                    }
                                    // Session-only for now: Phase 3 owns persisting the render scale.
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Render scale $liveScalePercent%",
                                            color = Color(0xFFE2E8F0),
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            SmallHudPill("-") { applyLiveScale(liveScalePercent - 5) }
                                            SmallHudPill("+") { applyLiveScale(liveScalePercent + 5) }
                                        }
                                    }
                                    HudMenuRow(if (showConsole) "Hide Console Logs" else "Console Logs") {
                                        showHudMenu = false
                                        showConsole = !showConsole
                                    }
                                    HudMenuRow(
                                        label = "Exit Game",
                                        textColor = Color(0xFFFB7185)
                                    ) {
                                        showHudMenu = false
                                        if (isPreviewOnly || jvmExitedCode != null) {
                                            exitToLauncher(config)
                                        } else {
                                            showExitConfirm = true
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Top-Left Status Chip: only visible while booting (disappears once first frame renders!)
                    if (!firstFrameRendered || audioIssue != null) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = 8.dp, start = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!firstFrameRendered) {
                                Surface(
                                    color = Color(0x990B0D14),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = jvmStatus,
                                        color = Color(0xFFE2E8F0),
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            audioIssue?.let { hint ->
                                Surface(
                                    color = Color(0xCC7C2D12),
                                    shape = RoundedCornerShape(10.dp),
                                    onClick = { audioIssue = null }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Audio: $hint",
                                            color = Color(0xFFFED7AA),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Dismiss audio warning",
                                            tint = Color(0xFFFED7AA),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Visible Top-Anchored Live Keyboard Input Bar (so keyboard never hides what you type!)
                    if (showChatIme) {
                        val focusRequester = remember { FocusRequester() }
                        val keyboardController = LocalSoftwareKeyboardController.current
                        LaunchedEffect(showChatIme) {
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        }
                        Surface(
                            color = Color(0xF20B0D14),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset {
                                    IntOffset(keyboardBarOffsetX.roundToInt(), keyboardBarOffsetY.roundToInt())
                                }
                                .padding(top = 48.dp)
                                .fillMaxWidth(0.62f)
                                .border(1.dp, Color(0x6638BDF8), RoundedCornerShape(16.dp))
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // Floating bar: drag this handle to move it anywhere on screen.
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pointerInput(Unit) {
                                            detectDragGestures { _, dragAmount ->
                                                keyboardBarOffsetX += dragAmount.x
                                                keyboardBarOffsetY += dragAmount.y
                                            }
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("⠿", color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelMedium)
                                    Text(
                                        "Drag to move • Type",
                                        color = Color(0xFF94A3B8),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = chatDraft,
                                        onValueChange = { newText ->
                                            // The bar is a scratchpad: nothing is forwarded
                                            // char-by-char. Composing text is only read from the
                                            // committed field value, and Send/Paste inject the
                                            // final string atomically.
                                            chatDraft = newText
                                        },
                                        placeholder = {
                                            Text(
                                                if (isGrabbed) "Type chat or /command..."
                                                else "Type here (updates game text box live)..."
                                            )
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.None,
                                            imeAction = if (isGrabbed) ImeAction.Send else ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onSend = {
                                                if (injectTextFromClipboard(chatDraft)) {
                                                    CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
                                                    CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
                                                }
                                                chatDraft = ""
                                                showChatIme = false
                                            },
                                            onDone = {
                                                keyboardController?.hide()
                                                showChatIme = false
                                            }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .focusRequester(focusRequester)
                                    )
                                    Button(onClick = {
                                        if (injectTextFromClipboard(chatDraft)) {
                                            CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
                                            CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
                                        }
                                        chatDraft = ""
                                        showChatIme = false
                                    }) { Text("Send") }
                                }
                                if (!isGrabbed) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SmallHudPill("Paste") {
                                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                                            if (clip.isNotEmpty()) injectTextFromClipboard(clip)
                                        }
                                        SmallHudPill("Tab") {
                                            if (hostBridgeLoaded) {
                                                CallbackBridge.sendKeyPress(GLFW_KEY_TAB, true)
                                                CallbackBridge.sendKeyPress(GLFW_KEY_TAB, false)
                                            }
                                            chatDraft = ""
                                        }
                                        SmallHudPill("Enter") {
                                            if (hostBridgeLoaded) {
                                                CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, true)
                                                CallbackBridge.sendKeyPress(GLFW_KEY_ENTER, false)
                                            }
                                        }
                                        SmallHudPill("Clear") {
                                            clearFocusedField()
                                            chatDraft = ""
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Live Console Drawer with Header, Copy & Close button
                    if (showConsole) {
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
                                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("KryonLogs", consoleLines.joinToString("\n")))
                                        }
                                        Surface(
                                            onClick = { showConsole = false },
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

                    // Non-Blocking Customize HUD Panel (Top-Center; every button drags & sets opacity independently!)
                    // Clean, Separate Per-Button Controls Overlay
                    // Movement/action pads are only useful in-world. In menus (inventory,
                    // server list, chat) the touch pointer handles everything, so showing
                    // nine buttons there is exactly the complexity that makes it hard to play.
                    // Edit mode shows everything so any button stays configurable.
                    if (showControls && (isGrabbed || editMode)) {
                        val stickAlignment = if (layoutConfig.leftHanded) Alignment.BottomEnd else Alignment.BottomStart
                        val actionsAlignment = if (layoutConfig.leftHanded) Alignment.BottomStart else Alignment.BottomEnd

                        fun hudDragModifier(id: String): Modifier = if (editMode) {
                            Modifier
                                .border(
                                    width = if (selectedHudId == id) 2.dp else 1.dp,
                                    color = if (selectedHudId == id) Color(0xFF38BDF8) else Color(0x6694A3B8),
                                    shape = CircleShape
                                )
                                .pointerInput("drag_$id") {
                                    detectDragGestures(
                                        onDragStart = { selectedHudId = id },
                                        onDrag = { _, dragAmount ->
                                            val cur = hudSlot(id)
                                            val updated = cur.copy(
                                                offsetX = cur.offsetX + dragAmount.x,
                                                offsetY = cur.offsetY + dragAmount.y
                                            )
                                            layoutConfig = layoutConfig.copy(
                                                buttonSlots = layoutConfig.buttonSlots + (id to updated)
                                            )
                                        }
                                    )
                                }
                                .clickable { selectedHudId = id }
                        } else Modifier

                        // 1. Movement Joystick (independent slot)
                        // Geometry comes from HudLayoutSpec (unit-tested); per-slot offsets stay
                        // additive user adjustments on top of the computed default.
                        val densityPx = LocalDensity.current.density
                        val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
                        val screenHeightDp = LocalConfiguration.current.screenHeightDp.toFloat()
                        val hudRects = HudLayoutSpec.rectsFor(
                            HudLayoutSpec.anchors(layoutConfig.leftHanded, layoutConfig.buttonScale),
                            screenWidthDp,
                            screenHeightDp
                        )
                        val actionsAlignEnd = actionsAlignment == Alignment.BottomEnd
                        val stickAlignEnd = stickAlignment == Alignment.BottomEnd

                        /** Converts a spec rect (top-left, dp) into an offset from the Box's natural corner. */
                        fun offsetFor(rect: HudRect, sizeDp: Float, alignEnd: Boolean): Pair<Float, Float> {
                            val sizePx = sizeDp * densityPx
                            val centerX = (rect.xDp + rect.widthDp / 2f) * densityPx
                            val centerY = (rect.yDp + rect.heightDp / 2f) * densityPx
                            val naturalLeft = if (alignEnd) screenWidthDp * densityPx - sizePx else 0f
                            val naturalTop = screenHeightDp * densityPx - sizePx
                            return (centerX - sizePx / 2f - naturalLeft) to (centerY - sizePx / 2f - naturalTop)
                        }

                        val joySlot = hudSlot("joystick")
                        val joyRect = hudRects.getValue("joystick")
                        val joySizeDp = joyRect.widthDp * joySlot.scale
                        val (joyDefX, joyDefY) = offsetFor(joyRect, joySizeDp, stickAlignEnd)
                        Box(
                            modifier = Modifier
                                .align(stickAlignment)
                                .offset {
                                    // Mirror the configured joystick offset like the action pads:
                                    // in left-handed mode the stick lives on the right, so a
                                    // "push right" offset must flip direction too.
                                    val mirroredJoyX = if (layoutConfig.leftHanded) {
                                        -layoutConfig.joystickOffsetX
                                    } else {
                                        layoutConfig.joystickOffsetX
                                    }
                                    IntOffset(
                                        (joyDefX + joySlot.offsetX + mirroredJoyX).roundToInt(),
                                        (joyDefY + joySlot.offsetY + layoutConfig.joystickOffsetY).roundToInt()
                                    )
                                }
                                .alpha(joySlot.opacity.coerceIn(0.10f, 1.0f))
                                .then(hudDragModifier("joystick"))
                        ) {
                            BedrockJoystickPad(
                                size = joySizeDp.dp,
                                editMode = editMode,
                                hostBridgeLoaded = hostBridgeLoaded,
                                heldGlfwKeys = heldGlfwKeys,
                                deadzone = layoutConfig.joystickDeadzone,
                                sprintMode = layoutConfig.sprintMode,
                                 interactive = hudInteractive
                            )
                        }

                        // Native hotbar touch strip (no overlay widget clutter):
                        // In-world (isGrabbed), taps on Minecraft's own hotbar select slots 1-9
                        // and horizontal swipes cycle slots cleanly.
                        if (!editMode && hostBridgeLoaded && isGrabbed && hudInteractive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth(0.48f)
                                    .height(46.dp)
                                    .pointerInput("nativeHotbarTouch") {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val stripWidth = size.width.toFloat().coerceAtLeast(1f)
                                            var totalDragX = 0f
                                            var lastX = down.position.x
                                            var didSwipe = false
                                            val stepPx = stripWidth / 9f
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) {
                                                    if (!didSwipe) {
                                                        val slot = ((change.position.x / stripWidth) * 9f)
                                                            .toInt()
                                                            .coerceIn(0, 8)
                                                        selectedSlot = slot
                                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, true)
                                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + slot, false)
                                                    }
                                                    break
                                                }
                                                val dx = change.position.x - lastX
                                                lastX = change.position.x
                                                totalDragX += dx
                                                if (kotlin.math.abs(totalDragX) >= stepPx * 0.7f) {
                                                    didSwipe = true
                                                    while (totalDragX >= stepPx) {
                                                        totalDragX -= stepPx
                                                        selectedSlot = (selectedSlot + 1) % 9
                                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + selectedSlot, true)
                                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + selectedSlot, false)
                                                    }
                                                    while (totalDragX <= -stepPx) {
                                                        totalDragX += stepPx
                                                        selectedSlot = (selectedSlot + 8) % 9
                                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + selectedSlot, true)
                                                        CallbackBridge.sendKeyPress(GLFW_KEY_1 + selectedSlot, false)
                                                    }
                                                }
                                                change.consume()
                                            }
                                        }
                                    }
                            )
                        }

                        // 2. Separate, Individually Customizable Action Buttons

                        // Jump
                        val jumpSlot = hudSlot("jump")
                        val jumpRect = hudRects.getValue("jump")
                        val jumpSizeDp = jumpRect.widthDp * jumpSlot.scale
                        val (jDefX, jDefY) = offsetFor(jumpRect, jumpSizeDp, actionsAlignEnd)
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
                                size = jumpSizeDp.dp,
                                enabled = !editMode,
                                onPress = {
                                    haptic("jump")
                                    if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_SPACE, true)
                                    heldGlfwKeys.add(GLFW_KEY_SPACE)
                                },
                                onRelease = {
                                    haptic("jump")
                                    if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_SPACE, false)
                                    heldGlfwKeys.remove(GLFW_KEY_SPACE)
                                }
                            )
                        }

                        // Crouch / Descend: Hold = crouch/fly down, release = stand; Double-tap = lock crouch!
                        val crouchSlot = hudSlot("crouch")
                        val crouchRect = hudRects.getValue("crouch")
                        val crouchSizeDp = crouchRect.widthDp * crouchSlot.scale
                        val (cDefX, cDefY) = offsetFor(crouchRect, crouchSizeDp, actionsAlignEnd)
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
                            if (editMode || crouchSlot.visible) BedrockCrouchAction(
                                size = crouchSizeDp.dp,
                                enabled = !editMode,
                                locked = sneakLocked,
                                onStartHold = {
                                    haptic("crouch")
                                    if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, true)
                                    heldGlfwKeys.add(GLFW_KEY_LEFT_SHIFT)
                                },
                                onEndHold = {
                                    haptic("crouch")
                                    if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, false)
                                    heldGlfwKeys.remove(GLFW_KEY_LEFT_SHIFT)
                                },
                                onLockChanged = { isLocked ->
                                    if (isLocked) haptic("crouch", longPulse = true) else haptic("crouch")
                                    sneakLocked = isLocked
                                    if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_SHIFT, isLocked)
                                    if (isLocked) heldGlfwKeys.add(GLFW_KEY_LEFT_SHIFT)
                                    else heldGlfwKeys.remove(GLFW_KEY_LEFT_SHIFT)
                                }
                            )
                        }

                        // Use / Place
                        val useSlot = hudSlot("use")
                        val useRect = hudRects.getValue("use")
                        val useSizeDp = useRect.widthDp * useSlot.scale
                        val (uDefX, uDefY) = offsetFor(useRect, useSizeDp, actionsAlignEnd)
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
                                size = useSizeDp.dp,
                                enabled = !editMode,
                                onPress = {
                                    haptic("use")
                                    if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, true)
                                },
                                onRelease = {
                                    haptic("use")
                                    if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_RIGHT, false)
                                }
                            )
                        }

                        // Attack / Mine
                        val attackSlot = hudSlot("attack")
                        val attackRect = hudRects.getValue("attack")
                        val attackSizeDp = attackRect.widthDp * attackSlot.scale
                        val (aDefX, aDefY) = offsetFor(attackRect, attackSizeDp, actionsAlignEnd)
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
                                size = attackSizeDp.dp,
                                enabled = !editMode,
                                onPress = {
                                    haptic("attack")
                                    if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, true)
                                },
                                onRelease = {
                                    haptic("attack")
                                    if (hostBridgeLoaded) CallbackBridge.sendMouseButton(GLFW_MOUSE_BUTTON_LEFT, false)
                                }
                            )
                        }

                        // Offhand Swap (F key - torch/shield in left hand!)
                        val offhandSlot = hudSlot("offhand")
                        val offhandRect = hudRects.getValue("offhand")
                        val offhandSizeDp = offhandRect.widthDp * offhandSlot.scale
                        val (oDefX, oDefY) = offsetFor(offhandRect, offhandSizeDp, actionsAlignEnd)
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
                            if (editMode || offhandSlot.visible) BedrockSquareAction(
                                icon = Icons.Default.SwapHoriz,
                                label = "Offhand (F)",
                                size = offhandSizeDp.dp,
                                active = false,
                                enabled = !editMode,
                                onTapToggle = {
                                    haptic("offhand")
                                    if (hostBridgeLoaded) {
                                        CallbackBridge.sendKeyPress(GLFW_KEY_F, true)
                                        CallbackBridge.sendKeyPress(GLFW_KEY_F, false)
                                    }
                                }
                            )
                        }

                        // Sprint (when not using double-tap-forward)
                        if (layoutConfig.sprintMode != ToggleMode.DOUBLE_TAP_FORWARD) {
                            val sprintSlot = hudSlot("sprint")
                            val sprintRect = hudRects.getValue("sprint")
                            val sprintSizeDp = sprintRect.widthDp * sprintSlot.scale
                            val (sDefX, sDefY) = offsetFor(sprintRect, sprintSizeDp, actionsAlignEnd)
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
                                if (editMode || sprintSlot.visible) when (layoutConfig.sprintMode) {
                                    ToggleMode.HOLD -> BedrockHoldAction(
                                        icon = Icons.Default.DoubleArrow,
                                        label = "Sprint",
                                        size = sprintSizeDp.dp,
                                        enabled = !editMode,
                                        onPress = {
                                            haptic("sprint")
                                            sprintLocked = true
                                            if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, true)
                                            heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL)
                                        },
                                        onRelease = {
                                            haptic("sprint")
                                            sprintLocked = false
                                            if (hostBridgeLoaded) CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, false)
                                            heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                                        }
                                    )
                                    ToggleMode.TOGGLE, ToggleMode.DOUBLE_TAP_FORWARD -> BedrockSquareAction(
                                        icon = Icons.Default.DoubleArrow,
                                        label = "Sprint",
                                        size = sprintSizeDp.dp,
                                        active = sprintLocked,
                                        enabled = !editMode,
                                        onTapToggle = {
                                            haptic("sprint")
                                            sprintLocked = !sprintLocked
                                            if (hostBridgeLoaded) {
                                                CallbackBridge.sendKeyPress(GLFW_KEY_LEFT_CONTROL, sprintLocked)
                                            }
                                            if (sprintLocked) heldGlfwKeys.add(GLFW_KEY_LEFT_CONTROL)
                                            else heldGlfwKeys.remove(GLFW_KEY_LEFT_CONTROL)
                                        }
                                    )
                                }
                            }
                        }

                        // Extra Key button (default V): opens Simple Voice Chat or any mod's key UI.
                        // Fully customizable: position, size, opacity, visibility and the key itself.
                        val voiceSlot = hudSlot("voice")
                        if (voiceChatModPresent && (editMode || voiceSlot.visible)) {
                            val voiceRect = hudRects.getValue("voice")
                            val voiceSizeDp = voiceRect.widthDp * voiceSlot.scale
                            val (vDefX, vDefY) = offsetFor(voiceRect, voiceSizeDp, actionsAlignEnd)
                            Box(
                                modifier = Modifier
                                    .align(actionsAlignment)
                                    .offset {
                                        IntOffset(
                                            (vDefX + voiceSlot.offsetX).roundToInt(),
                                            (vDefY + voiceSlot.offsetY).roundToInt()
                                        )
                                    }
                                    .alpha(voiceSlot.opacity.coerceIn(0.10f, 1.0f) * hudFadeAlpha)
                                    .then(hudDragModifier("voice"))
                            ) {
                                BedrockSquareAction(
                                    icon = Icons.Default.Mic,
                                    label = "Key (${glfwKeyLabel(layoutConfig.customKeyCode)})",
                                    size = voiceSizeDp.dp,
                                    active = false,
                                    enabled = !editMode,
                                    onTapToggle = {
                                        haptic("voice")
                                        if (hostBridgeLoaded) {
                                            CallbackBridge.sendKeyPress(layoutConfig.customKeyCode, true)
                                            CallbackBridge.sendKeyPress(layoutConfig.customKeyCode, false)
                                        }
                                    }
                                )
                            }
                        }
                    }


                    if (editMode) {
                        val selectedSlotCfg = hudSlot(selectedHudId)
                        val hudLabelMap = mapOf(
                            "joystick" to "Joystick",
                            "jump" to "Jump",
                            "crouch" to "Crouch / Down",
                            "attack" to "Attack / Mine",
                            "use" to "Use / Place",
                            "sprint" to "Sprint",
                            "voice" to "Voice / Extra Key",
                            "offhand" to "Offhand (F)",
                            "topbar" to "Quick Bar"
                        )
                        Surface(
                            color = Color(0xEB0B0D14),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 48.dp)
                                .fillMaxWidth(0.76f)
                                .heightIn(max = 300.dp)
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
                                        SmallHudPill("Reset") {
                                            layoutConfig = ControlLayoutConfig()
                                        }
                                        SmallHudPill("Minimal") {
                                            val hidden = setOf("crouch", "offhand", "sprint", "voice")
                                            layoutConfig = layoutConfig.copy(
                                                buttonSlots = (layoutConfig.buttonSlots.keys + hidden).associateWith { id ->
                                                    layoutConfig.hudSlot(id).copy(visible = id !in hidden)
                                                }
                                            )
                                        }
                                        SmallHudPill(if (layoutConfig.leftHanded) "Lefty: On" else "Lefty") {
                                            layoutConfig = layoutConfig.copy(leftHanded = !layoutConfig.leftHanded)
                                        }
                                    }
                                }
                                Text(
                                    text = "Drag any button individually to move it, or tap one to set its opacity (min 10%).",
                                    color = Color(0xFF94A3B8),
                                    style = MaterialTheme.typography.labelSmall
                                )
                                // Direct selector: every control can be picked by name, including
                                // ones that are currently hidden on the HUD.
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    hudLabelMap.forEach { (id, label) ->
                                        SmallHudPill(
                                            label = label,
                                            bgColor = if (selectedHudId == id) Color(0xFF38BDF8) else Color(0x5533475F),
                                            textColor = if (selectedHudId == id) Color.Black else Color(0xFFE2E8F0)
                                        ) { selectedHudId = id }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Global Size ${(layoutConfig.buttonScale * 100).roundToInt()}%",
                                            color = Color(0xFFA8B3CF),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Slider(
                                            value = layoutConfig.buttonScale.coerceIn(HudLayoutSpec.MIN_SCALE, HudLayoutSpec.MAX_SCALE),
                                            onValueChange = { layoutConfig = layoutConfig.copy(buttonScale = it.coerceIn(HudLayoutSpec.MIN_SCALE, HudLayoutSpec.MAX_SCALE)) },
                                            valueRange = HudLayoutSpec.MIN_SCALE..HudLayoutSpec.MAX_SCALE
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${hudLabelMap[selectedHudId] ?: "Button"} Opacity ${(selectedSlotCfg.opacity * 100).roundToInt()}%",
                                            color = Color(0xFF38BDF8),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Slider(
                                            value = selectedSlotCfg.opacity.coerceIn(0.10f, 1.0f),
                                            onValueChange = { newAlpha ->
                                                val updated = selectedSlotCfg.copy(opacity = newAlpha.coerceIn(0.10f, 1.0f))
                                                layoutConfig = layoutConfig.copy(
                                                    buttonSlots = layoutConfig.buttonSlots + (selectedHudId to updated)
                                                )
                                            },
                                            valueRange = 0.10f..1.0f
                                        )
                                    }
                                }
                                if (selectedHudId != "topbar") {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "${hudLabelMap[selectedHudId] ?: "Button"} Size ${(selectedSlotCfg.scale * 100).roundToInt()}%",
                                            color = Color(0xFF38BDF8),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Slider(
                                            value = selectedSlotCfg.scale.coerceIn(0.5f, 1.6f),
                                            onValueChange = { newScale ->
                                                val updated = selectedSlotCfg.copy(scale = newScale.coerceIn(0.5f, 1.6f))
                                                layoutConfig = layoutConfig.copy(
                                                    buttonSlots = layoutConfig.buttonSlots + (selectedHudId to updated)
                                                )
                                            },
                                            valueRange = 0.5f..1.6f
                                        )
                                    }
                                }
                                if (selectedHudId in setOf("crouch", "offhand", "sprint", "voice")) {
                                    SmallHudPill(
                                        if (selectedSlotCfg.visible) "Hide ${hudLabelMap[selectedHudId] ?: selectedHudId}"
                                        else "Show ${hudLabelMap[selectedHudId] ?: selectedHudId}"
                                    ) {
                                        val updated = selectedSlotCfg.copy(visible = !selectedSlotCfg.visible)
                                        layoutConfig = layoutConfig.copy(
                                            buttonSlots = layoutConfig.buttonSlots + (selectedHudId to updated)
                                        )
                                    }
                                }
                                if (selectedHudId == "voice") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        listOf(
                                            "V" to 86, "B" to 66, "G" to 71, "H" to 72,
                                            "M" to 77, "N" to 78, "P" to 80, "T" to 84,
                                            "Tab" to 258, "Enter" to 257
                                        ).forEach { (label, code) ->
                                            SmallHudPill(if (layoutConfig.customKeyCode == code) "•$label" else label) {
                                                layoutConfig = layoutConfig.copy(customKeyCode = code)
                                            }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Look ${"%.1f".format(layoutConfig.lookSensitivity)}x",
                                            color = Color(0xFFA8B3CF),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Slider(
                                            value = layoutConfig.lookSensitivity,
                                            onValueChange = { layoutConfig = layoutConfig.copy(lookSensitivity = it) },
                                            valueRange = 0.3f..3.0f
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "All Opacity ${(layoutConfig.opacity * 100).roundToInt()}%",
                                            color = Color(0xFFA8B3CF),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Slider(
                                            value = layoutConfig.opacity.coerceIn(0.10f, 1.0f),
                                            onValueChange = { allAlpha ->
                                                val clamped = allAlpha.coerceIn(0.10f, 1.0f)
                                                val updatedSlots = layoutConfig.buttonSlots.mapValues { (_, s) ->
                                                    s.copy(opacity = clamped)
                                                }
                                                layoutConfig = layoutConfig.copy(
                                                    opacity = clamped,
                                                    buttonSlots = updatedSlots
                                                )
                                            },
                                            valueRange = 0.10f..1.0f
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Haptic Intensity ${(layoutConfig.hapticIntensity * 100).roundToInt()}%",
                                            color = Color(0xFFA8B3CF),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Slider(
                                            value = layoutConfig.hapticIntensity.coerceIn(0f, 1f),
                                            onValueChange = {
                                                layoutConfig = layoutConfig.copy(hapticIntensity = it.coerceIn(0f, 1f))
                                            },
                                            valueRange = 0f..1f
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SmallHudPill(if (layoutConfig.invertY) "Invert Y: On" else "Invert Y: Off") {
                                        layoutConfig = layoutConfig.copy(invertY = !layoutConfig.invertY)
                                    }
                                    SmallHudPill("Sprint: ${layoutConfig.sprintMode.name.take(6)}") {
                                        val next = when (layoutConfig.sprintMode) {
                                            ToggleMode.HOLD -> ToggleMode.TOGGLE
                                            ToggleMode.TOGGLE -> ToggleMode.DOUBLE_TAP_FORWARD
                                            ToggleMode.DOUBLE_TAP_FORWARD -> ToggleMode.HOLD
                                        }
                                        layoutConfig = layoutConfig.copy(sprintMode = next)
                                    }
                                    SmallHudPill(if (layoutConfig.showFps) "FPS: On" else "FPS: Off") {
                                        layoutConfig = layoutConfig.copy(showFps = !layoutConfig.showFps)
                                    }
                                    SmallHudPill(if (layoutConfig.hapticsEnabled) "Haptics: On" else "Haptics: Off") {
                                        layoutConfig = layoutConfig.copy(hapticsEnabled = !layoutConfig.hapticsEnabled)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Surface(
                                        onClick = {
                                            ControlLayoutStore.save(filesDir, layoutConfig)
                                            editMode = false
                                        },
                                        color = Color(0xCC34D399),
                                        shape = CircleShape,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Default.Save,
                                                contentDescription = "Save HUD layout",
                                                tint = Color.Black,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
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
            // Drop the static log listener: it captures the composition, so leaving it
            // installed leaks the whole Activity after every recreation.
            runCatching { LoggerBridge.setListener(null) }
        }
        previousUncaughtHandler?.let { Thread.setDefaultUncaughtExceptionHandler(it) }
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

        // While the Compose keyboard bar is open, hardware keys (typing, Backspace, Enter,
        // arrows) must edit the focused text field instead of being swallowed by the game.
        if (isTextInputOpen) return super.dispatchKeyEvent(event)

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

    private fun readOrReuseConfig(configPath: String): PendingLaunchConfig? {
        activeLaunchConfig?.let { return it }
        if (configPath.isBlank()) {
            writeCrashReport(
                config = PendingLaunchConfig(),
                header = "Launch config missing",
                body = "GameActivity was started without EXTRA_CONFIG_PATH and without EXTRA_PREVIEW_ONLY."
            )
            return null
        }
        val file = File(configPath)
        val rawText = try {
            if (!file.isFile) {
                writeCrashReport(
                    config = PendingLaunchConfig(),
                    header = "Launch config file not found",
                    body = "Expected pending launch config at $configPath, but the file does not exist."
                )
                return null
            }
            file.readText()
        } catch (err: Throwable) {
            writeCrashReport(
                config = PendingLaunchConfig(),
                header = "Launch config unreadable",
                body = "Failed reading $configPath: ${err.stackTraceToString()}"
            )
            return null
        } finally {
            runCatching {
                if (file.exists()) file.delete()
            }
        }
        return try {
            json.decodeFromString<PendingLaunchConfig>(rawText).also { parsed ->
                activeLaunchConfig = parsed
            }
        } catch (err: Throwable) {
            val redactedRaw = LaunchArgsBuilder.redactCrashReport(rawText.take(4096))
            writeCrashReport(
                config = PendingLaunchConfig(),
                header = "Launch config corrupted",
                body = "Failed parsing $configPath: ${err.message}\n\nRaw config:\n$redactedRaw"
            )
            null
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
        saveLaunchCheckpoint(config, launchStage)
        bootMark("JVM boot begin: abi=$activeAbi java=${config.javaMajor} renderer=${config.rendererId}")
        android.util.Log.e("KryonGame", "bootJvm start: abi=$activeAbi java=${config.javaMajor} renderer=${config.rendererId}")
        log("Phase 1/5: Booting '${config.instanceName}' (${config.minecraftVersion.ifBlank { "unknown" }})")
        log("ABI=$activeAbi | Java=${config.javaMajor} | Renderer=${config.rendererId} | POJAV_RENDERER=${config.environment["POJAV_RENDERER"]}")
        log("Paths: engine=$resolvedEngineDir | jre=${config.jreRoot} | workDir=${config.workingDir}")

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

            // Ensure MobileGlues directory exists and tune config per GPU vendor
            config.environment["MG_DIR_PATH"]?.takeIf { it.isNotBlank() }?.let { mgPath ->
                val mgDir = File(mgPath)
                mgDir.mkdirs()
                val mgConfig = File(mgDir, "config.json")
                val gpuVendor = config.environment["KRYON_GPU_VENDOR"].orEmpty()
                val enableTimerQuery = gpuVendor == "ADRENO" || gpuVendor == "XCLIPSE"
                mgConfig.writeText("""{"enableExtTimerQuery":$enableTimerQuery,"maxGlslCacheSize":64}""")
            }

            launchStage = "Applying process environment"
            saveLaunchCheckpoint(config, launchStage)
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
            saveLaunchCheckpoint(config, launchStage)
            log("Phase 3/5: Checking the Java launcher path and preloading JRE libraries...")
            prepareJavaLauncher(config, activeAbi, log)
            dlopenJreInOrder(config.jreRoot, config.libJliPath, activeAbi)

            if (resolvedEngineDir.isNotBlank()) {
                val openAl = File(resolvedEngineDir, "libopenal.so")
                if (!openAl.isFile || !ZLBridge.dlopen(openAl.absolutePath)) {
                    error("Failed to dlopen required OpenAL library: ${openAl.absolutePath}")
                }
            }
            if (config.rendererLibPath.isNotBlank()) {
                if (!ZLBridge.dlopen(config.rendererLibPath)) {
                    error("Failed to dlopen selected renderer library: ${config.rendererLibPath}")
                }
            }

            launchStage = "Installing JVM exit hook and selecting working directory"
            saveLaunchCheckpoint(config, launchStage)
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
            saveLaunchCheckpoint(config, launchStage)
            bootMark("calling VMLauncher.launchJVM (${config.launchArgs.size} args)")
            if (!surfaceAlive) {
                error("Game surface was destroyed before the JVM finished booting; aborting instead of starting a windowless JVM.")
            }
            log("Phase 5/5: Launching JVM (${config.launchArgs.size} args): $safeSummary ...")
            android.util.Log.e("KryonGame", "Phase 5/5 args(${config.launchArgs.size}): $safeSummary")

            val code = VMLauncher.launchJVM(config.launchArgs.toTypedArray())
            launchStage = "VMLauncher returned with code $code"
            if (code == 0 || exitListenerHandled) clearLaunchCheckpoint() else saveLaunchCheckpoint(config, launchStage)
            android.util.Log.e("KryonGame", "VMLauncher returned code=$code")
            log("VMLauncher returned code $code")
            onFinished(code)
        }.onFailure { err ->
            val stack = err.stackTraceToString()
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
            if (!ZLBridge.dlopen(libJliPath)) {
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
        if (!ZLBridge.dlopen(jvmLib.absolutePath)) {
            error("Failed to dlopen libjvm.so at ${jvmLib.absolutePath}")
        }

        val orderedNames = listOf(
            "libfreetype.so",
            "libverify.so",
            "libjava.so",
            "libzip.so",
            "libjimage.so",
            "libnet.so",
            "libnio.so",
            "libawt.so",
            "libawt_headless.so",
            "libawt_xawt.so",
            "libjsound.so",
            "libfontmanager.so",
            "liblcms.so",
            "libjavajpeg.so",
            "libextnet.so",
            "libprefs.so",
            "libmanagement.so",
            "libmanagement_ext.so"
        )
        orderedNames.forEach { name ->
            val candidate = File(archDir, name)
            if (candidate.isFile) {
                ZLBridge.dlopen(candidate.absolutePath)
            }
        }
    }

    /**
     * A native SIGSEGV/abort can kill the dedicated :game process without running a
     * Kotlin exception handler. This small, token-free checkpoint lets the launcher
     * process recover the last known launch phase and Minecraft log after that happens.
     */
    @Synchronized
    private fun saveLaunchCheckpoint(config: PendingLaunchConfig, stage: String) {
        runCatching {
            val target = File(filesDir, "active_game_session.txt")
            val temporary = File(filesDir, "active_game_session.tmp")
            temporary.writeText(buildString {
                appendLine("TimestampMs: ${System.currentTimeMillis()}")
                appendLine("InstanceId: ${config.instanceId}")
                appendLine("Instance: ${config.instanceName.take(100)}")
                appendLine("Minecraft: ${config.minecraftVersion} | Java ${config.javaMajor}")
                appendLine("Renderer: ${config.rendererId}")
                appendLine("ABI: ${AbiUtils.activeProcessAbi()}")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("WorkingDir: ${config.workingDir}")
                appendLine("Stage: ${stage.take(240)}")
            })
            if (target.exists()) target.delete()
            if (!temporary.renameTo(target)) {
                temporary.copyTo(target, overwrite = true)
                temporary.delete()
            }
        }
    }

    private fun clearLaunchCheckpoint() {
        runCatching {
            File(filesDir, "active_game_session.txt").delete()
            File(filesDir, "active_game_session.tmp").delete()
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
                appendLine("Launch stage: $launchStage")
                audioFailureHint?.let { appendLine("Audio diagnostics: $it") }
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
                appendLine(LaunchArgsBuilder.redactCrashReport(body))
            }
            outFile.writeText(content)
            // KR-19: Retain only the 15 most recent crash reports to prevent unbounded storage bloat.
            crashDir.listFiles { f -> f.isFile && f.name.startsWith("crash_") && f.name.endsWith(".txt") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(15)
                ?.forEach { it.delete() }
            clearLaunchCheckpoint()
        }
    }

    private fun exitToLauncher(config: PendingLaunchConfig) {
        android.util.Log.e("KryonGame", "exitToLauncher: isExiting=$isExiting jvmStarted=$jvmStarted")
        if (isExiting) return
        isExiting = true
        clearLaunchCheckpoint()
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
        if (jvmStarted || jvmStartedProcessWide) {
            // Ask the in-process JVM to shut down gracefully first: shutdown hooks flush
            // logs and give Minecraft/mods a chance to save. Hard-kill only if it hangs.
            Thread {
                runCatching { System.exit(0) }
                runCatching { Process.killProcess(Process.myPid()) }
            }.start()
            try {
                Thread.sleep(4000)
            } catch (_: InterruptedException) {
            }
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
        const val EXTRA_PREVIEW_ONLY = "preview_only"
        /** True only when a voice-chat mod is present in this instance. */
        const val EXTRA_VOICE_CHAT_PRESENT = "voice_chat_present"

        @Volatile
        private var activeLaunchConfig: PendingLaunchConfig? = null

        @Volatile
        private var jvmStartedProcessWide: Boolean = false

        private const val GLFW_KEY_SPACE = 32
        private const val GLFW_KEY_1 = 49
        private const val GLFW_KEY_A = 65
        private const val GLFW_KEY_D = 68
        private const val GLFW_KEY_E = 69
        private const val GLFW_KEY_F = 70
        private const val GLFW_KEY_S = 83
        private const val GLFW_KEY_T = 84
        private const val GLFW_KEY_W = 87
        private const val GLFW_KEY_ESCAPE = 256
        private const val GLFW_KEY_ENTER = 257
        private const val GLFW_KEY_TAB = 258
        private const val GLFW_KEY_BACKSPACE = 259
        private const val GLFW_KEY_F5 = 294
        private const val GLFW_KEY_LEFT_SHIFT = 340
        private const val GLFW_KEY_LEFT_CONTROL = 341
        /** GLFW I-beam cursor handle: Minecraft uses it when hovering text fields. */
        private const val GLFW_IBEAM_CURSOR = 0x00036002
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
    heldGlfwKeys: MutableSet<Int>,
    deadzone: Float = 0.25f,
    sprintMode: ToggleMode = ToggleMode.TOGGLE,
    /** False while a panel/keyboard is open: gameplay touches must not reach the stick. */
    interactive: Boolean = true
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { (size / 2).toPx() }
    val knobSize = size * 0.42f
    val knobRadiusPx = with(density) { (knobSize / 2).toPx() }
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var activeMask by remember { mutableIntStateOf(0) }
    // Deadzone hysteresis stops W/A/S/D flickering at the boundary; the flick detector
    // implements retriggerable double-push-forward sprint.
    val hysteresis = remember(deadzone) { AxisHysteresis(deadzone.coerceIn(0.05f, 0.5f)) }
    val sprintFlick = remember { SprintFlickDetector() }
    var sprintFromDoubleTap by remember { mutableStateOf(false) }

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
            sprintFlick.reset()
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
        var mask = 0
        if (hysteresis.pressed(-ny, (activeMask and 1) != 0)) mask = mask or 1
        if (hysteresis.pressed(-nx, (activeMask and 2) != 0)) mask = mask or 2
        if (hysteresis.pressed(ny, (activeMask and 4) != 0)) mask = mask or 4
        if (hysteresis.pressed(nx, (activeMask and 8) != 0)) mask = mask or 8

        // Double-flick-forward sprint: the detector re-arms when the thumb comes back.
        val forwardDepth = (-ny).coerceIn(0f, 1f)
        if (sprintMode == ToggleMode.DOUBLE_TAP_FORWARD) {
            if (sprintFlick.onDepth(forwardDepth, System.currentTimeMillis())) {
                sprintFromDoubleTap = true
                if (hostBridgeLoaded) {
                    CallbackBridge.sendKeyPress(341, true)
                    heldGlfwKeys.add(341)
                }
            }
            if (sprintFromDoubleTap && sprintFlick.shouldRelease(forwardDepth)) {
                sprintFromDoubleTap = false
                if (hostBridgeLoaded) {
                    CallbackBridge.sendKeyPress(341, false)
                    heldGlfwKeys.remove(341)
                }
            }
        }

        // The old "push hard to sprint" (dist > 0.85 && forward) auto-sprint is removed when
        // sprintMode is DOUBLE_TAP_FORWARD (it would conflict with the double-tap mechanic).
        // For TOGGLE and HOLD modes, the auto-sprint at >85% push is kept as a convenience.
        if (sprintMode != ToggleMode.DOUBLE_TAP_FORWARD &&
            (dist / maxMove) > 0.85f && (mask and 1) != 0
        ) {
            mask = mask or 16
        }
        applyMask(mask)
    }

    val sprintActive = sprintFromDoubleTap || (sprintMode != ToggleMode.DOUBLE_TAP_FORWARD && (activeMask and 16) != 0)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0x3D0B0D14))
            .border(
                width = 1.5.dp,
                color = if (sprintActive) Color(0xCC34D399) else Color(0x6694A3B8),
                shape = CircleShape
            )
            .semantics { contentDescription = "Movement Joystick" }
            .then(
                if (!editMode && interactive) {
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
                            sprintFlick.reset()
                            // Release double-tap sprint on lift.
                            if (sprintFromDoubleTap) {
                                sprintFromDoubleTap = false
                                if (hostBridgeLoaded) {
                                    CallbackBridge.sendKeyPress(341, false)
                                    heldGlfwKeys.remove(341)
                                }
                            }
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
                .clip(CircleShape)
                .background(if (activeMask != 0) Color(0xCC38BDF8) else Color(0x88334155))
                .border(1.5.dp, Color(0xCCE2E8F0), CircleShape)
        )
    }
}

/**
 * Smart Crouch / Fly-Down button:
 * - Hold: crouches / descends while pressed and stands back up on release.
 * - Double-tap: locks crouch ON until tapped again.
 * - Single tap while locked: unlocks crouch back to normal.
 */
@Composable
private fun BedrockCrouchAction(
    size: Dp,
    enabled: Boolean,
    locked: Boolean,
    onStartHold: () -> Unit,
    onEndHold: () -> Unit,
    onLockChanged: (Boolean) -> Unit
) {
    var holding by remember { mutableStateOf(false) }
    var lastTapUpMs by remember { mutableStateOf(0L) }
    val haptics = LocalHapticFeedback.current

    DisposableEffect(enabled) {
        onDispose {
            if (holding && !locked) {
                holding = false
                onEndHold()
            }
        }
    }

    val isActive = holding || locked
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    locked -> Color(0xCC34D399)
                    holding -> Color(0xCC38BDF8)
                    else -> Color(0x550B0D14)
                }
            )
            .border(1.5.dp, if (isActive) Color.White else Color(0x6694A3B8), CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = "Crouch or Descend (Hold or Double-Tap)"
            }
            .then(
                if (enabled) {
                    Modifier.pointerInput("crouch_hybrid") {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val downMs = System.currentTimeMillis()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (locked) {
                                waitForUpOrCancellation()
                                onLockChanged(false)
                                lastTapUpMs = 0L
                            } else {
                                holding = true
                                onStartHold()
                                val up = waitForUpOrCancellation()
                                holding = false
                                val now = System.currentTimeMillis()
                                val isQuickTap = up != null && (now - downMs) < 260L
                                if (isQuickTap && (now - lastTapUpMs) < 340L) {
                                    lastTapUpMs = 0L
                                    onLockChanged(true)
                                } else {
                                    if (isQuickTap) lastTapUpMs = now
                                    onEndHold()
                                }
                            }
                        }
                    }
                } else Modifier
            )
    ) {
        Icon(
            imageVector = Icons.Default.ArrowDownward,
            contentDescription = "Crouch or Descend",
            tint = if (isActive) Color.Black else Color.White,
            modifier = Modifier.size(size * 0.46f)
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
    val haptics = LocalHapticFeedback.current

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
            .clip(CircleShape)
            .background(if (pressed) Color(0xCC38BDF8) else Color(0x550B0D14))
            .border(1.5.dp, if (pressed) Color.White else Color(0x6694A3B8), CircleShape)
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
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
            modifier = Modifier.size(size * 0.46f)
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
    val haptics = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (active) Color(0xCC34D399) else Color(0x550B0D14))
            .border(1.5.dp, if (active) Color.White else Color(0x6694A3B8), CircleShape)
            .semantics {
                role = Role.Button
                contentDescription = "$label toggle"
            }
            .clickable(enabled = enabled) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onTapToggle()
            }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) Color.Black else Color.White,
            modifier = Modifier.size(size * 0.46f)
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
            .size(30.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color(0xFFE2E8F0), modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun HudMenuRow(
    label: String,
    textColor: Color = Color(0xFFF1F5F9),
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = Color(0x441E293B),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            color = textColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        )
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
