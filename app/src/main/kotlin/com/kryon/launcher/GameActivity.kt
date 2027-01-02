package com.kryon.launcher

import com.kryon.launcher.game.HudPalette

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PerformanceHintManager
import android.os.Process
import android.system.Os
import android.view.Display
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
import androidx.annotation.Keep
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.ControlLayoutConfig
import com.kryon.launcher.core.model.ModKeyCatalog
import com.kryon.launcher.core.model.syncedModKeys
import com.kryon.launcher.core.model.resetAllSlots
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.KryonVersion
import com.kryon.launcher.core.runtime.CrashCauseClassifier
import com.kryon.launcher.core.performance.GpuProbe
import com.kryon.launcher.core.performance.GuiPlan
import com.kryon.launcher.core.performance.GuiScaleResolver
import com.kryon.launcher.core.performance.QualityAutoPick
import com.kryon.launcher.core.performance.RendererAutoPick
import com.kryon.launcher.core.performance.ShaderSafety
import com.kryon.launcher.core.runtime.AbiUtils
import com.kryon.launcher.core.runtime.BenchmarkRecorder
import com.kryon.launcher.core.runtime.BenchmarkStats
import com.kryon.launcher.core.runtime.BootWatchdogPolicy
import com.kryon.launcher.core.runtime.GlfwInputMapper
import com.kryon.launcher.core.runtime.JavaLaunchDiagnostics
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.MobileGluesConfig
import com.kryon.launcher.core.runtime.NativeBridge
import com.kryon.launcher.core.runtime.sdl.SdlHostBridge
import com.kryon.launcher.core.runtime.UiLogCoalescer
import com.kryon.launcher.core.runtime.DynamicScaleController
import com.kryon.launcher.core.runtime.LaunchPhase
import com.kryon.launcher.core.runtime.LaunchTimeline
import com.kryon.launcher.core.runtime.SurfaceScaleHelper
import com.kryon.launcher.core.runtime.WorldJoinDetector
import com.kryon.launcher.core.telemetry.KryonTelemetryClient
import com.kryon.launcher.game.BedrockControlsOverlay
import com.kryon.launcher.game.BedrockHudEditorPanel
import com.kryon.launcher.game.WorldSettleNotice
import com.kryon.launcher.game.BedrockQuickMenu
import com.kryon.launcher.game.BedrockTopBar
import com.kryon.launcher.game.ConsoleLogsDrawer
import com.kryon.launcher.game.GameBootOverlay
import com.kryon.launcher.game.MinecraftConfirmDialog
import com.kryon.launcher.game.GameKeyboardBar
import com.kryon.launcher.game.bedrockGameTouchInput
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.kryon.launcher.ui.ControlLayoutStore
import com.movtery.zalithlauncher.bridge.LoggerBridge
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader
import com.movtery.zalithlauncher.bridge.ZLBridge
import com.movtery.zalithlauncher.bridge.ZLNativeInvoker
import com.oracle.dalvik.VMLauncher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.lwjgl.glfw.CallbackBridge
import org.libsdl.app.SDLActivity
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/** Settings captured for one persisted measurement, kept as one coherent snapshot. */
private data class SessionMeasurementMetadata(
    val renderer: String = "",
    val scalePercent: Int = 0,
    val minecraftVersion: String = ""
)

@Serializable
data class PendingLaunchConfig(
    val instanceId: String = "",
    val instanceName: String = "Minecraft",
    val minecraftVersion: String = "",
    val javaMajor: Int = 21,
    val rendererId: String = "gl4es",
    val rendererLibPath: String = "",
    val scalePercent: Int = 75,
    /** Original profile inputs for re-planning against the measured game surface.
     * Negative values keep old pending-launch files compatible. */
    val profileScalePercent: Int = -1,
    val guiScaleChoice: Int = -1,
    val compactInterface: Boolean = false,
    val neverRaiseForInterface: Boolean = false,
    val interfaceSearchSpan: Int = -1,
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
    val needsSessionToken: Boolean = false,
    /** True only when a voice-chat mod (Simple Voice Chat / Plasmo) is active on this instance. */
    val hasVoiceMod: Boolean = false,
    /**
     * DRS: true when the per-profile setting is on (v0.7.21: every tier,
     * shaders included). GameActivity runs the dynamic-resolution controller
     * against [scalePercent] as the hard ceiling.
     */
    val dynamicResolution: Boolean = false,
    /**
     * Lowest DRS floor for this device (SoC prior, e.g. 35% on Unisoc
     * T606/Mali-G52). Null keeps the legacy floor min(50, ceiling-10).
     */
    val drsFloorPercent: Int? = null,
    /**
     * The render target `options.txt` was paced to for this session (30..260,
     * 0 when unknown). GameActivity clamps the SurfaceFlinger vote to the
     * physical panel rate, while honoring an explicit lower target. This keeps
     * the compositor's vsync boundaries aligned without locking render-ahead
     * headroom to the panel.
     */
    val targetFpsCap: Int = 0,
    /**
     * Internal (mod-side) scaling owned this launch: the surface runs at
     * 100% ([scalePercent]) and the Render Scale mod renders the 3D view
     * small inside it. GameActivity keeps Kryon's own resolution systems
     * out of the mod's way while active: the quality ladder holds its
     * scale steps (see QualityAutoPick.fold), and DRS is already gated
     * off at the launch site.
     */
    val internalScalingActive: Boolean = false,
    /** The internal percent the mod was configured with (0 when inactive). */
    val internalScalePercent: Int = 0,
    /** Ask the system for sustained-performance mode (API 31+); see InstanceSettings. */
    val sustainedPerformanceMode: Boolean = false
)

class GameActivity : ComponentActivity() {

    /**
     * SDL resolves this instance method on the runtime class returned by
     * [SDLActivity.getContext]. Keep the exact seven-argument JNI signature: the native
     * library does not use SDLActivity's static host-aware helper directly.
     */
    @Keep
    fun messageboxShowMessageBox(
        flags: Int,
        title: String?,
        message: String?,
        buttonFlags: IntArray,
        buttonIds: IntArray,
        buttonTexts: Array<String?>,
        colors: IntArray?
    ): Int = SDLActivity.messageboxShowMessageBox(
        this, flags, title, message, buttonFlags, buttonIds, buttonTexts, colors
    )

    @Volatile
    private var jvmStarted = false
    /** True while a valid game surface is attached; JVM boot aborts if it disappears. */
    @Volatile
    private var surfaceAlive = false
    @Volatile
    private var launchStage = "Game activity setup"
    @Volatile
    private var isExiting = false
    @Volatile
    private var mutedByGameLifecycle = false
    /** Non-secret facts that can stop JLI from starting, written into the crash report. */
    private val processJliBlockers = java.util.Collections.synchronizedList(mutableListOf<String>())
    private var relaunchOnExit = false
    private var hostBridgeLoaded = false
    /** True only for an explicit LWJGL SDL launch; GLFW launches never enter the SDL shim. */
    private var sdlHostConfigured = false
    /** Native engine directory actually used this session; falls back when the config value is blank. */
    private var resolvedEngineDir: String = ""
    /** SDL facts are token-free and survive a native process death through the checkpoint. */
    @Volatile
    private var sdlLibraryPath: String? = null
    @Volatile
    private var sdlMainReadyStatus: String = "not attempted"
    @Volatile
    private var sdlMainReadyCallback: SdlHostBridge.MainReadyCallback? = null
    private val sdlHandshakeLock = Any()
    /** Console drawer keeps the newest lines only; see `appendLog`. */
    private val CONSOLE_LOG_MAX_LINES = 200
    /** Quiet period after the last slider step before the layout file is written. */
    private val LAYOUT_SAVE_DEBOUNCE_MS = 400L
    /** How many JVM log lines are mirrored to logcat before the mirror shuts up. */
    private val LOGCAT_MIRROR_MAX_LINES = 2_000
    /** Counts down as the JVM mirrors lines to logcat; see the LoggerBridge listener. */
    private val jvmLogcatBudget = java.util.concurrent.atomic.AtomicInteger(LOGCAT_MIRROR_MAX_LINES)
    /** How long a graceful JVM shutdown gets before the exit watchdog kills the process. */
    private val EXIT_HARD_KILL_GRACE_MS = 4_000L
    /** Writes a slider edit still sitting in the debounce window; see the layout effect. */
    private var flushLayoutAction: (() -> Unit)? = null
    private var releaseAllInputsAction: (() -> Unit)? = null
    private var backAction: (() -> Unit)? = null
    private var gamepadDirectEnabled = false
    private var lastPointerButtons = 0
    /** Previous process crash handler, restored in [onDestroy] so recreation cannot stack handlers. */
    private var previousUncaughtHandler: Thread.UncaughtExceptionHandler? = null
    /** True only while a Compose text field can consume hardware keys, not merely while a keyboard panel is visible. */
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

    /**
     * True once this session has written its durable pre-frame failure marker
     * (see [recordLaunchFailureMarker]), so the several exit paths cannot
     * overwrite the original reason with a generic one.
     */
    @Volatile
    private var launchFailureRecorded = false

    /**
     * Mirrors the Compose `firstFrameRendered` state for code that runs before
     * (or outside) setContent — the early JVM exit listener has to know whether
     * a death happened before the game ever drew a frame, and that flag only
     * existed inside the composition.
     */
    @Volatile
    private var firstFrameEverRendered = false
    private var gameModeBattery = false
    private val json = Json { ignoreUnknownKeys = true }

    /** Wall-clock origin for startup stage measurements (Activity construction). */
    private val bootStartedAtMs = android.os.SystemClock.elapsedRealtime()

    /** When the player last touched, pressed or moved something (idle detection). */
    @Volatile
    private var lastInputAtMs = android.os.SystemClock.elapsedRealtime()

    /** The profile whose live session is being measured; null for the controls preview. */
    @Volatile
    private var measurementInstanceDir: File? = null
    /** Immutable snapshots let lifecycle callbacks flush a short session after the UI leaves. */
    @Volatile
    private var sessionSamplesSnapshot: List<Int> = emptyList()
    @Volatile
    private var sessionDrsHitFloor = false
    @Volatile
    private var sessionPanelHz = 0
    /** True while the in-memory samples have not been persisted successfully. */
    @Volatile
    private var sessionFlushPending = false
    @Volatile
    private var sessionMeasurementMetadata = SessionMeasurementMetadata()

    override fun onUserInteraction() {
        super.onUserInteraction()
        lastInputAtMs = android.os.SystemClock.elapsedRealtime()
    }

    // Every touch event counts: onUserInteraction only fires for the first finger down,
    // so a held joystick would otherwise look idle.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        lastInputAtMs = android.os.SystemClock.elapsedRealtime()
        return super.dispatchTouchEvent(event)
    }
    // P4 fail-safe clock: every boot mark and console line proves the session
    // is alive; a pre-frame stretch with NO progress for20 s is a hang, not a
    // slow device (healthy boots stream JVM log lines the whole time).
    private var lastBootProgressAtMs = android.os.SystemClock.elapsedRealtime()
    /** Kryon 1.0: launch phase timing, summarized into the boot log at first frame. */
    private val launchTimeline = LaunchTimeline()
    private var bootLogFile: File? = null

    /** One-shot marker so the boot timeline shows when the JVM first produced output. */
    @Volatile
    private var firstJvmLogMarked = false

    /**
     * Records one startup stage with elapsed milliseconds, to logcat and the Kryon log.
     * Users reporting a slow boot can share these lines to show exactly where time goes.
     */
    /** Stamp a [LaunchPhase] and (for FIRST_FRAME) persist the full breakdown. */
    private fun timelineMark(phase: LaunchPhase) {
        launchTimeline.mark(phase)
        if (phase == LaunchPhase.FIRST_FRAME) {
            launchTimeline.summary().takeIf { it.isNotBlank() }?.let { summary ->
                android.util.Log.i("KryonBoot", summary)
                runCatching {
                    bootLogFile?.let { file ->
                        file.parentFile?.mkdirs()
                        file.appendText(summary + "\n")
                    }
                }
            }
        }
    }

    @Synchronized
    private fun bootMark(stage: String) {
        lastBootProgressAtMs = android.os.SystemClock.elapsedRealtime()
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

    /**
     * P6b (CPU saturation, API 31+): scheduler hint session for the JVM's
     * render thread. Java exposes no cross-thread tid, but Linux keeps every
     * tid directory under /proc/self/task with its name in the comm file, and
     * Minecraft's render thread has used the stable name "Render thread" since
     * 1.9 (fits the 15-char comm field).
     * Created lazily once the thread exists; the always-on session sampler
     * feeds the averaged frame time every second (hints must also flow
     * with DRS off, so reporting does not live in the DRS loop) so the
     * scheduler holds boost clocks on exactly
     * the cores running the game. No-op below API 31; any failure is silent —
     * a missing hint session must never break a launch.
     */
    @Volatile
    private var perfHintSession: android.os.PerformanceHintManager.Session? = null

    /** One-shot guard for the ADPF thread-name diagnostic log line. */
    private val perfHintMissLogged = java.util.concurrent.atomic.AtomicBoolean(false)

    /** The cadence options.txt was paced to (0 = unknown); the ADPF target follows it. */
    @Volatile
    private var pacedFpsCap: Int = 0

    /** Last target handed to the hint session, so a panel/cap change updates it once. */
    @Volatile
    private var perfHintTargetNanos: Long = 16_000_000L

    /** Panel rate probed once for the hint target (0 = not yet probed). */
    @Volatile
    private var perfHintPanelHz: Int = 0

    private fun findThreadTid(commName: String): Int? = runCatching {
        File("/proc/self/task").listFiles()?.firstOrNull { dir ->
            runCatching { File(dir, "comm").readText().trim() == commName }.getOrDefault(false)
        }?.name?.toIntOrNull()
    }.getOrDefault(null)

    private fun reportFrameToScheduler(frameTimeMs: Double) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            // The scheduler needs the physical presentation budget, not a render-ahead
            // ceiling. Peak may request 120 FPS on a 60 Hz panel; using 120 here would
            // make the scheduler believe an 8.3 ms frame is healthy and relax clocks.
            // Explicit lower caps still win, while UNCAPPED/unknown uses the panel.
            val cap = pacedFpsCap
            val cachedPanel = perfHintPanelHz
            val panelHz = if (cachedPanel in 30..240) {
                cachedPanel
            } else {
                val probed = fastestDisplayMode()?.refreshRate?.toInt()?.coerceIn(30, 240) ?: 60
                perfHintPanelHz = probed
                probed
            }
            val targetHz = if (cap in 30..259) minOf(cap, panelHz) else panelHz
            val targetNanos = (1_000_000_000.0 / targetHz).toLong()
            val existing = perfHintSession
            val session = if (existing != null) {
                if (targetNanos != perfHintTargetNanos) {
                    perfHintTargetNanos = targetNanos
                    runCatching { existing.updateTargetWorkDuration(targetNanos) }
                }
                existing
            } else {
                val tid = findThreadTid("Render thread")
                if (tid == null) {
                    // One-time diagnostic: if Minecraft's render work does
                    // not run on a thread literally named "Render thread"
                    // in this process (Pojav-style launches have differed),
                    // the session would retry forever in silence. Name the
                    // threads once so the device log says what to target.
                    // Logcat, not the console drawer: appendLog is scoped
                    // to the composition (line ~962), this runs outside it.
                    if (perfHintMissLogged.compareAndSet(false, true)) {
                        runCatching {
                            val names = File("/proc/self/task").listFiles()
                                ?.mapNotNull { dir ->
                                    runCatching { File(dir, "comm").readText().trim() }.getOrNull()
                                }
                                ?.distinct()
                                ?.take(40)
                                ?.joinToString(", ")
                            android.util.Log.i(
                                "KryonGame",
                                "ADPF: no 'Render thread' found in :game process; threads: $names"
                            )
                        }
                    }
                    return
                }
                // Same string-service pattern the rest of this file uses; the
                // Class overload resolves unreliably against these stubs; keep
                // the as? on ONE line — getSystemService(String) is <T>-generic
                // and a line break severs the inference (ClipboardManager below
                // uses the same single-line pattern).
                val phm = getSystemService(Context.PERFORMANCE_HINT_SERVICE) as? PerformanceHintManager ?: return
                // Target one paced frame; reportActualWorkDuration tells the
                // kernel how much of it was actually spent. The SDK stub types
                // createHintSession as nullable — safe-call it either way.
                val created = phm.createHintSession(intArrayOf(tid), targetNanos)
                if (created != null) {
                    perfHintSession = created
                    perfHintTargetNanos = targetNanos
                }
                created
            }
            session?.reportActualWorkDuration((frameTimeMs * 1_000_000.0).toLong())
        }
    }

    /**
     * P6a (CPU saturation): urgent-display priority for the :game main thread —
     * it drives surface, input and Choreographer delivery, so starving it
     * directly inflates frame pacing on little-core SoCs. Pure Java API, no
     * permission; GC threads are deliberately untouched (the G1 pause targets
     * already cover them). Re-applied after world load as a guard.
     */
    /** True while this activity holds a sustained-performance request. */
    @Volatile
    private var sustainedModeApplied = false

    /**
     * Request/release Android's sustained-performance mode (API 31+):
     * the HAL trades peak clocks for sustainable ones — Android's own
     * canonical example is "45 steady instead of 60-then-30". The setter
     * is the only API surface (there is no support query in the SDK 35
     * stubs; devices whose HAL ignores the request simply never change
     * clocks), so every request is logged to logcat as the evidence the
     * pref reached the window. Never enabled by default and never
     * throws — a hint must never break a launch.
     */
    private fun applySustainedPerformanceMode(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            android.util.Log.i(
                "KryonGame",
                "Sustained performance mode: requesting=${if (enabled) "on" else "off"} " +
                    "(HAL may ignore this request)"
            )
            window.setSustainedPerformanceMode(enabled)
            sustainedModeApplied = enabled
        }
    }

    private fun boostMainThreadPriority() {
        runCatching {
            Process.setThreadPriority(Process.myTid(), Process.THREAD_PRIORITY_URGENT_DISPLAY)
        }
    }

    /** The display mode with the highest refresh rate at the current resolution. */
    private fun fastestDisplayMode(): Display.Mode? = runCatching {
        @Suppress("DEPRECATION")
        val screen = if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay
        val current = screen?.mode
        screen?.supportedModes
            ?.filter { it.physicalWidth == current?.physicalWidth && it.physicalHeight == current?.physicalHeight }
            ?.maxByOrNull { it.refreshRate }
    }.getOrNull()

    /** Ask for the panel's fastest mode: many phones otherwise run a full-screen app at 60 Hz. */
    private fun requestHighestRefreshRate() {
        val best = fastestDisplayMode() ?: return
        runCatching {
            val attributes = window.attributes
            if (attributes.preferredDisplayModeId != best.modeId) {
                attributes.preferredDisplayModeId = best.modeId
                window.attributes = attributes
            }
        }
    }

    /**
     * Persists what this session actually sustained.
     *
     * The selected cap no longer depends on this number, but the measurement is what
     * the launcher shows the
     * player and what the opt-in performance report sends — so it is still written, now
     * with the average, the worst second and the sample count alongside it.
     *
     * Refreshed every 30 s of gameplay, in the profile folder a support report
     * already asks for, so a session that ends abruptly (low-memory kill, force
     * stop, dead battery) still leaves the next launch a usable measurement.
     */
    private fun writeSessionPerformance(
        samples: List<Int>,
        drsHitFloor: Boolean,
        instanceDir: File,
        panelHz: Int,
        metadata: SessionMeasurementMetadata
    ): Boolean {
        if (samples.isEmpty()) return false
        val sustained = com.kryon.launcher.core.performance.FrameStability.sustainedFps(samples)
        if (sustained <= 0) return false
        val record = com.kryon.launcher.core.performance.FrameStability.formatRecord(
            sustainedFps = sustained,
            drsHitFloor = drsHitFloor,
            panelHz = panelHz,
            atMs = System.currentTimeMillis(),
            averageFps = samples.average().toInt(),
            worstFps = samples.minOrNull() ?: 0,
            sampleCount = samples.size,
            durationSeconds = samples.size,
            renderer = metadata.renderer,
            scalePercent = metadata.scalePercent,
            minecraftVersion = metadata.minecraftVersion
        )
        return runCatching {
            // The launcher reads this file on resume. Replace it atomically so a
            // concurrent read can never parse a half-written session record.
            com.kryon.launcher.core.model.AtomicFileWriter.writeText(
                File(instanceDir, "session_perf.txt"), record
            )
            true
        }.getOrDefault(false)
    }

    /**
     * Persist the latest live samples when Android backgrounds or destroys the game.
     * The periodic writer only fires after 60 samples, so a short but valid session used
     * to leave the homescreen showing an older launch forever. This flush is deliberately
     * best-effort and never blocks shutdown on a storage error.
     */
    private fun flushSessionPerformance() {
        // exitToLauncher normally precedes onPause/onStop/onDestroy. Without this
        // guard each callback would rewrite the same samples with a newer timestamp,
        // letting an old session outrank a genuinely newer benchmark.
        if (!sessionFlushPending) return
        val instanceDir = measurementInstanceDir ?: return
        val samples = sessionSamplesSnapshot
        if (samples.isEmpty()) return
        val metadata = sessionMeasurementMetadata
        val written = writeSessionPerformance(
            samples = samples,
            drsHitFloor = sessionDrsHitFloor,
            instanceDir = instanceDir,
            panelHz = sessionPanelHz,
            metadata = metadata
        )
        if (written) sessionFlushPending = false
    }

    /**
     * The same request on the game's own surface. Android 15 and later can cap apps
     * in the game category at 60 FPS unless their surface states a frame rate.
     *
     * Tell SurfaceFlinger the physical presentation cadence. Peak may render above
     * the panel, but the surface can never present above it; an explicit lower cap
     * still votes that lower rate. This keeps the compositor's vsync boundaries
     * aligned without turning render-ahead headroom into a presentation lock.
     */
    private fun voteHighestFrameRate(surface: android.view.Surface, pacedCap: Int) {
        if (Build.VERSION.SDK_INT < 30 || !surface.isValid) return
        val panelRate = fastestDisplayMode()?.refreshRate ?: return
        // No pace known (an old pending config) → vote the panel rate. For Peak or
        // Uncapped, coerceAtMost keeps the vote at the physical panel rate.
        val rate = if (pacedCap in 24..260) {
            pacedCap.toFloat().coerceAtMost(panelRate)
        } else {
            panelRate
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                surface.setFrameRate(
                    rate,
                    android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    android.view.Surface.CHANGE_FRAME_RATE_ALWAYS
                )
            } else {
                surface.setFrameRate(rate, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // System Game Mode (Android 12+, read-only for apps): BATTERY mode
        // caps the DRS ceiling at 50% so the SoC stays cool; PERFORMANCE
        // keeps the pinned scale. Declared in game_mode_config.xml.
        gameModeBattery = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val gm = getSystemService(Context.GAME_SERVICE) as? android.app.GameManager
                gm?.gameMode == android.app.GameManager.GAME_MODE_BATTERY
            } else {
                false
            }
        }.getOrDefault(false)

        boostMainThreadPriority()
        requestHighestRefreshRate()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // True edge-to-edge: without this the window stops at the status-bar
        // inset, which in landscape is a grey strip down the left edge (the
        // game surface and HUD never reached the panel edge). Drawing
        // behind the cutout keeps the game full-bleed; the HUD keeps clear
        // of it through safeDrawingPadding.
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.decorView.setBackgroundResource(android.R.color.black)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        volumeControlStream = AudioManager.STREAM_MUSIC

        val previewRequested = intent.getBooleanExtra(EXTRA_PREVIEW_ONLY, false)
        val configPath = intent.getStringExtra(EXTRA_CONFIG_PATH).orEmpty()
        // Android can end the :game process while it is in the background and rebuild
        // this screen later. The launch file is single-use, so that is not a failed
        // launch: go back to the launcher instead of writing a crash report.
        if (!previewRequested && savedInstanceState != null && activeLaunchConfig == null &&
            !File(configPath).isFile
        ) {
            android.widget.Toast.makeText(
                this,
                "The game is no longer running. Press Play to start it again.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }
        var config = if (previewRequested) {
            PendingLaunchConfig()
        } else {
            readOrReuseConfig(configPath) ?: run {
                finish()
                return
            }
        }
        if (!previewRequested) {
            measurementInstanceDir = File(config.workingDir)
            sessionSamplesSnapshot = emptyList()
            sessionDrsHitFloor = false
            sessionPanelHz = 0
            sessionFlushPending = false
            sessionMeasurementMetadata = SessionMeasurementMetadata(
                renderer = config.rendererId,
                scalePercent = config.scalePercent,
                minecraftVersion = config.minecraftVersion
            )
            KryonTelemetryClient.startPlayingHeartbeat(
                context = this,
                minecraftVersion = config.minecraftVersion,
                renderer = config.rendererId
            )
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
        pacedFpsCap = config.targetFpsCap
        // Sustained-performance mode must be requested before the JVM (and
        // its sustained load) starts; the support answer is logged either
        // way so an ignoring HAL is visible in the device log. Cleared in
        // onDestroy. No-op below API 31.
        if (config.sustainedPerformanceMode) {
            applySustainedPerformanceMode(true)
        }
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
        // MobileGlues reads config.json while its library loads, so write it first.
        config.environment["MG_DIR_PATH"]?.takeIf { it.isNotBlank() }?.let { mgPath ->
            runCatching {
                MobileGluesConfig.write(
                    File(mgPath),
                    config.environment["KRYON_GPU_VENDOR"].orEmpty(),
                    config.minecraftVersion
                )
            }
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
                // Any death BEFORE the first frame is a launch failure even when the
                // exit code is 0 (the JVM can return cleanly after an engine or window
                // init failure), and that case used to leave the player with no report
                // at all — just "the game closed". The late listener already treats a
                // pre-frame exit as a failure; this one now matches it.
                if (BootWatchdogPolicy.isLaunchFailure(code, isSignal, firstFrameEverRendered)) {
                    val logTail = runCatching {
                        if (logFile.isFile) logFile.readLines().takeLast(400).joinToString("\n") else ""
                    }.getOrDefault("")
                    val stage = if (firstFrameEverRendered) "in-game" else "before the first frame"
                    writeCrashReport(
                        config,
                        "Minecraft JVM Exit ($code)",
                        "JVM exited $stage: code=$code isSignal=$isSignal\n\n$logTail"
                    )
                }
            }
        }

        bootLogFile = logFile
        timelineMark(LaunchPhase.LAUNCH_REQUESTED)
        timelineMark(LaunchPhase.PREPARING)
        bootMark("GameActivity.onCreate: launch config ready (preview=$previewRequested)")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                backAction?.invoke()
            }
        })

        // Mod keys, resolved once per session from what is actually installed: a
        // Cobblemon profile gains R/M/O/arrows/Alt, and a profile where the mod was
        // deleted loses them again. Done here (not in the launcher UI) because this is
        // where the mods folder of THIS profile is known, and because a session must
        // never start with a stale key set.
        val installedModNames = runCatching {
            File(config.workingDir, "mods")
                .listFiles { f -> f.isFile && f.name.endsWith(".jar", ignoreCase = true) }
                ?.map { it.name }
                .orEmpty()
        }.getOrDefault(emptyList())
        val requiredModKeys = ModKeyCatalog.forInstalled(installedModNames)
        val loadedLayout = ControlLayoutStore.load(filesDir)
        val initialLayout = loadedLayout.syncedModKeys(requiredModKeys)
        // Persist that sync so the launcher-side cards and the next session agree — but not
        // here: this save is a temp write, an fsync and a rename, and it used to sit between
        // onCreate and the first frame. It still runs before anything can edit the layout, so
        // a later edit always wins, it just no longer delays the frame.
        val layoutNeedsModKeySync = initialLayout != loadedLayout
        val isPreviewOnly = config.libJliPath.isBlank()
        var configuredGuiScale = rememberConfiguredGuiScale(config.workingDir)

        setContent {
            val uiScope = androidx.compose.runtime.rememberCoroutineScope()
            var layoutConfig by remember { mutableStateOf(initialLayout) }
            // The launcher's "Edit HUD" entry point starts this Activity with
            // EXTRA_PREVIEW_ONLY and nothing else: no game, just the controls. It used to
            // begin with editMode = false, so `hudDragModifier` returned a plain Modifier
            // and *nothing in the overlay was draggable* — every finger landed on a button
            // that behaved like a game key. That is the "I cannot drag the buttons" report,
            // and the move bar was a workaround for it. Entering the editor is now the same
            // thing as being in edit mode.
            var editMode by remember { mutableStateOf(isPreviewOnly) }
            var selectedHudId by remember { mutableStateOf("joystick") }
            // Undo/redo for HUD editing. Every path that moves, resizes or resets a
            // control goes through applyHudEdit, including the drag handlers inside
            // the overlay, so a drag and a slider press produce equally undoable
            // steps. HudEditHistory coalesces a burst of updates into one step.
            val hudHistory = remember { com.kryon.launcher.core.model.HudEditHistory() }
            var hudUndoDepth by remember { mutableStateOf(0) }
            var hudRedoDepth by remember { mutableStateOf(0) }

            // The look-sensitivity and keyboard-size sliders emit on every step of a drag,
            // and each step used to `ControlLayoutStore.save` — a temp file write, an fsync
            // and a rename, all on the UI thread. Dozens of fsyncs per drag is a visible
            // stutter and pointless flash wear for a number the player is still choosing.
            // The value updates immediately (that is what the slider draws); the file is
            // written once the drag stops. Discrete edits (toggles, Done) still save at once.
            val layoutSavePrimed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
            val layoutDirty = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
            fun saveLayoutIfDirty() {
                if (layoutDirty.compareAndSet(true, false)) ControlLayoutStore.save(filesDir, layoutConfig)
            }
            LaunchedEffect(Unit) {
                if (layoutNeedsModKeySync) {
                    withContext(Dispatchers.IO) {
                        runCatching { ControlLayoutStore.save(filesDir, initialLayout) }
                    }
                }
            }
            LaunchedEffect(layoutConfig.lookSensitivity, layoutConfig.keyboardScale) {
                if (!layoutSavePrimed.getAndSet(true)) return@LaunchedEffect
                delay(LAYOUT_SAVE_DEBOUNCE_MS)
                saveLayoutIfDirty()
            }
            // A slider dragged and the app backgrounded inside the debounce window must not
            // lose the value: lifecycle pauses flush whatever is still dirty.
            DisposableEffect(Unit) {
                flushLayoutAction = { saveLayoutIfDirty() }
                onDispose { flushLayoutAction = null }
            }

            fun syncHudHistoryDepth() {
                hudUndoDepth = hudHistory.undoDepth
                hudRedoDepth = hudHistory.redoDepth
            }

            fun applyHudEdit(next: ControlLayoutConfig) {
                // A no-op edit must not become an undo step the player cannot explain.
                if (next == layoutConfig) return
                hudHistory.record(layoutConfig, android.os.SystemClock.elapsedRealtime())
                layoutConfig = next
                syncHudHistoryDepth()
            }

            fun undoHudEdit() {
                hudHistory.undo(layoutConfig)?.let { layoutConfig = it }
                syncHudHistoryDepth()
            }

            fun redoHudEdit() {
                hudHistory.redo(layoutConfig)?.let { layoutConfig = it }
                syncHudHistoryDepth()
            }
            var showControls by remember { mutableStateOf(true) }
            var isGrabbed by remember { mutableStateOf(false) }

            // Hardware input: a phone with a REAL keyboard AND a REAL mouse is a PC.
            // The touch HUD stops being useful there, and the pointer has to be
            // captured so the mouse can look around instead of dragging a cursor.
            //
            // Field report: a Bluetooth gamepad made the touch HUD vanish — every
            // controller on Android also advertises SOURCE_KEYBOARD (and some OEM
            // stylus/touchpad stacks advertise SOURCE_MOUSE with no ids), so the old
            // "keyboard && mouse" test fired on a phone that had neither. A
            // controller must never be mistaken for PC input.
            val inputManager = remember {
                getSystemService(INPUT_SERVICE) as android.hardware.input.InputManager
            }
            var hardwareKeyboard by remember { mutableStateOf(false) }
            var hardwareMouse by remember { mutableStateOf(false) }
            DisposableEffect(inputManager) {
                fun refresh() {
                    var keyboard = false
                    var mouse = false
                    inputManager.inputDeviceIds.forEach { id ->
                        val device = runCatching { inputManager.getInputDevice(id) }.getOrNull()
                            ?: return@forEach
                        if (device.isVirtual) return@forEach
                        val sources = device.sources
                        val gamepad = (sources and (
                            android.view.InputDevice.SOURCE_GAMEPAD or
                                android.view.InputDevice.SOURCE_JOYSTICK
                            )) != 0
                        if (!gamepad &&
                            (sources and android.view.InputDevice.SOURCE_KEYBOARD) ==
                            android.view.InputDevice.SOURCE_KEYBOARD &&
                            device.keyboardType != android.view.InputDevice.KEYBOARD_TYPE_NONE
                        ) {
                            keyboard = true
                        }
                        // A genuine mouse, not an emulated/stylus pointer: real
                        // hardware reports non-zero vendor and product ids.
                        if ((sources and android.view.InputDevice.SOURCE_MOUSE) ==
                            android.view.InputDevice.SOURCE_MOUSE &&
                            device.vendorId != 0 &&
                            device.productId != 0
                        ) {
                            mouse = true
                        }
                    }
                    hardwareKeyboard = keyboard
                    hardwareMouse = mouse
                }
                val listener = object : android.hardware.input.InputManager.InputDeviceListener {
                    override fun onInputDeviceAdded(deviceId: Int) = refresh()
                    override fun onInputDeviceRemoved(deviceId: Int) = refresh()
                    override fun onInputDeviceChanged(deviceId: Int) = refresh()
                }
                runCatching {
                    inputManager.registerInputDeviceListener(
                        listener,
                        android.os.Handler(android.os.Looper.getMainLooper())
                    )
                }
                refresh()
                onDispose {
                    runCatching { inputManager.unregisterInputDeviceListener(listener) }
                }
            }
            val hardwarePcMode = hardwareKeyboard && hardwareMouse
            // The player can always ask for the touch HUD back, and that choice
            // survives until the activity is recreated. Nothing about input
            // detection is allowed to lock someone out of their own controls.
            var touchHudOverride by remember { mutableStateOf(false) }
            val hideTouchHud = hardwarePcMode && !touchHudOverride && !editMode
            var showConsole by remember { mutableStateOf(false) }
            var showHudMenu by remember { mutableStateOf(false) }
            var showChatIme by remember { mutableStateOf(false) }
            SideEffect {
                // GameKeyboardBar reports the actual text-field mode below. This only
                // clears the flag when the whole keyboard panel is dismissed.
                if (!showChatIme) {
                    isTextInputOpen = false
                    SdlHostBridge.setTextInputActive(false)
                }
            }
            var showExitConfirm by remember { mutableStateOf(false) }
            var chatDraft by remember { mutableStateOf("") }
            // Floating keyboard bar position (drag handle), remembered while the activity lives.
            var keyboardBarOffsetX by remember { mutableStateOf(0f) }
            // I-37: at offset 0 the bar sat exactly on the centered top bar on a 640×360 dp
            // window, and whichever drew last won. It starts one top-bar height lower.
            val hudDensity = LocalDensity.current
            var keyboardBarOffsetY by remember(hudDensity) {
                mutableStateOf(with(hudDensity) { 56.dp.toPx() })
            }
            // The menu keyboard has its own bottom-anchored position: X is centre travel
            // and Y is upward travel from the bottom edge. Keeping it separate prevents
            // the chat bar's initial 56 dp top offset from moving the keyboard to the top.
            var builtInKeyboardOffsetX by remember { mutableStateOf(0f) }
            var builtInKeyboardOffsetY by remember { mutableStateOf(0f) }
            // Size of the HUD layer the draggable panels float in — the chat bar and the
            // built-in keyboard clamp their drags to it (audit I-36).
            var hudLayerSize by remember { mutableStateOf(IntSize.Zero) }
            var sneakLocked by remember { mutableStateOf(false) }
            var sprintLocked by remember { mutableStateOf(false) }
            var selectedSlot by remember { mutableIntStateOf(0) }
            var currentFps by remember { mutableIntStateOf(0) }
            var firstFrameRendered by remember { mutableStateOf(false) }
            var jvmExitedCode by remember { mutableStateOf<Int?>(null) }
            // A failed launch used to drop the player back to the launcher with
            // the log hidden behind a drawer, which reads as "it just closed".
            // Anything that exits before the first frame, or with a non-zero
            // code, now raises a dialog that leads to the log.
            var exitFailureReason by remember { mutableStateOf<String?>(null) }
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
            // Log lines arrive on the JVM's logging thread and are shown on the UI thread.
            // Handing them over one runnable per line is free for a quiet launch and ruinous
            // for a mod that fails in a loop: the game screen's UI thread is also the thread
            // that draws the HUD, so the queue becomes frame time. Batched, a flood costs one
            // posted runnable per batch (invariant: at most one drain in flight).
            val logCoalescer = remember { UiLogCoalescer(CONSOLE_LOG_MAX_LINES) }

            fun appendLog(line: String) {
                lastBootProgressAtMs = android.os.SystemClock.elapsedRealtime()
                if (!logCoalescer.offer(line)) return
                runOnUiThread {
                    val batch = logCoalescer.drain()
                    if (batch.isEmpty()) return@runOnUiThread
                    // Bounded log, oldest line dropped first. The console drawer is the only
                    // reader, and only while the player has it open; nothing may grow without
                    // limit or a log-looping mod eventually takes the whole session down.
                    val overflow = consoleLines.size + batch.size - CONSOLE_LOG_MAX_LINES
                    if (overflow > 0) {
                        val drop = minOf(overflow, consoleLines.size)
                        repeat(drop) { consoleLines.removeAt(0) }
                        val keepFrom = (batch.size - CONSOLE_LOG_MAX_LINES).coerceAtLeast(0)
                        consoleLines.addAll(batch.subList(keepFrom, batch.size))
                    } else {
                        consoleLines.addAll(batch)
                    }
                }
            }

            fun detectAudioIssue(line: String) {
                if (audioFailureHint != null) return
                // Matched case-insensitively instead of lowercasing the line first: this runs
                // on every JVM log line, and a lowercased copy per line is pure garbage for
                // the collector on a device already tight on memory. It also removes the
                // locale trap — `lowercase()` under a Turkish locale turns "I" into "ı" and
                // the patterns stop matching.
                fun has(needle: String) = line.contains(needle, ignoreCase = true)
                val hint = when {
                    has("unsatisfiedlinkerror") && has("openal") ->
                        "OpenAL library failed to load; game audio is unavailable."
                    has("al lib") && (has("error") || has("failed")) ->
                        "OpenAL reported a device error; game audio may be silent."
                    has("failed to open") && (has("audio") || has("sound") || has("device") || has("openal")) ->
                        "Minecraft could not open an audio device; game audio may be silent."
                    has("sound engine") && (has("error") || has("fail") || has("shut down") || has("stopped")) ->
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

            DisposableEffect(Unit) {
                releaseAllInputsAction = ::releaseAllKeys
                backAction = {
                    when {
                        showHudMenu -> showHudMenu = false
                        showChatIme -> showChatIme = false
                        showConsole -> showConsole = false
                        editMode -> {
                            // Back out of the editor exactly like Done does, including the
                            // debounce flush: otherwise a slider moved in the last second
                            // is saved by the timer *after* the panel is gone.
                            releaseAllKeys()
                            layoutDirty.set(false)
                            ControlLayoutStore.save(filesDir, layoutConfig)
                            showHudMenu = false
                            editMode = false
                            // The preview screen is the editor; without this, Back saved
                            // and dropped the player onto a HUD with no way back in.
                            if (isPreviewOnly) exitToLauncher(config)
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
                    // The composition can go away while a finger is still on Jump/Sprint
                    // (error screen replacing the game, activity finishing early). Nulling
                    // the hook without releasing first left those keys down inside the game
                    // with nothing left to send the key-up — the player then "walks on their
                    // own" after getting back to the world. Release, then unhook.
                    runCatching { releaseAllKeys() }
                    releaseAllInputsAction = null
                    backAction = null
                }
            }

            // Track the native pointer grab state so the hotbar touch strip can detach
            // whenever the game releases the pointer (inventory, chests, menus): with the
            // pointer free, taps must reach the game surface as native clicks.
            //
            // grabEverReported matters: some engines/versions never call back at all
            // (the new SDL3 window on MC 26.x, and any session that never grabbed).
            // Trusting a permanently-false flag is what made the whole touch HUD
            // disappear on those devices — so the flag only ever *dims* the HUD,
            // and only once the engine has proven it reports grab at all.
            var grabEverReported by remember { mutableStateOf(false) }
            // Real "the player is in a world" evidence, read from the game's own log
            // (Preparing spawn area / Time elapsed / Loaded N advancements). The grab
            // latch below can fire on the title screen on some ports, so the HUD now
            // waits for either this or a timed fallback.
            var worldJoined by remember { mutableStateOf(false) }
            // When the world became playable. The first minute of a world is chunk
            // generation and JIT warmup — the frame rate is genuinely bad there, and
            // without saying so the player concludes the launcher is slow and quits.
            var worldJoinedAtMs by remember { mutableStateOf(0L) }
            // Minecraft only grabs the pointer once a world is running, so this
            // latch is our "the player is actually in a world" signal. The HUD
            // stays hidden until then: a joystick floating over the title screen
            // looks broken and steals taps meant for the menu.
            //
            // Safety net: if a future engine build never reports grab at all, the
            // controls appear anyway after two minutes rather than trapping the
            // player with no way to move. Same reason the keyboard/mouse chip
            // exists — a silent bridge must never cost the player their controls.
            var bridgeSilentFallback by remember { mutableStateOf(false) }
            LaunchedEffect(firstFrameRendered) {
                if (!firstFrameRendered) return@LaunchedEffect
                delay(120_000)
                if (!grabEverReported) bridgeSilentFallback = true
            }
            DisposableEffect(Unit) {
                CallbackBridge.sGrabStateListener = CallbackBridge.GrabStateListener { grabbed ->
                    isGrabbed = grabbed
                    if (grabbed) grabEverReported = true
                }
                onDispose {
                    CallbackBridge.sGrabStateListener = null
                }
            }

            // Some engine ports open/close a native GUI without delivering the grab
            // listener callback. Poll the bridge as a fallback so the HUD and surface
            // injector still change mode at the actual boundary instead of waiting for
            // another touch or lifecycle event.
            LaunchedEffect(firstFrameRendered, hostBridgeLoaded) {
                if (!firstFrameRendered || !hostBridgeLoaded) return@LaunchedEffect
                while (true) {
                    val grabbed = runCatching { CallbackBridge.isGrabbing }.getOrNull()
                    if (grabbed != null && grabbed != isGrabbed) {
                        isGrabbed = grabbed
                        if (grabbed) grabEverReported = true
                    }
                    delay(250)
                }
            }

            LaunchedEffect(hostBridgeLoaded) {
                if (hostBridgeLoaded) {
                    runCatching {
                        LoggerBridge.setListener { text ->
                            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                                // Mirror the first few thousand lines into logcat, then stop.
                                // `latest_kryon.log` already holds every line (LoggerBridge
                                // writes it natively), so the mirror only exists for a quick
                                // `adb logcat` look — and an unbounded mirror is a syscall per
                                // line on the thread that is also draining the JVM's stdout,
                                // which is exactly when a modded boot has thousands of lines.
                                val remaining = jvmLogcatBudget.decrementAndGet()
                                if (remaining >= 0) {
                                    android.util.Log.e("KryonJvmLog", line.take(800))
                                } else if (remaining == -1) {
                                    android.util.Log.e(
                                        "KryonJvmLog",
                                        "logcat mirror stopped after $LOGCAT_MIRROR_MAX_LINES " +
                                            "JVM lines — latest_kryon.log still has all of them"
                                    )
                                }
                                if (!firstJvmLogMarked) {
                                    firstJvmLogMarked = true
                                    bootMark("first JVM log line: ${line.take(80)}")
                                }
                                appendLog(line)
                                detectAudioIssue(line)
                                if (!worldJoined && WorldJoinDetector.isWorldJoin(line)) {
                                    worldJoined = true
                                    worldJoinedAtMs = android.os.SystemClock.elapsedRealtime()
                                    timelineMark(LaunchPhase.WORLD_JOINED)
                                    bootMark("world joined: ${line.take(80)}")
                                }
                            }
                        }
                        CallbackBridge.setGraphicOutputListener(
                            CallbackBridge.GraphicOutputListener {
                                if (!firstFrameRendered) {
                                    firstFrameRendered = true
                                    firstFrameEverRendered = true
                                    timelineMark(LaunchPhase.FIRST_FRAME)
                                    bootMark("Minecraft rendered its first frame")
                                    // Launch succeeded once the first frame is on screen; clear the
                                    // launch checkpoint so normal Android background kills later
                                    // don't falsely report a startup failure.
                                    clearLaunchCheckpoint()
                                }
                                jvmStatus = "${config.instanceName} • Rendering"
                            }
                        )
                        ZLNativeInvoker.sExitListener = ZLNativeInvoker.ExitListener { code, isSignal ->
                            exitListenerHandled = true
                            appendLog("JVM exit signal received (code=$code, isSignal=$isSignal)")
                            if (BootWatchdogPolicy.isLaunchFailure(code, isSignal, firstFrameRendered)) {
                                val note = when {
                                    isSignal ->
                                        "Terminated by native signal ($code). Note: raw GPU/C native signals do not produce a Java stack trace; check hs_err.log and latest_kryon.log below."
                                    !firstFrameRendered ->
                                        "JVM returned (code $code) before rendering its first frame — the engine can report a clean code after a window or renderer setup failure."
                                    else -> "JVM exited with non-zero code $code."
                                }
                                val logTail = runCatching {
                                    if (logFile.isFile) logFile.readLines().takeLast(60).joinToString("\n") else ""
                                }.getOrDefault("")
                                writeCrashReport(config, "Minecraft JVM Exit ($code)", "$note\n\n$logTail")
                            }
                            runOnUiThread {
                                val reachedFrame = firstFrameRendered
                                jvmExitedCode = code
                                jvmStatus = if (code == 0 && !isSignal) "Exited cleanly" else "Exited ($code)"
                                if (code != 0 || isSignal) showConsole = true
                                if (BootWatchdogPolicy.isLaunchFailure(code, isSignal, reachedFrame)) {
                                    exitFailureReason = buildString {
                                        append(
                                            if (reachedFrame) {
                                                "Minecraft stopped after loading (exit $code)."
                                            } else {
                                                "Minecraft stopped before it could draw a frame (exit $code)."
                                            }
                                        )
                                        if (isSignal) append(" Terminated by a native signal — usually the graphics driver.")
                                        append(" The log and a crash report are saved.")
                                    }
                                }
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

            // P0-C 7.4: auto-run the 60-second benchmark once per instance (marker =
            // result file). Samples the same real-frame counter the FPS chip uses;
            // the JSON lands in <instance>/benchmark/latest.json for the ±5%
            // repeatability gate and the per-tier decision tables. Delete the file
            // to re-run.
            LaunchedEffect(firstFrameRendered, hostBridgeLoaded) {
                if (!firstFrameRendered || !hostBridgeLoaded) return@LaunchedEffect
                val benchDir = File(config.workingDir, "benchmark")
                val resultFile = File(benchDir, "latest.json")
                if (resultFile.isFile) return@LaunchedEffect
                // Measure gameplay, not loading screens. The old loop started the
                // moment a frame appeared, so the average was dominated by the title
                // screen, terrain generation and shader compilation — and that number
                // then drove the quality ladder and the renderer A/B. A player who
                // opened the app slowly could be handed a worse renderer on the next
                // launch because of a 20 FPS loading screen.
                val waitStartedAt = android.os.SystemClock.elapsedRealtime()
                while (!isGrabbed && android.os.SystemClock.elapsedRealtime() - waitStartedAt < 180_000L) {
                    delay(500)
                }
                if (!isGrabbed) {
                    appendLog(
                        "Benchmark: skipped — no world was entered within 3 minutes, so " +
                            "there is nothing honest to measure. Play a world once and " +
                            "delete benchmark/latest.json to re-run."
                    )
                    return@LaunchedEffect
                }
                // Give the world a moment to finish its first chunk meshes; those
                // seconds are world load, not the frame rate the player will live at.
                delay(8_000)
                val recorder = BenchmarkRecorder()
                var gameplaySamples = 0
                appendLog("Benchmark: recording ${recorder.durationSeconds}s of in-world FPS (auto-run on first launch)...")
                while (!recorder.isFinished) {
                    val sample = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)
                    // Only in-world frames count; a menu opened mid-window is not
                    // a verdict on the renderer.
                    if (isGrabbed && sample > 0) {
                        recorder.addSample(sample)
                        gameplaySamples++
                    }
                    delay(1000)
                }
                if (gameplaySamples < 30) {
                    appendLog(
                        "Benchmark: discarded — only $gameplaySamples in-world samples " +
                            "(${recorder.durationSeconds}s window). Quality ladder and renderer " +
                            "A/B were left untouched."
                    )
                    return@LaunchedEffect
                }
                val totalRamMb = runCatching {
                    val memInfo = android.app.ActivityManager.MemoryInfo()
                    (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                        .getMemoryInfo(memInfo)
                    memInfo.totalMem / (1024L * 1024L)
                }.getOrDefault(0L)
                val json = recorder.toJson(
                    device = mapOf(
                        "model" to (Build.MODEL ?: "unknown"),
                        "manufacturer" to (Build.MANUFACTURER ?: "unknown"),
                        "api" to Build.VERSION.SDK_INT.toString(),
                        "abi" to (Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"),
                        "totalRamMb" to totalRamMb.toString(),
                        "cpuCores" to Runtime.getRuntime().availableProcessors().toString()
                    ),
                    settings = mapOf(
                        "instanceId" to config.instanceId,
                        "minecraftVersion" to config.minecraftVersion,
                        "renderer" to config.rendererId,
                        "scalePercent" to config.scalePercent.toString(),
                        "javaMajor" to config.javaMajor.toString()
                    )
                ) ?: return@LaunchedEffect
                val avg = BenchmarkStats.average(recorder.samples)
                // One panel-rate reading for the whole post-session decision pass: both the
                // quality ladder and the renderer A/B are panel-relative, because an absolute
                // FPS threshold is wrong on every screen that is not 60 Hz.
                val sessionPanelHz = runCatching { fastestDisplayMode()?.refreshRate?.toInt() }
                    .getOrNull() ?: 0
                val abTargetFps = RendererAutoPick.targetFps(sessionPanelHz)
                // Measured-FPS auto quality ladder: the same window decides whether
                // the next launch gets more pixels or fewer. The state file is read
                // by the launcher process, which is the only side that may touch
                // video settings — they cannot change under a live GL context.
                val ladderDir = File(config.workingDir)
                val ladderResult = runCatching {
                    val currentRd = runCatching {
                        File(config.workingDir, "options.txt").readLines()
                            .firstOrNull { it.startsWith("renderDistance:") }
                            ?.substringAfter(':')?.trim()?.toIntOrNull()
                    }.getOrNull() ?: 6
                    // While internal scaling owns the pixels, the ladder
                    // seeds and holds its scale column at the internal
                    // percent (the surface is pinned at 100 and never
                    // changes, so surface-scale evidence would be fiction).
                    val ladderSeedScale = if (config.internalScalingActive &&
                        config.internalScalePercent > 0
                    ) {
                        config.internalScalePercent
                    } else {
                        config.scalePercent
                    }
                    val previous = QualityAutoPick.readState(ladderDir)
                        ?: QualityAutoPick.State.of(ladderSeedScale, currentRd)
                    val result = QualityAutoPick.fold(
                        previous,
                        avg.toInt(),
                        sessionPanelHz,
                        // 1% low from the same samples: a window whose average
                        // passes but whose worst seconds collapse still earns
                        // a slow strike (see QualityAutoPick.fold).
                        BenchmarkStats.p1Low(recorder.samples),
                        holdScaleSteps = config.internalScalingActive,
                        // Potato opts into gain-aware quality spending; other tiers
                        // retain their existing ladder behavior.
                        leastQualityLoss = config.environment["KRYON_TIER"] == "POTATO"
                    )
                    QualityAutoPick.writeState(ladderDir, result.state)
                    appendLog(
                        "Quality ladder: " +
                            QualityAutoPick.describe(result, avg.toInt(), sessionPanelHz) +
                            if (config.internalScalingActive) {
                                " (Scale steps held: internal scaling owns resolution.)"
                            } else {
                                ""
                            }
                    )
                    result
                }.getOrNull()
                runCatching {
                    benchDir.mkdirs()
                    resultFile.writeText(json)
                }.onSuccess {
                    appendLog("Benchmark: done — avg $avg FPS over ${recorder.durationSeconds}s → benchmark/latest.json (delete the file to re-run)")
                }.onFailure {
                    appendLog("Benchmark: failed to write result: ${it.message}")
                }

                // P3 renderer A/B auto-pick: this60 s window IS the A-leg
                // measurement. Below the DoD floor and with a safe alternative
                // (GPU-probe-proven ES 3.2 for MobileGlues) the flip is written
                // for the NEXT launch — a GL context cannot swap backends live.
                // Sodium/Iris sessions are excluded: those mods force
                // MobileGlues, so a flip would never actually run (mirrors the
                // buildSpec hasGl3Mod guard).
                val modsDir = File(config.workingDir, "mods")
                val hasGl3Mod = runCatching {
                    modsDir.listFiles()?.any { f ->
                        val n = f.name.lowercase()
                        "sodium" in n || "iris" in n
                    } == true
                }.getOrDefault(false)
                val abDir = File(config.workingDir)
                val abState = RendererAutoPick.read(abDir)
                // Keep measuring while the ladder can still move: one cold-start
                // window is not enough to settle a phone, and clearing the marker
                // makes the next session re-run the same 60 s harness. Bounded by
                // QualityAutoPick.MAX_MEASUREMENTS so it stops once it has settled.
                if (ladderResult != null && ladderResult.state.wantsAnotherMeasurement) {
                    runCatching { resultFile.delete() }
                }
                when {
                    abState == null && !hasGl3Mod && avg < abTargetFps -> {
                        val current = RendererBackend.entries.firstOrNull { it.id == config.rendererId }
                            ?: RendererBackend.AUTO
                        val probe = runCatching { GpuProbe.readCache(applicationContext) }.getOrNull()
                        val alt = RendererAutoPick.pickAlternative(
                            current,
                            probe?.esMajor ?: 0,
                            probe?.esMinor ?: 0
                        )
                        if (current != RendererBackend.AUTO && alt != null) {
                            RendererAutoPick.writeFlipPending(abDir, current, avg.toInt(), alt)
                            // Clear the benchmark marker so the B-leg session
                            // re-measures instead of skipping on the marker.
                            runCatching { resultFile.delete() }
                            appendLog(
                                "Renderer A/B: avg $avg FPS < $abTargetFps — " +
                                    "next launch tries ${alt.displayName} (delete renderer_ab.txt to cancel)."
                            )
                        } else {
                            appendLog(
                                "Renderer A/B: avg $avg FPS below target but no safe alternative — " +
                                    "keeping ${config.rendererId}."
                            )
                        }
                    }

                    abState?.get("phase") == "flip_pending" -> {
                        // This session was the B leg (its marker was cleared).
                        val avgA = abState["avgA"]?.toIntOrNull() ?: avg.toInt()
                        val rendererA = runCatching {
                            RendererBackend.valueOf(abState["rendererA"] ?: "")
                        }.getOrNull()
                        val rendererB = runCatching {
                            RendererBackend.valueOf(abState["rendererB"] ?: "")
                        }.getOrNull()
                        if (rendererA != null && rendererB != null) {
                            val winner = if (avg >= avgA) rendererB else rendererA
                            RendererAutoPick.writeDone(abDir, abState, avg.toInt(), winner)
                            appendLog(
                                "Renderer A/B done: A=${rendererA.name} ${avgA} FPS vs " +
                                    "B=${rendererB.name} ${avg.toInt()} FPS → ${winner.name} (applies next launch)."
                            )
                        } else {
                            RendererAutoPick.cancel(abDir)
                            appendLog("Renderer A/B: unreadable state — cancelled.")
                        }
                    }
                }
            }

            // P4 fail-safe, pre-frame leg: a session that goes SILENT for20 s
            // before the first frame is hung, not loading — healthy boots keep
            // streaming boot marks and JVM log lines (both reset the clock),
            // and the minimum-age guard covers the quiet JLI stretch before
            // Minecraft's first stdout. Fires once: aborts to the launcher
            // with the reason in the log instead of sitting on the boot
            // overlay forever. (20 s of silence, not "20 s to first frame" —
            // a slow-but-progressing device must never be killed.)
            LaunchedEffect(isPreviewOnly) {
                if (isPreviewOnly) return@LaunchedEffect
                var heartbeatTicks = 0
                while (!firstFrameRendered && jvmExitedCode == null) {
                    delay(1000)
                    // Heartbeat: freshen the checkpoint while the boot is alive
                    // so launcher recovery ages it by last proof of life, not by
                    // where the boot entered the quiet JLI stretch.
                    if (++heartbeatTicks % 10 == 0) touchLaunchCheckpoint()
                    val now = android.os.SystemClock.elapsedRealtime()
                    val silentMs = now - lastBootProgressAtMs
                    val ageMs = now - bootStartedAtMs
                    if (BootWatchdogPolicy.shouldAbortPreFrame(
                            ageMs = ageMs,
                            silentMs = silentMs,
                            stageText = launchStage,
                            firstFrameRendered = firstFrameRendered,
                            jvmExitedCode = jvmExitedCode
                        )
                    ) {
                        appendLog(
                            "Fail-safe: no frame and no boot progress for ${silentMs / 1000}s — aborting the session."
                        )
                        // Never leave a hung boot silent: the report (and the
                        // durable marker written with it) is what arms the
                        // one-shot safe launch on the next Play.
                        runCatching {
                            writeCrashReport(
                                config,
                                header = "Kryon stopped a Minecraft launch that produced no output for ${silentMs / 1000}s.",
                                body = buildString {
                                    appendLine("The launch stayed at '$launchStage' with no boot progress or JVM output for ${silentMs / 1000}s.")
                                    appendLine("Kryon stopped it so the launcher would not sit on a frozen boot screen forever.")
                                    appendLine()
                                    appendLine("Pressing Play again will try the safer renderer and reduced settings once.")
                                }
                            )
                        }
                        delay(500)
                        exitToLauncher(config)
                        return@LaunchedEffect
                    }
                }
            }

            // P4 fail-safe, post-frame leg: frames existed, then the counter
            // sat at0 for20 s while the window had focus — the render loop is
            // dead (the A14 black-screen class: surface gone, process alive).
            // Focus check excludes Home/backgrounding and the IME stealing
            // focus in chat; JVM exit is handled elsewhere.
            LaunchedEffect(firstFrameRendered, hostBridgeLoaded) {
                if (!firstFrameRendered || !hostBridgeLoaded) return@LaunchedEffect
                var zeroStreak = 0
                while (true) {
                    delay(1000)
                    if (jvmExitedCode != null || isFinishing) return@LaunchedEffect
                    if (!hasWindowFocus()) {
                        zeroStreak = 0
                        continue
                    }
                    val fps = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)
                    zeroStreak = if (fps <= 0) zeroStreak + 1 else 0
                    if (BootWatchdogPolicy.shouldAbortPostFrame(
                            zeroMs = zeroStreak * 1000L,
                            hasWindowFocus = true,
                            firstFrameRendered = firstFrameRendered,
                            jvmExitedCode = jvmExitedCode
                        )
                    ) {
                        appendLog("Fail-safe: no rendered frames for ${zeroStreak}s while focused (fps=0) — aborting.")
                        // Leave evidence for the *next* launch. A pack that hangs its
                        // first frame prints nothing at all, so without this marker the
                        // recovery path would only know "the process stopped" and would
                        // re-launch the same pack forever.
                        runCatching {
                            val f = File(
                                config.workingDir.ifBlank { filesDir.absolutePath },
                                "latest_kryon.log"
                            )
                            f.appendText(
                                "\n${ShaderSafety.ZERO_FRAME_MARKER} no frames for ${zeroStreak}s while focused " +
                                    "(fps=0), fail-safe aborted the session\n"
                            )
                        }
                        // Durable evidence, same as a pre-frame abort: report
                        // file for the dialog, marker for the safe launch.
                        runCatching {
                            recordLaunchFailureMarker(
                                config,
                                "Session stopped rendering frames (fps=0 for ${zeroStreak}s while focused)"
                            )
                            writeCrashReport(
                                config,
                                header = "Kryon stopped a Minecraft session that stopped rendering frames.",
                                body = buildString {
                                    appendLine("Frames were measured at 0 FPS for ${zeroStreak}s while the game window had focus.")
                                    appendLine("This usually means the renderer or shader pipeline wedged after the first frame.")
                                    appendLine()
                                    appendLine("Pressing Play again will try the safer renderer and reduced settings once.")
                                }
                            )
                        }
                        delay(500)
                        exitToLauncher(config)
                        return@LaunchedEffect
                    }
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

            // Floor 50 → 35: the low-end shader path passes 40%. Manual slider
            // values are still ≥50 by construction.
            val scalePercent = config.scalePercent.coerceIn(25, 100)
            // P1 DRS: the LIVE scale. Starts at the user's pinned value (the
            // hard quality ceiling) and only ever steps down toward the
            // controller's50% floor. Every surface/touch path reads THIS so
            // the buffer size, CallbackBridge.windowWidth and the input
            // mapping can never disagree after a step.
            var activeScalePercent by remember { mutableStateOf(scalePercent) }
            val launchProfileScalePercent = config.profileScalePercent.takeIf { it > 0 }
                ?: config.scalePercent
            val launchGuiScaleChoice = config.guiScaleChoice.takeIf {
                it in 0..GuiScaleResolver.MAX_SCALE
            } ?: GuiScaleResolver.AUTO

            // Display metrics can still describe the phone's official panel after a
            // custom/replacement panel is fitted. The SurfaceView dimensions are the
            // dimensions Minecraft will actually receive, so they are the source of
            // truth for the initial GUI plan. Internal Render Scale owns its own
            // framebuffer and the touch-controls preview is not a game launch.
            fun launchGuiPlanFor(physW: Int, physH: Int): GuiPlan? {
                if (isPreviewOnly || config.internalScalingActive || physW <= 0 || physH <= 0) {
                    return null
                }
                val profilePercent = launchProfileScalePercent
                val desired = launchGuiScaleChoice
                val searchSpan = config.interfaceSearchSpan.takeIf { it >= 0 }
                    ?: GuiScaleResolver.COMFORT_SEARCH_SPAN
                return GuiScaleResolver.planWithPotatoReference(
                    physW,
                    physH,
                    profilePercent,
                    desired,
                    preferCompact = config.compactInterface,
                    neverRaiseForInterface = config.neverRaiseForInterface,
                    interfaceSearchSpan = searchSpan
                )
            }

            fun applyLaunchGuiPlan(plan: GuiPlan) {
                activeScalePercent = plan.surfacePercent
                // Keep the native launch ceiling and DRS floor consistent with the
                // surface we are about to hand to Minecraft. The profile value is
                // retained separately in launchProfileScalePercent for re-planning.
                val environment = config.environment.toMutableMap()
                environment["KRYON_RESOLUTION_SCALE"] = plan.surfacePercent.toString()
                environment["KRYON_MIN_SCALE"]?.toIntOrNull()?.let { minimum ->
                    environment["KRYON_MIN_SCALE"] = minOf(minimum, plan.surfacePercent).toString()
                }
                config = config.copy(scalePercent = plan.surfacePercent, environment = environment)
                activeLaunchConfig = config
                // DRS reads this when its effect starts after the first frame. Keep
                // its band lock on the GUI scale actually written for this surface.
                configuredGuiScale = plan.guiScale
            }

            // A native Minecraft GUI owns the screen as soon as the engine releases the
            // pointer. Do not wait 300 ms and do not leave a dimmed, tappable Kryon HUD
            // above inventory/settings sliders. The editor is the explicit exception:
            // it needs the controls visible so they can be arranged.
            val controlsInWorld = worldJoined || grabEverReported || editMode ||
                isPreviewOnly || bridgeSilentFallback
            val guiOpen = controlsInWorld && grabEverReported && !isGrabbed && !editMode
            LaunchedEffect(guiOpen, editMode, showHudMenu, showChatIme, hostBridgeLoaded) {
                // A native GUI, launcher menu, chat field, or editor must not inherit
                // a key/mouse hold from the world underneath it.
                if (guiOpen || editMode || showHudMenu || showChatIme) releaseAllKeys()
            }

            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                var gameSurfaceView by remember { mutableStateOf<SurfaceView?>(null) }

                // Sets the surface to `percent` of the view's own measured size, so the
                // buffer aspect always matches the view on screen (no side borders).
                // Dynamic resolution is normally pinned off (see PendingLaunchConfig);
                // when it is enabled, frame time comes from CallbackBridge.getCurrentFps —
                // the same counter the FPS chip and the benchmark read.
                fun applySurfaceScale(view: SurfaceView, percent: Int) {
                    val physW = view.width.coerceAtLeast(1)
                    val physH = view.height.coerceAtLeast(1)
                    val scaled = SurfaceScaleHelper.computeScaledSize(physW, physH, percent)
                    view.holder.setFixedSize(scaled.gameWidth, scaled.gameHeight)
                }

                // Session measurement, always on. It used to sit inside the DRS
                // loop, but DRS is off by design since 1.0.11 (each resize re-derived
                // the GUI scale), so that loop never runs and the launcher was pacing
                // every launch from a guess. What the device actually sustained no longer
                // rewrites the selected cap, but it is the only honest source for the
                // FPS history the player sees and for the opt-in performance report.
                LaunchedEffect(firstFrameRendered, hostBridgeLoaded) {
                    if (!firstFrameRendered || !hostBridgeLoaded) return@LaunchedEffect
                    val samples = mutableListOf<Int>()
                    val postWarmupSamples = mutableListOf<Int>()
                    var postWarmupSampleCount = 0
                    val measurementStartedAt = android.os.SystemClock.elapsedRealtime()
                    val activeTier = config.environment["KRYON_TIER"]
                        ?.trim()
                        ?.uppercase()
                        ?.takeIf { it.isNotEmpty() }
                        ?: "DEFAULT"
                    sessionPanelHz = runCatching { fastestDisplayMode()?.refreshRate?.toInt() }
                        .getOrNull() ?: 0
                    while (true) {
                        delay(1_000)
                        val fps = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)
                        // 0-1 FPS is a stall (world load, shader compile, GC), and an
                        // unfocused game is not a frame-rate measurement either.
                        if (fps <= 1 || !isGrabbed) continue
                        val idleMs = android.os.SystemClock.elapsedRealtime() - lastInputAtMs
                        if (idleMs > 45_000L) continue
                        // P6b ADPF hint: feed the scheduler from the always-on
                        // measurement loop so hints flow whether or not DRS
                        // is running (profiles with DRS off previously got
                        // no hint session at all). Averaged 1 s frame time —
                        // coarse, but honest; per-frame reporting would need
                        // a callback on the render thread itself.
                        reportFrameToScheduler(1000.0 / fps)
                        val elapsedSeconds = ((android.os.SystemClock.elapsedRealtime() - measurementStartedAt) / 1000L)
                            .toInt()
                            .coerceAtLeast(0)
                        samples += fps
                        // Wait two elapsed minutes for chunk loading & shader compilation
                        // to settle, then record one snapshot per 30 valid samples. The
                        // rolling buffer is capped independently of this snapshot cadence.
                        if (elapsedSeconds >= 120) {
                            postWarmupSampleCount += 1
                            postWarmupSamples += fps
                            if (postWarmupSamples.size > 180) {
                                postWarmupSamples.removeAt(0)
                            }
                            if (postWarmupSampleCount >= 30 && postWarmupSampleCount % 30 == 0) {
                                val panelHz = runCatching { fastestDisplayMode()?.refreshRate?.toInt() }
                                    .getOrNull() ?: sessionPanelHz.takeIf { it > 0 } ?: 60
                                val sorted = postWarmupSamples.sorted()
                                val peakFps = sorted.last()
                                val avgFps = postWarmupSamples.average()
                                val sustained = com.kryon.launcher.core.performance.FrameStability.sustainedFps(postWarmupSamples)
                                val worst = sorted.first()
                                val p1Low = com.kryon.launcher.core.runtime.BenchmarkStats.p1Low(postWarmupSamples)
                                val p95Idx = kotlin.math.ceil(0.95 * sorted.size).toInt().coerceIn(1, sorted.size) - 1
                                val p95Fps = sorted[p95Idx]
                                val perfObj = org.json.JSONObject().apply {
                                    put("tier", activeTier)
                                    put("peakFps", peakFps)
                                    put("averageFps", Math.round(avgFps * 10.0) / 10.0)
                                    put("sustainedFps", sustained)
                                    put("worstFps", worst)
                                    put("p1LowFps", p1Low)
                                    put("p95Fps", p95Fps)
                                    put("durationSeconds", elapsedSeconds)
                                    put("panelHz", panelHz)
                                    put("scalePercent", activeScalePercent)
                                    put("renderer", config.rendererId)
                                    put("minecraftVersion", config.minecraftVersion)
                                    put("sampleCount", postWarmupSamples.size)
                                    put("samples", org.json.JSONArray(postWarmupSamples.takeLast(60)))
                                }
                                runCatching {
                                    File(config.workingDir, "telemetry_perf_${activeTier}.json")
                                        .writeText(perfObj.toString())
                                }
                            }
                        }
                        sessionFlushPending = true
                        sessionSamplesSnapshot = samples.toList()
                        sessionMeasurementMetadata = sessionMeasurementMetadata.copy(
                            scalePercent = activeScalePercent
                        )
                        sessionDrsHitFloor = !config.dynamicResolution ||
                            activeScalePercent <= (config.drsFloorPercent ?: 50)
                        // Refresh the record every 30 s so a session that ends abruptly
                        // (LMK, force stop) still leaves a usable measurement.
                        if (samples.size >= 60) {
                            // "No cheaper picture left" is the input that decides
                            // whether a miss means "buy frames with pixels" or "the
                            // cadence is simply too high for this device".
                            val panelHz = runCatching { fastestDisplayMode()?.refreshRate?.toInt() }
                                .getOrNull() ?: sessionPanelHz.takeIf { it > 0 } ?: 60
                            sessionPanelHz = panelHz
                            val exhausted = !config.dynamicResolution ||
                                activeScalePercent <= (config.drsFloorPercent ?: 50)
                            sessionDrsHitFloor = exhausted
                            val written = writeSessionPerformance(
                                samples = samples,
                                drsHitFloor = exhausted,
                                instanceDir = File(config.workingDir),
                                panelHz = panelHz,
                                metadata = sessionMeasurementMetadata
                            )
                            if (written) sessionFlushPending = false
                            while (samples.size > 30) samples.removeAt(0)
                            sessionSamplesSnapshot = samples.toList()
                        }
                    }
                }

                LaunchedEffect(firstFrameRendered, hostBridgeLoaded) {
                    if (!config.dynamicResolution || !firstFrameRendered || !hostBridgeLoaded) return@LaunchedEffect
                    // System Battery Game Mode: start the session at 50% too,
                    // so the first frames are already cool (not just the DRS
                    // ceiling after the first tick).
                    if (gameModeBattery && activeScalePercent > 50) {
                        activeScalePercent = 50
                        gameSurfaceView?.let { applySurfaceScale(it, 50) }
                    }
                    // 2.5 s step cooldown: a phone whose steady state is below
                    // the 60 FPS budget (30 FPS = 33 ms, permanently "slow")
                    // would otherwise fire setFixedSize every ~2 s — a resize
                    // storm that killed the surface on the Galaxy A14 field
                    // unit (black screen, FPS chip still counting). 2.5 s is
                    // still fast enough to react in about a second, slow
                    // enough that a step's own resize hitch never cascades.
                    // Thresholds track the physical panel's frame budget. A
                    // 60 Hz panel floors at 16.7 ms/frame even when Peak renders
                    // ahead, so fixed 13 ms "fast" thresholds never fired and
                    // DRS never gave resolution back. A 120 Hz panel gets
                    // proportionally tighter bands.
                    val panelHz = fastestDisplayMode()?.refreshRate
                        ?.coerceIn(30f, 240f)?.toInt() ?: 60
                    // An explicit lower frame cap is the cadence DRS must defend:
                    // a 45 FPS battery profile on a 120 Hz panel would otherwise
                    // chase an unreachable 8.3 ms budget and pin the surface at
                    // the floor for no reason. Peak/uncapped ceilings above the
                    // panel still use the physical panel budget here.
                    val targetHz = config.targetFpsCap
                        .takeIf { it in 30..259 }
                        ?.let { minOf(it, panelHz) }
                        ?: panelHz
                    val drsCeiling = if (gameModeBattery) minOf(activeScalePercent, 50) else activeScalePercent
                    val drsFloor = config.drsFloorPercent
                        ?.coerceIn(25, drsCeiling)
                        ?: minOf(50, (drsCeiling - 10).coerceAtLeast(25))
                    val controller = DynamicScaleController(
                        // System Battery Game Mode caps the DRS ceiling at 50%
                        // so heat and battery drain stay in check; the user's
                        // pinned slider is untouched and PERFORMANCE mode
                        // keeps the full ceiling.
                        ceilingPercent = drsCeiling,
                        // SoC prior floor (T606/Mali-G52 → 35%) so DRS has room
                        // below the classic 50% when terrain blows the budget;
                        // null keeps the legacy min(50, ceiling-10) rule.
                        minPercent = drsFloor,
                        // Quality guard: routine 5% steps stop 20 points under
                        // the pinned ceiling, so a capable device keeps a sharp
                        // picture through mild dips. Only proven heavy scenes
                        // (double-step) and catastrophic ones reach the deep
                        // floor above.
                        routineFloorPercent = maxOf(drsFloor, drsCeiling - 20),
                        targetFrameMs = 1000.0 / targetHz,
                        minStepIntervalMs = 2_500L,
                        // Samples arrive every ~500 ms; the legacy alpha (1/30)
                        // meant a ~15 s EMA lag — a 30 FPS phone waited most of
                        // half a minute at its pinned scale before the first
                        // step down. 1/10 reacts in ~5 s of proven load; the
                        // streak + cooldown gates still prevent resize storms.
                        emaAlpha = 1f / 10f
                    )
                    // GUI-band lock (1.3.18): DRS may step down freely inside the
                    // GUI scale the launch surface hosts (the interface grows
                    // smoothly), but crossing into the next integer GUI step would
                    // halve/double the inventory mid-session. Frame-time steps
                    // therefore stop at this floor; thermal caps bypass it (heat
                    // outranks menu stability), and the between-launch quality
                    // ladder re-plans scale + GUI together when DRS runs out of band.
                    val drsGuiFloorPercent = GuiScaleResolver.sameGuiScaleFloorPercent(
                        resources.displayMetrics.widthPixels,
                        resources.displayMetrics.heightPixels,
                        // The surface actually running (Battery Game Mode may have
                        // already capped it below the config percent): anchoring on
                        // the config value could clamp a step UP to a percent the
                        // battery cap just forbade.
                        drsCeiling,
                        configuredGuiScale
                    )
                    // Start at the pinned ceiling every session: the previous
                    // resume-from-persisted behaviour started low and climbed
                    // slowly, so good FPS took a minute. DRS now pulls down
                    // within ~1.5 s of real load instead (adaptive down-steps:
                    // heavy scenes double-step, catastrophic scenes drop to
                    // the floor in one step).
                    // Old persisted scales are stale (they were saved while
                    // menu/idle FPS caps counted as load) and are dropped.
                    File(config.workingDir, "dynamic_scale.txt").delete()
                    File(config.workingDir, "dynamic_scale_v2.txt").delete()
                    val stateFile = File(config.workingDir, "dynamic_scale_v3.txt")
                    // Short loading grace only: the idle/menu gates below
                    // (isGrabbed, 45 s idle, sample cap) already keep
                    // non-gameplay frames out of the EMA, so 1.5 s is enough
                    // for the world to appear — the old 5 s delay was pure
                    // lost FPS on the first seconds of gameplay.
                    // World-entry grace: the first seconds in a world are
                    // terrain generation + light propagation + chunk meshing,
                    // i.e. CPU work DRS cannot fix by shrinking the picture.
                    // Sample it and DRS spends the floor during exactly the
                    // window where the frame rate is about to recover on its
                    // own (field report: 20 FPS on entry, 60-100 a few minutes
                    // later, with the scale left in the wrong place).
                    delay(3_000)
                    // P6a re-apply after world load (guard against any bridge reset).
                    runOnUiThread { boostMainThreadPriority() }
                    // Kryon 1.0 thermal governor: the DRS loop polls the
                    // SoC thermal status every tick. Heat caps the ceiling
                    // immediately (applyThermalCap); cooling releases it
                    // gradually through the normal hysteresis path.
                    val thermalTracker = com.kryon.launcher.core.performance.ThermalTracker()
                    var drsDisabled = false
                    var gameplaySamples = 0

                    var stallTicks = 0
                    var lastAppliedStepAtMs = Long.MIN_VALUE / 2
                    while (!drsDisabled) {
                        delay(500)
                        val fps = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)
                        if (fps <= 0) continue
                        // Compile stalls (shader apply, world load) drop FPS
                        // to 1-3 for seconds. Feeding those into the EMA
                        // looks like catastrophic load and fires resize
                        // steps mid-compile — the freeze that only a
                        // display off/on fixed. A stall is not a
                        // performance signal: thermal caps still apply
                        // below, but the EMA is not fed.
                        val isStall = fps < 4
                        if (!isStall) stallTicks = 0 else stallTicks++
                        val frameTimeMs = 1000.0 / fps
                        // (ADPF hint reporting lives in the always-on session
                        // loop: hints must flow with DRS off too.)
                        // Only gameplay says anything about load. Minecraft caps its
                        // menus at 60 FPS and 26.x drops to 30 after a minute without
                        // input; the first seconds in a world are terrain generation.
                        val idleMs = android.os.SystemClock.elapsedRealtime() - lastInputAtMs
                        if (!isGrabbed || idleMs > 45_000L) continue
                        // Only the first couple of gameplay samples are
                        // terrain-gen churn; after that the EMA is trustworthy.
                        // (Was 4, then 20 — every extra sample is a second of
                        // 15 FPS DRS should already be fixing.)
                        if (++gameplaySamples <= 2) continue

                        val thermalNewScale = runCatching {
                            val status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                (getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)
                                    ?.currentThermalStatus ?: 0
                            } else {
                                0
                            }
                            val budget = thermalTracker.observe(status)
                            budget.scaleCapPercent?.let { controller.applyThermalCap(it) }
                                ?: if (budget.state == com.kryon.launcher.core.performance.ThermalState.NOMINAL) {
                                    controller.clearThermalCap()
                                    null
                                } else {
                                    null
                                }
                        }.getOrNull()
                        // Suppress frame-time samples for 1 s after an applied
                        // step: the resize itself hitches the next frames, and
                        // feeding that hitch into the EMA caused cascade
                        // down-steps (the "FPS keeps dropping" spiral).
                        // Thermal caps are NOT suppressed — heat acts now.
                        val nowMs = System.currentTimeMillis()
                        if (thermalNewScale == null && nowMs - lastAppliedStepAtMs < 1_000L) continue
                        // Thermal caps act immediately (above); only the
                        // frame-time EMA feed is suppressed during stalls.
                        if (isStall && thermalNewScale == null) continue
                        val rawNewScale = thermalNewScale ?: (controller.onSample(frameTimeMs) ?: continue)
                        // Band-locked frame-time steps (see drsGuiFloorPercent): a
                        // step that would cross the GUI integer boundary is held at
                        // the band floor — and when the floor IS the current scale
                        // the equality check below turns it into a no-op.
                        val newScale = if (thermalNewScale == null) {
                            maxOf(rawNewScale, drsGuiFloorPercent)
                        } else {
                            rawNewScale
                        }
                        if (newScale == activeScalePercent) continue
                        val view = gameSurfaceView ?: continue
                        val previousScale = activeScalePercent
                        activeScalePercent = newScale
                        lastAppliedStepAtMs = nowMs
                        // View dimensions only: the buffer aspect then always
                        // matches the on-screen view, so the game fills the
                        // screen with no side borders at any scale.
                        applySurfaceScale(view, newScale)
                        // Same path as the initial sizing: setFixedSize →
                        // surfaceChanged → CallbackBridge.windowWidth/Height →
                        // nativeSendScreenSize — so the game resize and the
                        // touch mapping (viewToGameCoords reads windowWidth)
                        // stay coherent with the buffer automatically.
                        runCatching { stateFile.writeText(newScale.toString()) }
                        appendLog(
                            "Dynamic resolution: ${controller.ceilingPercent}% -> ${newScale}% " +
                                "(${fps} FPS, ${frameTimeMs.toInt()} ms/frame)"
                        )
                        // Health check: give the resize 1.5 s, then verify the
                        // surface still produces frames. A momentary fps==0
                        // is a hitch, not a dead surface — re-check once
                        // after a second grace before giving up. Only a
                        // genuinely invalid surface (the A14 black-screen
                        // signature) or frames still absent after both
                        // checks reverts the step and switches DRS off.
                        delay(1500)
                        var surfaceAlive = runCatching { view.holder.surface.isValid }.getOrDefault(false)
                        var fpsAfter = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)
                        if (surfaceAlive && fpsAfter <= 0) {
                            delay(1500)
                            surfaceAlive = runCatching { view.holder.surface.isValid }.getOrDefault(false)
                            fpsAfter = runCatching { CallbackBridge.getCurrentFps() }.getOrDefault(0)
                        }
                        if (!surfaceAlive || fpsAfter <= 0) {
                            activeScalePercent = previousScale
                            controller.resumeAt(previousScale)
                            runCatching {
                                applySurfaceScale(view, previousScale)
                                stateFile.writeText(previousScale.toString())
                            }
                            drsDisabled = true
                            lastAppliedStepAtMs = System.currentTimeMillis()
                            appendLog(
                                "Dynamic resolution: step to ${newScale}% lost the surface " +
                                    "(fps=$fpsAfter) — reverted to ${previousScale}%, DRS off for this session."
                            )
                        }
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        KryonGameSurfaceView(ctx).apply {
                            var lastSetGameW = -1
                            var lastSetGameH = -1

                            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                                val physW = v.width
                                val physH = v.height
                                if (physW > 0 && physH > 0) {
                                    // Before the JVM starts, measure the actual view and
                                    // re-plan once from those dimensions. Afterwards this
                                    // listener must only follow DRS, never reset to launch.
                                    val initialPlan = if (!jvmStarted && !jvmStartedProcessWide) {
                                        launchGuiPlanFor(physW, physH)
                                    } else {
                                        null
                                    }
                                    if (initialPlan != null) applyLaunchGuiPlan(initialPlan)
                                    val surfacePercent = initialPlan?.surfacePercent ?: activeScalePercent
                                    val scaled = SurfaceScaleHelper.computeScaledSizePreserveAspect(physW, physH, surfacePercent)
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
                                    val initialPlan = if (!jvmStarted && !jvmStartedProcessWide) {
                                        launchGuiPlanFor(physW, physH)
                                    } else {
                                        null
                                    }
                                    if (initialPlan != null) applyLaunchGuiPlan(initialPlan)
                                    val surfacePercent = initialPlan?.surfacePercent ?: activeScalePercent
                                    val scaled = SurfaceScaleHelper.computeScaledSizePreserveAspect(physW, physH, surfacePercent)
                                    if (initialPlan != null) {
                                        // SurfaceScaleHelper rounds and preserves aspect,
                                        // while the resolver's search uses integer rungs.
                                        // Resolve once more against the exact buffer so a
                                        // one-pixel threshold cannot write a different GUI.
                                        val requested = if (launchGuiScaleChoice in 1..GuiScaleResolver.MAX_SCALE) {
                                            launchGuiScaleChoice
                                        } else {
                                            GuiScaleResolver.MAX_SCALE
                                        }
                                        val actualGuiScale = GuiScaleResolver.resolveForSurface(
                                            requested,
                                            scaled.gameWidth,
                                            scaled.gameHeight
                                        )
                                        configuredGuiScale = actualGuiScale
                                        // The options writer in ViewModel ran before this
                                        // view had a measured size. Re-assert just guiScale
                                        // now, before Minecraft reads options.txt.
                                        writeLaunchGuiScale(config.workingDir, actualGuiScale)
                                    }
                                    if (scaled.gameWidth != lastSetGameW || scaled.gameHeight != lastSetGameH) {
                                        lastSetGameW = scaled.gameWidth
                                        lastSetGameH = scaled.gameHeight
                                        holder.setFixedSize(scaled.gameWidth, scaled.gameHeight)
                                    }
                                    voteHighestFrameRate(holder.surface, config.targetFpsCap)

                                    // Match the reference launch order: register SDL's
                                    // Activity/Surface before the engine bridge window is
                                    // attached. GLFW launches configure the bridge as disabled
                                    // and never load SDL.
                                    if (hostBridgeLoaded) {
                                        runCatching {
                                            configureSdlHost(
                                                config = config,
                                                surface = holder.surface,
                                                surfaceWidth = scaled.gameWidth,
                                                surfaceHeight = scaled.gameHeight,
                                                physicalWidth = physW,
                                                physicalHeight = physH
                                            )
                                        }.onFailure { err ->
                                            android.util.Log.w("KryonGame", "SDL host setup failed", err)
                                        }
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
                                            if (sdlHostConfigured) clearSdlHost()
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
                                        if (sdlHostConfigured) {
                                            runCatching {
                                                SdlHostBridge.updateSurfaceSize(
                                                    holder.surface,
                                                    surfaceWidth,
                                                    surfaceHeight,
                                                    width.coerceAtLeast(surfaceWidth),
                                                    height.coerceAtLeast(surfaceHeight)
                                                )
                                            }
                                        }
                                    }
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    surfaceAlive = false
                                    releaseAllKeys()
                                    if (sdlHostConfigured) {
                                        runCatching { SdlHostBridge.detachSurface() }
                                    }
                                    if (hostBridgeLoaded) {
                                        runCatching { ZLBridge.releaseBridgeWindow() }
                                            .onFailure { err ->
                                                appendLog("Could not detach the game surface: ${err.message}")
                                            }
                                    }
                                }
                            })
                        }.also {
                            gameSurfaceView = it
                            (it as? KryonGameSurfaceView)?.bridgeReady = hostBridgeLoaded
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .bedrockGameTouchInput(
                            // While the floating keyboard owns the screen, its drag and
                            // text-field taps must not also become Minecraft camera/menu
                            // input underneath the panel.
                            // Launcher menus and the editor own every tap. Keep the
                            // surface injector active for a native Minecraft GUI: that
                            // injector is what turns a touch into the native menu's click,
                            // drag and scroll. Only the launcher HUD is suppressed by
                            // guiOpen; disabling it here would make native menus unusable.
                            editMode = editMode || showChatIme || showHudMenu,
                            nativeMenuOpen = guiOpen,
                            hostBridgeLoaded = hostBridgeLoaded,
                            lookSensitivity = layoutConfig.lookSensitivity,
                            invertY = layoutConfig.invertY,
                            touchToInteract = true,
                            onMenuTapCompleted = {
                                if (!isGrabbed && hostBridgeLoaded) {
                                    uiScope.launch {
                                        for (waitMs in longArrayOf(60L, 120L)) {
                                            delay(waitMs)
                                            if (!isGrabbed && !showChatIme &&
                                                runCatching { CallbackBridge.sCursorShape }.getOrDefault(0) == GLFW_IBEAM_CURSOR
                                            ) {
                                                chatDraft = ""
                                                showChatIme = true
                                                break
                                            }
                                        }
                                    }
                                }
                            }
                        )
                )

                // Animated loading screen while JVM & Minecraft initialize so the screen is never blank
                if (!firstFrameRendered && !isPreviewOnly && jvmExitedCode == null) {
                    // Poll the activity-level launch stage so the overlay shows live
                    // progress (env → JRE libs → JLI → first frame) instead of a frozen
                    // status while a slow device boots for minutes.
                    var liveBootStage by remember { mutableStateOf("") }
                    LaunchedEffect(Unit) {
                        while (true) {
                            liveBootStage = launchStage
                            kotlinx.coroutines.delay(400L)
                        }
                    }
                    GameBootOverlay(
                        instanceName = config.instanceName,
                        minecraftVersion = config.minecraftVersion.ifBlank { "Java" },
                        rendererName = config.rendererId.uppercase(),
                        bootStage = liveBootStage,
                        logTail = consoleLines.takeLast(3),
                        onShowLogs = { showConsole = true },
                        onExit = { exitToLauncher(config) }
                    )
                }

                // Top HUD layer respecting cutouts/insets
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .onSizeChanged { hudLayerSize = it }
                ) {
                    if (!guiOpen && !showHudMenu && !showChatIme &&
                        (editMode || layoutConfig.slotFor("topbar").visible)
                    ) {
                        BedrockTopBar(
                        layoutConfig = layoutConfig,
                        editMode = editMode,
                        showHudMenu = showHudMenu,
                        currentFps = currentFps,
                        currentScalePercent = activeScalePercent,
                        hostBridgeLoaded = hostBridgeLoaded,
                        isGrabbed = isGrabbed,
                        onOpenChat = {
                            chatDraft = ""
                            showChatIme = true
                        },
                        onToggleMenu = { showHudMenu = !showHudMenu },
                        onDoneEditing = {
                            releaseAllKeys()
                            // The debounced slider save is still armed; flush it now so the
                            // layout on disk is exactly what the player just arranged.
                            layoutDirty.set(false)
                            ControlLayoutStore.save(filesDir, layoutConfig)
                            showHudMenu = false
                            editMode = false
                        },
                        // Presets from the top bar are layout edits like any other, so
                        // picking the wrong one is one undo away from the old layout.
                        onUpdateLayout = { applyHudEdit(it) }
                        )
                    }

                    // Top-Left Status Chip: only visible while booting (disappears once first frame renders!)
                    if ((!firstFrameRendered || audioIssue != null) &&
                        !guiOpen && !showHudMenu && !showChatIme
                    ) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = 8.dp, start = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!firstFrameRendered) {
                                Surface(
                                    color = HudPalette.InkPanelAlt99,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = jvmStatus,
                                        color = HudPalette.TextSoft,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            audioIssue?.let { hint ->
                                Surface(
                                    color = HudPalette.RustCC,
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
                                            color = HudPalette.Peach,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Dismiss audio warning",
                                            tint = HudPalette.Peach,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showChatIme) {
                        GameKeyboardBar(
                            chatDraft = chatDraft,
                            offsetX = keyboardBarOffsetX,
                            offsetY = keyboardBarOffsetY,
                            keyboardScale = layoutConfig.keyboardScale,
                            isGrabbed = isGrabbed,
                            hostBridgeLoaded = hostBridgeLoaded,
                            onDraftChange = { chatDraft = it },
                            onDragOffset = { x, y ->
                                // GameKeyboardBar owns clamping and emits an absolute
                                // position; adding deltas here would fight that clamp.
                                keyboardBarOffsetX = x
                                keyboardBarOffsetY = y
                            },
                            bounds = hudLayerSize,
                            builtInOffsetX = builtInKeyboardOffsetX,
                            builtInOffsetY = builtInKeyboardOffsetY,
                            onBuiltInDragOffset = { x, y ->
                                builtInKeyboardOffsetX = x
                                builtInKeyboardOffsetY = y
                            },
                            onResizeKeyboard = { newScale ->
                                // Persisted by the debounced effect above, not per step.
                                layoutConfig = layoutConfig.copy(keyboardScale = newScale)
                                layoutDirty.set(true)
                            },
                            onClose = { showChatIme = false },
                            onTextInputOpenChanged = {
                                isTextInputOpen = it
                                SdlHostBridge.setTextInputActive(it)
                            }
                        )
                    }

                    if (showConsole && !guiOpen && !showHudMenu && !showChatIme) {
                        ConsoleLogsDrawer(
                            consoleLines = consoleLines,
                            onClose = { showConsole = false }
                        )
                    }

                    // Controls exist in a world, not on a title screen. [guiOpen] was
                    // computed above so the same state can suppress the surface injector,
                    // top bar and action buttons without a delayed recomposition.
                    // Escape hatch first: it must be reachable even when the touch
                    // HUD is toggled off, or a player who hid the controls has no way
                    // back on a keyboard+mouse setup.
                    if (hideTouchHud && !guiOpen && !showHudMenu && !showChatIme) {
                        Surface(
                            color = HudPalette.InkA6,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(14.dp)
                                .clickable {
                                    releaseAllKeys()
                                    touchHudOverride = true
                                    showControls = true
                                }
                        ) {
                            Text(
                                text = "\u2328 Keyboard + mouse — touch controls hidden · tap to show",
                                color = HudPalette.TextSoft,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (showControls) {
                        // PC-style pointer: capture it while the game owns the
                        // pointer so a hardware mouse sends deltas (look) instead
                        // of an absolute cursor. Released whenever a GUI is open.
                        LaunchedEffect(hardwareMouse, isGrabbed, hideTouchHud) {
                            val view = gameSurfaceView ?: return@LaunchedEffect
                            runCatching {
                                // With the touch HUD forced back on, the mouse is a
                                // normal cursor again — capturing it would leave the
                                // player without a pointer in the inventory.
                                if (hardwareMouse && isGrabbed && hideTouchHud) {
                                    view.requestPointerCapture()
                                } else {
                                    view.releasePointerCapture()
                                }
                            }
                        }
                        if (hideTouchHud) {
                            // handled above, outside this block
                        } else if (!controlsInWorld) {
                            // Title screen / loading: no joystick, no action cluster.
                            // The top bar (menu, FPS chip, exit) stays — it is the
                            // only way back out, and it does not cover gameplay.
                        } else if (!guiOpen && !showHudMenu && !showChatIme) {
                            // A native or launcher menu removes the controls from the
                            // composition, not merely their opacity. No launcher button
                            // can steal a tap from an inventory or settings slider.
                        Box(
                            // `alpha(1f)` still costs a fullscreen offscreen layer
                            // in Compose, every frame, on top of a live GL surface.
                            // Only pay for it while a GUI actually dims the HUD.
                            modifier = if (guiOpen) {
                                Modifier.fillMaxSize().alpha(0.35f)
                            } else {
                                Modifier.fillMaxSize()
                            }
                        ) {
                        BedrockControlsOverlay(
                            layoutConfig = layoutConfig,
                            editMode = editMode,
                            inputEnabled = !guiOpen && !showHudMenu && !showChatIme,
                            selectedHudId = selectedHudId,
                            hostBridgeLoaded = hostBridgeLoaded,
                            heldGlfwKeys = heldGlfwKeys,
                            sneakLocked = sneakLocked,
                            sprintLocked = sprintLocked,
                            selectedHotbarSlot = selectedSlot,
                            configuredGuiScale = configuredGuiScale,
                            hasVoiceMod = config.hasVoiceMod,
                            onSelectHudId = { selectedHudId = it },
                            onUpdateLayout = { applyHudEdit(it) },
                            onSneakLockChanged = { sneakLocked = it },
                            onSprintLockChanged = { sprintLocked = it },
                            onSelectedSlotChanged = { selectedSlot = it }
                        )
                        }
                        }
                    }

                    // The "world is still loading" notice. Composed here so it sits
                    // above the controls but below the editor/menus, and it disappears
                    // on its own after a minute (or when tapped).
                    var settleNoticeDismissed by remember { mutableStateOf(false) }
                    var sinceWorldJoinMs by remember { mutableStateOf<Long?>(null) }
                    LaunchedEffect(worldJoined) {
                        if (!worldJoined) {
                            sinceWorldJoinMs = null
                            return@LaunchedEffect
                        }
                        while (true) {
                            val elapsed =
                                android.os.SystemClock.elapsedRealtime() - worldJoinedAtMs
                            sinceWorldJoinMs = elapsed
                            if (elapsed > 61_000L) return@LaunchedEffect
                            delay(1000)
                        }
                    }
                    WorldSettleNotice(
                        sinceWorldJoinMs = sinceWorldJoinMs,
                        suppressed = settleNoticeDismissed || editMode || showHudMenu || showChatIme || guiOpen,
                        onDismiss = { settleNoticeDismissed = true }
                    )

                    // The editor panel is composed AFTER the controls overlay
                    // so it stacks naturally above them (no zIndex hack), and
                    // it docks at the top — the controls below stay visible
                    // and draggable in edit mode.
                    val finishHudEdit: () -> Unit = {
                        releaseAllKeys()
                        layoutDirty.set(false)
                        ControlLayoutStore.save(filesDir, layoutConfig)
                        showHudMenu = false
                        editMode = false
                        if (isPreviewOnly) exitToLauncher(config)
                    }
                    if (editMode) {
                        BedrockHudEditorPanel(
                            layoutConfig = layoutConfig,
                            selectedHudId = selectedHudId,
                            onSelectHudId = { selectedHudId = it },
                            onUpdateLayout = { applyHudEdit(it) },
                            onSaveAndClose = finishHudEdit,
                            canUndo = hudUndoDepth > 0,
                            canRedo = hudRedoDepth > 0,
                            onUndo = { undoHudEdit() },
                            onRedo = { redoHudEdit() },
                            onResetLayout = { applyHudEdit(layoutConfig.resetAllSlots()) }
                        )
                    }

                    // The quick menu is composed after the touch controls so that it
                    // draws above them and receives the taps.
                    // Long-lived scope for injected chat commands (game mode
                    // switcher): declared OUTSIDE the menu's if-block so it
                    // survives the menu closing — every action dismisses the
                    // menu first, and an inner scope would cancel mid-command
                    // (see runChatCommand).
                    val menuCommandScope = androidx.compose.runtime.rememberCoroutineScope()
                    if (showHudMenu && !editMode) {
                        BedrockQuickMenu(
                            layoutConfig = layoutConfig,
                            showControls = showControls,
                            showConsole = showConsole,
                            hostBridgeLoaded = hostBridgeLoaded,
                            commandScope = menuCommandScope,
                            onDismiss = { showHudMenu = false },
                            onOpenKeyboard = {
                                chatDraft = ""
                                // In-world: open Minecraft's chat first (same as the top-bar
                                // chat button) so typed characters land in a real text field
                                // instead of being dropped while the pointer is still grabbed.
                                if (isGrabbed && hostBridgeLoaded) {
                                    CallbackBridge.sendKeyPress(GLFW_KEY_T, true)
                                    CallbackBridge.sendKeyPress(GLFW_KEY_T, false)
                                }
                                showChatIme = true
                            },
                            onToggleControls = {
                                releaseAllKeys()
                                showControls = !showControls
                            },
                            onToggleMovementStyle = {
                                layoutConfig = layoutConfig.copy(useJoystick = !layoutConfig.useJoystick)
                                ControlLayoutStore.save(filesDir, layoutConfig)
                            },
                            onEnterEditMode = {
                                releaseAllKeys()
                                // The menu and the editor are two different modes: leaving
                                // the menu open meant that closing the editor (Done) put the
                                // overlay straight back on screen, which reads as "Done did
                                // nothing". The editor is entered from the menu, never with it.
                                showHudMenu = false
                                editMode = true
                            },
                            onToggleFps = {
                                layoutConfig = layoutConfig.copy(showFps = !layoutConfig.showFps)
                                ControlLayoutStore.save(filesDir, layoutConfig)
                            },
                            onAdjustLookSensitivity = { newSens ->
                                // Persisted by the debounced effect above, not per step.
                                layoutConfig = layoutConfig.copy(lookSensitivity = newSens)
                                layoutDirty.set(true)
                            },
                            onToggleConsole = { showConsole = !showConsole },
                            onExitGame = {
                                if (isPreviewOnly || jvmExitedCode != null) {
                                    exitToLauncher(config)
                                } else {
                                    showExitConfirm = true
                                }
                            }
                        )
                    }

                    exitFailureReason?.let { reason ->
                        MinecraftConfirmDialog(
                            title = "The game stopped",
                            message = reason,
                            detail = "Kryon keeps the full log and the crash report for this launch. " +
                                "\"View log\" opens them; Send report from the launcher attaches them.",
                            confirmText = "View log",
                            onConfirm = {
                                exitFailureReason = null
                                showConsole = true
                            },
                            onDismiss = {
                                exitFailureReason = null
                                exitToLauncher(config)
                            }
                        )
                    }

                    if (showExitConfirm) {
                        MinecraftConfirmDialog(
                            title = "Exit to launcher?",
                            message = "Best safety first: pause menu, then Save & Quit, then exit here.",
                            detail = "Exiting stops the game completely. Your profile, mods and worlds stay exactly as they are, and Play starts it again any time.",
                            confirmText = "Exit Game",
                            onConfirm = {
                                showExitConfirm = false
                                exitToLauncher(config)
                            },
                            onDismiss = { showExitConfirm = false }
                        )
                    }
                }
            }
        }

        window.decorView.post {
            runCatching { hideSystemBars() }
        }
    }

    /** Re-assert only the launcher-managed GUI key after the real surface is known.
     * The rest of options.txt belongs to the instance and must survive unchanged. */
    private fun writeLaunchGuiScale(workingDir: String, guiScale: Int) {
        if (workingDir.isBlank()) return
        val file = File(workingDir, "options.txt")
        if (!file.isFile) return
        runCatching {
            val lines = file.readLines().toMutableList()
            val index = lines.indexOfFirst { it.startsWith("guiScale:") }
            val line = "guiScale:$guiScale"
            if (index >= 0) lines[index] = line else lines.add(line)
            AtomicFileWriter.writeText(file, lines.joinToString("\n") + "\n")
        }.onFailure { err ->
            android.util.Log.w("KryonGame", "Could not apply the measured GUI scale", err)
        }
    }

    private fun rememberConfiguredGuiScale(workingDir: String): Int {
        if (workingDir.isBlank()) return 0
        return runCatching {
            val optFile = File(workingDir, "options.txt")
            if (!optFile.isFile) return 0
            optFile.readLines()
                .firstOrNull { it.startsWith("guiScale:") }
                ?.substringAfter("guiScale:")
                ?.trim()
                ?.toIntOrNull()
                ?: 0
        }.getOrDefault(0)
    }

    private fun setBackgroundAudioMuted(mute: Boolean) {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (mute) {
                if (!mutedByGameLifecycle && !am.isStreamMute(AudioManager.STREAM_MUSIC)) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                    mutedByGameLifecycle = true
                }
            } else if (mutedByGameLifecycle) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                mutedByGameLifecycle = false
            }
        }
    }

    override fun onPause() {
        flushSessionPerformance()
        releaseAllInputsAction?.invoke()
        runCatching { flushLayoutAction?.invoke() }
        if (hostBridgeLoaded) {
            // Auto-open Minecraft's pause menu when switching apps or pressing Home so gameplay & world audio pause.
            if (CallbackBridge.isGrabbing) {
                runCatching {
                    CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, true)
                    CallbackBridge.sendKeyPress(GLFW_KEY_ESCAPE, false)
                }
            }
            runCatching { CallbackBridge.nativeSetWindowAttrib(CallbackBridge.GLFW_FOCUSED, 0) }
        }
        setBackgroundAudioMuted(true)
        super.onPause()
    }

    override fun onStop() {
        flushSessionPerformance()
        releaseAllInputsAction?.invoke()
        runCatching { flushLayoutAction?.invoke() }
        setBackgroundAudioMuted(true)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        setBackgroundAudioMuted(false)
        runCatching { hideSystemBars() }
        if (hostBridgeLoaded) {
            runCatching { CallbackBridge.nativeSetWindowAttrib(CallbackBridge.GLFW_FOCUSED, 1) }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            runCatching { hideSystemBars() }
            requestHighestRefreshRate()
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
        flushSessionPerformance()
        releaseAllInputsAction?.invoke()
        setBackgroundAudioMuted(false)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (sustainedModeApplied) {
            applySustainedPerformanceMode(false)
        }
        ZLNativeInvoker.sExitListener = null
        ZLNativeInvoker.sClipboardHandler = null
        ZLNativeInvoker.sLinkHandler = null
        clearSdlHost()
        if (hostBridgeLoaded) {
            CallbackBridge.setGraphicOutputListener(null)
            // Drop the static log listener: it captures the composition, so leaving it
            // installed leaks the whole Activity after every recreation.
            runCatching { LoggerBridge.setListener(null) }
        }
        previousUncaughtHandler?.let { Thread.setDefaultUncaughtExceptionHandler(it) }
        if (!intent.getBooleanExtra(EXTRA_PREVIEW_ONLY, false)) {
            KryonTelemetryClient.stopPlayingHeartbeat(this, waitBriefly = isExiting && jvmStarted)
        }
        super.onDestroy()
        if (isExiting && jvmStarted) {
            Process.killProcess(Process.myPid())
        }
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        lastInputAtMs = android.os.SystemClock.elapsedRealtime()
        if (!hostBridgeLoaded) return super.dispatchKeyEvent(event)

        // A focused Compose text field owns the complete key event, including gamepad
        // buttons. Otherwise a gamepad press could move the world underneath chat/IME.
        if (isTextInputOpen) return super.dispatchKeyEvent(event)

        // Handle gamepad buttons. Some controllers also report SOURCE_KEYBOARD, so
        // include the device sources just as SDL's Android backend does.
        val isGamepad = isGamepadEvent(event)
        if (isGamepad) {
            val btnIdx = GlfwInputMapper.mapGamepadButtonIndex(event.keyCode)
            if (btnIdx != null) {
                ensureGamepadDirectInputEnabled()
                val pressed: Byte = if (event.action == KeyEvent.ACTION_DOWN) 1 else 0
                CallbackBridge.sGamepadButtonBuffer.put(btnIdx, pressed)
            }
            val sdlHandled = sdlHostConfigured && SdlHostBridge.isEnabled() &&
                SdlHostBridge.sendGamepadKey(event)
            if (sdlHandled || btnIdx != null) return true
        }

        // The built-in soft key pad has no focused BasicTextField, so its hardware
        // keys continue through the normal game/native-menu path.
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

        if (isGamepadEvent(event) && event.actionMasked == MotionEvent.ACTION_MOVE) {
            ensureGamepadDirectInputEnabled()
            if (sdlHostConfigured && SdlHostBridge.isEnabled()) {
                SdlHostBridge.sendGamepadMotion(event)
            }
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

    private fun isGamepadEvent(event: android.view.InputEvent): Boolean {
        val eventSources = event.source
        if ((eventSources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (eventSources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        ) return true
        val device = InputDevice.getDevice(event.deviceId) ?: return false
        if (device.isVirtual) return false
        val sources = device.sources
        return (sources and InputDevice.SOURCE_CLASS_JOYSTICK) != 0 ||
            (sources and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD ||
            (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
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

    /**
     * Arm the ART-side SDL contract only for an explicit LWJGL SDL library argument.
     * LaunchArgsBuilder emits that argument for LWJGL 3.4.1; older GLFW versions therefore
     * keep their existing launch and rendering path unchanged.
     */
    private fun configureSdlHost(
        config: PendingLaunchConfig,
        surface: android.view.Surface,
        surfaceWidth: Int,
        surfaceHeight: Int,
        physicalWidth: Int,
        physicalHeight: Int
    ) {
        val explicitSdlPath = config.launchArgs
            .firstOrNull { it.startsWith("-Dorg.lwjgl.sdl.libname=") }
            ?.substringAfter("-Dorg.lwjgl.sdl.libname=")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val engineDir = resolvedEngineDir.ifBlank { config.nativeEngineDir }
        val sdl2Path = explicitSdlPath
            ?.let { File(it).parentFile?.let { parent -> File(parent, "libSDL2.so").absolutePath } }
            ?: if (engineDir.isNotBlank()) File(engineDir, "libSDL2.so").absolutePath else ""
        val enabled = explicitSdlPath != null

        if (!enabled && sdlHostConfigured) clearSdlHost()
        sdlHostConfigured = enabled
        SdlHostBridge.configure(
            enabled,
            engineDir,
            explicitSdlPath.orEmpty(),
            sdl2Path
        )
        installSdlMainReadyCallback(config)
        if (enabled) {
            SdlHostBridge.attachSurface(
                this, surface, surfaceWidth, surfaceHeight, physicalWidth, physicalHeight
            )
        }
    }

    private fun installSdlMainReadyCallback(config: PendingLaunchConfig) {
        val callback = object : SdlHostBridge.MainReadyCallback {
            override fun onReady(libraryPath: String, status: String) {
                sdlLibraryPath = libraryPath
                sdlMainReadyStatus = status
                saveLaunchCheckpoint(config, "SDL3 main-ready: $status")
            }
        }
        synchronized(sdlHandshakeLock) {
            sdlMainReadyCallback = callback
            SdlHostBridge.setMainReadyCallback(callback)
        }
    }

    private fun clearSdlHost() {
        val shouldClear = synchronized(sdlHandshakeLock) {
            val wasNeeded = sdlHostConfigured || sdlMainReadyCallback != null
            sdlHostConfigured = false
            sdlMainReadyCallback = null
            SdlHostBridge.setMainReadyCallback(null)
            wasNeeded
        }
        if (shouldClear) runCatching { SdlHostBridge.clearHost() }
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
        sdlLibraryPath = null
        sdlMainReadyStatus = "not attempted"
        saveLaunchCheckpoint(config, launchStage)
        installSdlMainReadyCallback(config)
        timelineMark(LaunchPhase.JVM_STARTING)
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

            config.environment["MG_DIR_PATH"]?.takeIf { it.isNotBlank() }?.let { mgPath ->
                MobileGluesConfig.write(
                    File(mgPath),
                    config.environment["KRYON_GPU_VENDOR"].orEmpty(),
                    config.minecraftVersion
                )
            }

            launchStage = "Applying process environment"
            saveLaunchCheckpoint(config, launchStage)
            bootMark("applying process environment")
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
            bootMark("checking launcher + dlopen JRE libraries")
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
            bootMark("exit hook + chdir")
            log("Phase 4/5: Installing exit hook and working directory...")
            ZLBridge.setupExitMethod(applicationContext)
            ZLBridge.initializeGameExitHook()
            if (config.workingDir.isNotBlank()) {
                val rc = ZLBridge.chdir(config.workingDir)
                if (rc != 0) error("chdir failed ($rc) for ${config.workingDir}")
            }

            CallbackBridge.nativeSetUseInputStackQueue(true)

            val scaledLaunchArgs = config.launchArgs.map { arg ->
                when {
                    arg.startsWith("-Dglfwstub.windowWidth=") -> "-Dglfwstub.windowWidth=$width"
                    arg.startsWith("-Dglfwstub.windowHeight=") -> "-Dglfwstub.windowHeight=$height"
                    arg.startsWith("-Dcacio.managed.screensize=") -> "-Dcacio.managed.screensize=${width}x$height"
                    else -> arg
                }
            }
            val safeSummary = LaunchArgsBuilder.redactSensitiveArgs(scaledLaunchArgs)
                .filterNot { it.startsWith("-cp") || it.endsWith(".jar") }
                .take(20)
                .joinToString(" ")
            launchStage = "Calling VMLauncher.launchJVM / JLI_Launch"
            saveLaunchCheckpoint(config, launchStage)
            bootMark("calling VMLauncher.launchJVM (${scaledLaunchArgs.size} args, ${width}x$height)")
            if (!surfaceAlive) {
                error("Game surface was destroyed before the JVM finished booting; aborting instead of starting a windowless JVM.")
            }
            log("Phase 5/5: Launching JVM (${scaledLaunchArgs.size} args, ${width}x$height): $safeSummary ...")
            android.util.Log.e("KryonGame", "Phase 5/5 args(${scaledLaunchArgs.size}): $safeSummary")

            // v0.7.23 peak-perf scheduling: this very thread blocks inside
            // JLI_Launch and becomes Minecraft's main render/tick thread, and
            // every thread the game spawns afterwards inherits both settings.
            // (1) Pin it to the SoC's big cluster so the frame loop can never
            // land on a little core (Zalith ships no affinity; Mojo's is an
            // opt-in pref). (2) Urgent-display priority — P6a boosts the
            // Activity's UI thread; this boosts the JVM/game thread that
            // actually renders the frames. Best-effort (kernel may clamp).
            NativeBridge.pinCurrentThreadToBigCluster()
            runCatching {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            }

            // LWJGL 3.4.1 reaches the launcher through the ART notifyLauncher callback
            // during SDL initialization. The game VM's boolean nativeNotifyLauncher is a
            // separate classloader/JNI contract; do not conflate it with this ART forwarder.
            // The ART callback owns SDL3/SDL2 loading and SDL.setupJNI ordering; do not
            // dlopen SDL here and set SDL_SetMainReady before that callback runs.
            // Only an explicit SDL argument selects this path: GLFW versions must not pay
            // for or depend on an SDL library at all.
            val sdlLibraryPath = scaledLaunchArgs
                .firstOrNull { it.startsWith("-Dorg.lwjgl.sdl.libname=") }
                ?.substringAfter('=')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            this.sdlLibraryPath = sdlLibraryPath
            sdlMainReadyStatus = when {
                sdlLibraryPath == null -> "not attempted (no explicit SDL3 path)"
                sdlHostConfigured -> "deferred to ART notification"
                else -> "ART hand-off not armed"
            }
            // Persist the hand-off state before entering native code: a SIGSEGV can kill
            // this process before either this call or writeCrashReport returns.
            saveLaunchCheckpoint(config, launchStage)
            when {
                sdlLibraryPath == null ->
                    log("Phase 5/5: no explicit SDL3 path; retaining the GLFW launch path")
                sdlHostConfigured ->
                    log("Phase 5/5: SDL3 ART hand-off armed for $sdlLibraryPath")
                else -> {
                    val message = "SDL3 ART hand-off was not armed for $sdlLibraryPath"
                    android.util.Log.w("KryonGame", message)
                    log("Phase 5/5: $message; no prelaunch SDL load attempted")
                }
            }

            val code = VMLauncher.launchJVM(scaledLaunchArgs.toTypedArray())
            launchStage = "VMLauncher returned with code $code"
            bootMark("VMLauncher returned with code $code")
            if (exitListenerHandled || !BootWatchdogPolicy.isLaunchFailure(code, false, firstFrameEverRendered)) {
                // Clean exit after frames rendered (or the exit listener
                // already wrote the report and left the rescue marker).
                clearLaunchCheckpoint()
            } else {
                // Returned before the first frame (or non-clean code with no
                // listener report): the old `code == 0` shortcut erased the
                // checkpoint and the launch failed with no trace at all.
                log("JVM returned (code $code, firstFrame=$firstFrameEverRendered) — writing crash report")
                recordLaunchFailureMarker(
                    config,
                    if (firstFrameEverRendered) {
                        "JVM exited with code $code after rendering (no exit-listener report)"
                    } else {
                        "JVM returned with code $code before the first frame at stage '$launchStage'"
                    }
                )
                writeCrashReport(
                    config,
                    header = "Kryon detected that Minecraft returned before rendering its first frame.",
                    body = buildString {
                        appendLine("JVM returned with exit code $code before the first frame.")
                        appendLine("The engine can report a clean code after a window or renderer setup failure, so Kryon treated this as a failed launch.")
                        appendLine()
                        appendLine("Pressing Play again will try the safer renderer and reduced settings once.")
                    }
                )
            }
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
                appendLine("NativeEngineDir: ${resolvedEngineDir.ifBlank { config.nativeEngineDir }}")
                appendLine("SdlLibraryPath: ${sdlLibraryPath.orEmpty()}")
                appendLine("SdlMainReady: $sdlMainReadyStatus")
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

    /**
     * Freshen the checkpoint's mtime without rewriting it. The boot heartbeat
     * calls this every ~10 s while pre-frame, so launcher-side recovery can
     * age a checkpoint by last proof of life instead of by where the boot
     * happened to be when JLI swallowed the logs. A missing file stays
     * missing: `setLastModified` never creates one, so a heartbeat racing the
     * first frame (or a crash report) cannot resurrect a cleared checkpoint.
     */
    private fun touchLaunchCheckpoint() {
        runCatching {
            val checkpoint = File(filesDir, "active_game_session.txt")
            if (checkpoint.isFile) checkpoint.setLastModified(System.currentTimeMillis())
        }
    }

    /**
     * Durable marker for a launch that died before its first frame.
     *
     * The checkpoint alone cannot carry this signal: [writeCrashReport] and
     * [exitToLauncher] both clear it, and the launcher-side recovery reads a
     * missing checkpoint as "the session rendered, all clear" — which is how
     * a failed launch used to delete its own rescue flags and repeat itself
     * forever. This marker survives both, and `checkLastGameCrash` consumes
     * it to arm the one-shot safe launch + renderer fallback for the next Play.
     * Token-free by construction (ids, renderer, stage and a sanitized reason).
     */
    private fun recordLaunchFailureMarker(config: PendingLaunchConfig, reason: String) {
        if (launchFailureRecorded) return
        if (config.instanceId.isBlank() || config.rendererId.isBlank() || config.libJliPath.isBlank()) return
        val cleanReason = reason.replace(Regex("[\r\n]+"), " ").take(300)
        val cleanStage = launchStage.replace(Regex("[\r\n]+"), " ").take(240)
        val written = runCatching {
            val target = File(filesDir, "pending_launch_failure.txt")
            target.writeText(buildString {
                appendLine("TimestampMs: ${System.currentTimeMillis()}")
                appendLine("InstanceId: ${config.instanceId}")
                appendLine("Instance: ${config.instanceName.take(100)}")
                appendLine("Renderer: ${config.rendererId}")
                appendLine("Stage: $cleanStage")
                appendLine("FirstFrameRendered: $firstFrameEverRendered")
                appendLine("Reason: $cleanReason")
            })
            target.isFile && target.length() > 0L
        }.getOrDefault(false)
        if (written) launchFailureRecorded = true
    }

    private fun writeCrashReport(config: PendingLaunchConfig, header: String, body: String) {
        // A pre-frame death must arm the rescue retry even if everything below
        // fails, and even though this report clears the launch checkpoint.
        if (!firstFrameEverRendered) recordLaunchFailureMarker(config, header)
        runCatching {
            val crashDir = File(filesDir, "crashes").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            val outFile = File(crashDir, "crash_$stamp.txt")
            val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Build.SOC_MODEL
            } else {
                Build.HARDWARE
            }
            val hsErrText = runCatching {
                File(config.workingDir)
                    .listFiles { f ->
                        f.isFile && (f.name.startsWith("hs_err_pid") ||
                            (f.name.startsWith("hs_err") && f.name.endsWith(".log")))
                    }
                    ?.maxByOrNull { it.lastModified() }
                    ?.let { runCatching { it.readText() }.getOrDefault("") }
                    .orEmpty()
            }.getOrDefault("")
            val content = buildString {
                appendLine("=== $header ===")
                appendLine("TimestampMs: $stamp")
                appendLine("Instance: ${config.instanceName} (${config.instanceId.ifBlank { "preview" }})")
                appendLine("Minecraft: ${config.minecraftVersion.ifBlank { "unknown" }} | Java ${config.javaMajor}")
                appendLine("Renderer: ${config.rendererId} | ABI: ${AbiUtils.activeProcessAbi()}")
                // Identity header (field ask 2026-12-30): a pasted hs_err alone
                // carries CPU part numbers but not the phone, Android release
                // or Kryon build — every report now opens with all three so a
                // single copy-paste is enough to fix from.
                appendLine("Kryon: ${KryonVersion.VERSION_NAME} (${KryonVersion.VERSION_CODE})")
                appendLine(
                    "Device: ${Build.MANUFACTURER} ${Build.MODEL} | " +
                        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | " +
                        "SoC: $socModel (${Build.HARDWARE})"
                )
                appendLine("Launch stage: $launchStage")
                val sdlReport = if (com.kryon.launcher.core.runtime.NativeCrashDiagnostics.shouldIncludeSdl(
                        config.minecraftVersion,
                        config.javaMajor,
                        header + "\n" + body + "\n" + hsErrText
                    )
                ) {
                    com.kryon.launcher.core.runtime.NativeCrashDiagnostics.sdlLibraryReport(
                        libraryPath = sdlLibraryPath,
                        launchArgs = config.launchArgs,
                        nativeEngineDir = resolvedEngineDir.ifBlank { config.nativeEngineDir },
                        rendererId = config.rendererId,
                        mainReadyStatus = sdlMainReadyStatus,
                        pageSize = runCatching {
                            android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE).toInt()
                        }.getOrNull()
                    )
                } else {
                    ""
                }
                if (sdlReport.isNotBlank()) {
                    appendLine()
                    appendLine(sdlReport)
                } else {
                    val engineReport = com.kryon.launcher.core.runtime.NativeCrashDiagnostics.nativeEngineLibraryReport(
                        reportText = header + "\n" + body + "\n" + hsErrText,
                        nativeEngineDir = resolvedEngineDir.ifBlank { config.nativeEngineDir },
                        rendererId = config.rendererId,
                        pageSize = runCatching {
                            android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE).toInt()
                        }.getOrNull()
                    )
                    if (engineReport.isNotBlank()) {
                        appendLine()
                        appendLine(engineReport)
                    }
                }
                // Heap + live RAM at crash time: "-Xmx too large for this device's free
                // memory" and OOM-at-boot become visible directly in the report instead of
                // requiring a logcat session.
                config.launchArgs
                    .filter { it.startsWith("-Xmx") || it.startsWith("-Xms") || it.startsWith("-Xss") }
                    .forEach { appendLine("JVM memory arg: $it") }
                runCatching {
                    val mem = android.app.ActivityManager.MemoryInfo()
                    (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(mem)
                    appendLine(
                        "Device RAM: total=${mem.totalMem / (1024 * 1024)} MB, " +
                            "avail=${mem.availMem / (1024 * 1024)} MB, " +
                            "lowMemory=${mem.lowMemory}, threshold=${mem.threshold / (1024 * 1024)} MB"
                    )
                }
                // Android 15+ ships 16 KB-page kernels. A JRE whose libjvm.so is
                // 4 KB-aligned cannot be mapped there; the process dies inside the
                // first dlopen, so there is no surface, no Java frame and no log
                // line — an exit of -1 while the stage still reads JLI_Launch.
                // Recording the numbers turns that class of crash from a guess
                // into a fact.
                runCatching {
                    val pageSize = android.system.Os
                        .sysconf(android.system.OsConstants._SC_PAGESIZE)
                        .toInt()
                    val libDir = config.jreRoot.takeIf { it.isNotBlank() }?.let { File(it, "lib") }
                    val libs = listOf(
                        File(libDir, "libjli.so"),
                        File(libDir, "server/libjvm.so"),
                        File(libDir, "libjava.so")
                    ).filter { it.isFile }
                    appendLine()
                    appendLine("=== Native page alignment ===")
                    appendLine("Device page size: $pageSize B (${pageSize / 1024} KB)")
                    if (libs.isEmpty()) {
                        appendLine("JRE native libraries: none found under ${libDir?.path ?: "(no jreRoot)"}")
                    } else {
                        val results = libs.map { com.kryon.launcher.core.runtime.NativePageAlignment.inspect(it) }
                        results.forEach { appendLine(it.describe(pageSize)) }
                        val misaligned = results.filter {
                            it.isElf && !it.isCompatibleWith(pageSize)
                        }
                        if (misaligned.isNotEmpty()) {
                            appendLine(
                                "Verdict: ${misaligned.joinToString { it.file }} is aligned to " +
                                    "${misaligned.first().minLoadAlign} B and cannot be mapped on a " +
                                    "$pageSize B-page device — the JVM dies before any Java code runs. " +
                                    "This runtime pack was not built for this device."
                            )
                        } else {
                            appendLine("Verdict: JRE native libraries are compatible with this page size.")
                        }
                    }
                }
                // The JVM writes hs_err_pid*.log or hs_err.log into the working dir on fatal errors;
                // surface its tail (redacted below) so the report is self-contained.
                // Excerpt, not tail: the diagnostic sections (fault, command line,
                // native frames) sit near the HEAD of hs_err; the tail is meminfo.
                val hsErrExcerpt = CrashCauseClassifier.fatalLogExcerpt(hsErrText)
                if (hsErrExcerpt.isNotBlank()) {
                    appendLine()
                    appendLine("=== JVM fatal-error log (excerpt: fault + frames, newest hs_err*) ===")
                    appendLine(hsErrExcerpt)
                }
                // Minecraft's own crash report has the exception; the exit dump
                // above has only the stage. Attach the head of the newest one
                // (10-minute freshness window so an old report never gets blamed
                // on this launch) plus a plain-language cause line.
                runCatching {
                    val reportDir = File(config.workingDir, "crash-reports")
                    val newest = reportDir
                        .listFiles { f -> f.isFile && f.name.startsWith("crash-") && f.name.endsWith(".txt") }
                        ?.maxByOrNull { it.lastModified() }
                    if (newest != null &&
                        System.currentTimeMillis() - newest.lastModified() < 10 * 60_000L
                    ) {
                        val text = runCatching { newest.readText() }.getOrDefault("")
                        if (text.isNotBlank()) {
                            appendLine()
                            appendLine("=== Why: ${com.kryon.launcher.core.runtime.CrashCauseClassifier.summarise(text)} ===")
                            appendLine("Minecraft crash report: ${newest.name}")
                            appendLine(LaunchArgsBuilder.redactCrashReport(text.take(4000)))
                        }
                    }
                }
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
            // The report also embeds an hs_err excerpt and a Minecraft crash
            // report; redact the complete assembled text, not just [body].
            // Otherwise a session token in the JVM command line can be written
            // to disk before CrashLogScrubber gets another chance to run.
            outFile.writeText(LaunchArgsBuilder.redactCrashReport(content))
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
        flushSessionPerformance()
        // Any exit that never produced a frame (watchdog, back button, boot
        // overlay) leaves the durable marker behind: clearing the checkpoint
        // below must not be the only trace of the failed launch.
        if (!firstFrameEverRendered && jvmStarted) {
            recordLaunchFailureMarker(config, "Game exited before the first frame at stage '$launchStage'")
        }
        clearLaunchCheckpoint()
        releaseAllInputsAction?.invoke()
        ZLNativeInvoker.sExitListener = null
        ZLNativeInvoker.sClipboardHandler = null
        ZLNativeInvoker.sLinkHandler = null
        clearSdlHost()
        if (hostBridgeLoaded) {
            CallbackBridge.setGraphicOutputListener(null)
        }
        if (relaunchOnExit) {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(intent)
            finishAndRemoveTask()
        } else {
            finish()
        }
        if (jvmStarted || jvmStartedProcessWide) {
            // Ask the in-process JVM to shut down gracefully first: shutdown hooks flush
            // logs and give Minecraft/mods a chance to save. Hard-kill only if it hangs.
            //
            // Neither half may block the main thread. The old code slept four seconds on it
            // after finishing the activity: the screen froze on the way out, the sleep sat
            // right on the ANR threshold, and with relaunchOnExit the (already visible)
            // launcher got a frozen game process on top of it for those four seconds.
            Thread {
                runCatching { System.exit(0) }
            }.start()
            Thread {
                try {
                    Thread.sleep(EXIT_HARD_KILL_GRACE_MS)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                // Only reached when System.exit(0) above never returned, i.e. a mod or
                // shutdown hook is wedged: nothing will save, so take the process down.
                runCatching { Process.killProcess(Process.myPid()) }
                exitProcess(0)
            }.start()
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

/**
 * Game surface that also understands a captured hardware pointer.
 *
 * When a mouse is attached Kryon captures the pointer, exactly like a desktop
 * game window: Android then delivers RELATIVE movement (x/y are deltas), which
 * is what GLFW's cursor-delta path needs to turn the mouse into camera look.
 * Without the capture the mouse could only drag an absolute cursor around.
 */
private class KryonGameSurfaceView(context: android.content.Context) : SurfaceView(context) {

    /** Set once the native engine is loaded; until then the JNI calls would throw. */
    @Volatile
    var bridgeReady: Boolean = false

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCapturedPointerEvent(event: android.view.MotionEvent): Boolean {
        if (!bridgeReady) return super.onCapturedPointerEvent(event)
        return when (event.actionMasked) {
            android.view.MotionEvent.ACTION_MOVE -> {
                runCatching { CallbackBridge.sendCursorDelta(event.x, event.y) }
                true
            }
            android.view.MotionEvent.ACTION_BUTTON_PRESS,
            android.view.MotionEvent.ACTION_BUTTON_RELEASE -> {
                val buttons = event.buttonState
                runCatching {
                    CallbackBridge.sendMouseButton(
                        0,
                        (buttons and android.view.MotionEvent.BUTTON_PRIMARY) != 0
                    )
                    CallbackBridge.sendMouseButton(
                        1,
                        (buttons and android.view.MotionEvent.BUTTON_SECONDARY) != 0
                    )
                    CallbackBridge.sendMouseButton(
                        2,
                        (buttons and android.view.MotionEvent.BUTTON_TERTIARY) != 0
                    )
                }
                true
            }
            else -> super.onCapturedPointerEvent(event)
        }
    }
}
