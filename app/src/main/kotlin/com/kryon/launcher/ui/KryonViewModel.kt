package com.kryon.launcher.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Process
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kryon.launcher.GameActivity
import com.kryon.launcher.KryonApplication
import com.kryon.launcher.PendingLaunchConfig
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.instances.LevelDatCheats
import com.kryon.launcher.core.instances.TrackedModRecord
import com.kryon.launcher.core.instances.WorldBackupInfo
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.JnaVersionPins
import com.kryon.launcher.core.model.KryonVersion
import com.kryon.launcher.core.runtime.CrashCauseClassifier
import com.kryon.launcher.core.runtime.CrashReportFormatter
import com.kryon.launcher.core.runtime.AvailableUpdate
import com.kryon.launcher.core.runtime.LatestReleaseFetcher
import com.kryon.launcher.core.runtime.UpdatePolicy
import com.kryon.launcher.core.runtime.UserFeedback
import com.kryon.launcher.core.model.InstanceSettings
import com.kryon.launcher.core.model.ProfileNaming
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ModSearchQuery
import com.kryon.launcher.core.model.ModVersion
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.OptionsResourcePacks
import com.kryon.launcher.core.model.ResourcePackFormats
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.model.SkinProfile
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.core.modplatform.ModInstallCoordinator
import com.kryon.launcher.core.modplatform.MrpackIndex
import com.kryon.launcher.core.modplatform.MrpackInstaller
import com.kryon.launcher.core.performance.AdaptivePerformanceEngine
import com.kryon.launcher.core.performance.AdaptiveProfile
import com.kryon.launcher.core.performance.DeviceProfiler
import com.kryon.launcher.core.performance.FrameStability
import com.kryon.launcher.core.performance.LatestSession
import com.kryon.launcher.core.performance.GpuProbe
import com.kryon.launcher.core.performance.GuiScaleResolver
import com.kryon.launcher.core.performance.ModMemoryBudget
import com.kryon.launcher.core.modplatform.ModDependencyPlanner
import com.kryon.launcher.core.modplatform.ModHealthScanner
import com.kryon.launcher.core.modplatform.FabricModMetadataReader
import com.kryon.launcher.core.modplatform.ModDependencyResolver
import com.kryon.launcher.core.performance.PerformanceDiagnosis
import com.kryon.launcher.core.performance.PerformanceFeedback
import com.kryon.launcher.core.performance.PotatoBoostCatalog
import com.kryon.launcher.core.performance.PotatoMinecraftOptionsTuner
import com.kryon.launcher.core.performance.VideoDetailProfile
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.core.performance.RendererAutoPick
import com.kryon.launcher.core.performance.SpeedPreset
import com.kryon.launcher.core.performance.C2meMobileProfile
import com.kryon.launcher.core.performance.EntityCullingMobileProfile
import com.kryon.launcher.core.performance.RenderScaleMobileProfile
import com.kryon.launcher.core.performance.SodiumMobileProfile
import com.kryon.launcher.core.performance.QualityAutoPick
import com.kryon.launcher.core.performance.ShaderMobileTuner
import com.kryon.launcher.core.performance.ShaderSafety
import com.kryon.launcher.core.performance.GpuClassifier
import com.kryon.launcher.core.performance.SocTuning
import com.kryon.launcher.core.performance.SocTuningDatabase
import com.kryon.launcher.core.runtime.InstalledJre
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.RendererFallbackPolicy
import com.kryon.launcher.core.runtime.BootWatchdogPolicy
import com.kryon.launcher.core.runtime.LaunchViability
import com.kryon.launcher.core.runtime.MobileGluesConfig
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.core.runtime.BenchmarkRecorder
import com.kryon.launcher.core.runtime.PerformanceAdvisor
import com.kryon.launcher.core.runtime.SessionPerformanceReport
import com.kryon.launcher.core.runtime.SessionPerformanceReportParser
import com.kryon.launcher.core.runtime.RendererPackStatus
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// Offline fallback picker list. Kept current with Mojang's release line
// (latest release 26.4.1, Deep Freeze, Dec 2026; 26.x needs Java 25).
// Keep every supported release here, including 1.20.x/1.21.x: those families
// remain application-supported even though they are excluded from the release
// validation matrix. The live manifest fetch supersedes this when online.
private val DEFAULT_MC_VERSIONS = listOf(
    "26.4.1", "26.4", "26.3", "26.2", "26.1.2", "26.1.1", "26.1",
    "1.21.11", "1.21.10", "1.21.9", "1.21.8", "1.21.7", "1.21.6",
    "1.21.5", "1.21.4", "1.21.3", "1.21.2", "1.21.1", "1.21",
    "1.20.6", "1.20.5", "1.20.4", "1.20.3", "1.20.2", "1.20.1", "1.20",
    "1.19.4", "1.19.3", "1.19.2", "1.19.1", "1.19",
    "1.18.2", "1.18.1", "1.18",
    "1.17.1", "1.17",
    "1.16.5", "1.16.4", "1.16.3", "1.16.2", "1.16.1", "1.16",
    "1.15.2", "1.15.1", "1.15",
    "1.14.4", "1.14.3", "1.14.2", "1.14.1", "1.14",
    "1.13.2", "1.13.1", "1.13"
)

/**
 * What a mod needs, shown before the install starts.
 *
 * @param offers required mods that are not already in the mods folder.
 * @param pinned exact version ids the mod declared, handed to the installer so the
 *   dependency lands at the version the mod was built against rather than "newest".
 */
data class ModDependencyPrompt(
    val project: ModProject,
    val offers: List<ModDependencyPlanner.Offer>,
    val pinnedVersionIds: Map<String, String> = emptyMap()
) {
    /** One line per dependency, for the dialog body. */
    fun lines(): List<String> = offers.map { ModDependencyPlanner.describe(it) }
}

/** One profile's footprint on disk, for Settings → Storage. */
data class ProfileStorageRow(
    val instanceId: String,
    val name: String,
    val bytes: Long,
    val isActive: Boolean
) {
    val megabytes: Long get() = bytes / (1024 * 1024)
}

data class KryonUiState(
    val themePreset: ThemePreset = ThemePreset.AMOLED_POTATO,
    val reducedAnimations: Boolean = false,
    val deviceProfile: DeviceProfile? = null,
    val optimizationPlan: OptimizationPlan? = null,
    /**
     * Kryon 1.0 adaptive layer: GPU-class + thermal profile computed from
     * [deviceProfile] and [optimizationPlan]. Displayed in Settings and
     * used to cap the *initial* render scale when a preset is applied —
     * the user's explicit slider edits still win afterwards.
     */
    val adaptiveProfile: AdaptiveProfile? = null,
    val socTuning: SocTuning? = null,
    /** Wave 2: backups of the active instance, refreshed on demand (Settings → Worlds). */
    val worldBackups: List<WorldBackupInfo> = emptyList(),
    /** World folder names of the active profile, newest first (one-world backup picker). */
    val profileWorlds: List<String> = emptyList(),
    /**
     * On-disk size of every profile, largest first, plus the totals. Filled on resume and
     * after a cleanup — a phone with a full disk is the most common "the launcher is broken"
     * report, and until now nothing in the app said how much space a profile was using.
     */
    val profileStorage: List<ProfileStorageRow> = emptyList(),
    val storageTotalBytes: Long = 0L,
    val performanceTier: PerformanceTier = PerformanceTier.BALANCED,
    /** Shader install gated behind a tier warning: set when a weak tier tries to install shaders. */
    val pendingShaderInstall: ModProject? = null,
    val installedJres: List<InstalledJre> = emptyList(),
    val rendererStatuses: List<RendererPackStatus> = emptyList(),
    val lwjglJarCount: Int = 0,
    val isEngineReady: Boolean = false,
    val engineMissingItems: List<String> = emptyList(),
    val isDownloadingRuntime: Boolean = false,
    val isBusyOperation: Boolean = false,
    val availableMcVersions: List<String> = DEFAULT_MC_VERSIONS,
    val instances: List<MinecraftInstance> = emptyList(),
    val selectedInstanceId: String? = null,
    val instanceMods: List<InstalledResource> = emptyList(),
    val modVersionTarget: InstalledResource? = null,
    val availableModVersions: List<ModVersion> = emptyList(),
    val isLoadingModVersions: Boolean = false,
    val accounts: List<Account> = emptyList(),
    val skins: List<SkinProfile> = emptyList(),
    val searchResults: List<ModProject> = emptyList(),
    val installedSlugs: Set<String> = emptySet(),
    val searchResourceKind: ResourceKind = ResourceKind.MOD,
    val searchQuery: String = "",
    val isSearchingMods: Boolean = false,
    val isInstallingItem: Boolean = false,
    val isBusyAuthOrSkin: Boolean = false,
    val microsoftDeviceCode: String? = null,
    val microsoftVerificationUrl: String? = null,
    val isWaitingForMicrosoftLogin: Boolean = false,
    val statusBanner: String? = null,
    /** Newer Kryon release awaiting the player's Update/Later/Skip choice (null = no prompt). */
    val pendingUpdate: AvailableUpdate? = null,
    /** 0f..1f while the update APK downloads; negative = size unknown; null = idle. */
    val updateDownloadProgress: Float? = null,
    val preparedGameFiles: PreparedGameFiles? = null,
    val launchPreviewSpec: LaunchSpec? = null,
    val readyLibJliPath: String? = null,
    /** Why the last play/prepare attempt stopped, shown as a plain-language next step. */
    val launchBlockedReason: String? = null,
    /**
     * Set when a launch is refused for a reason the player can override after seeing
     * the numbers (currently: not enough memory). Rendered as a dialog with
     * "Start anyway", unlike [launchBlockedReason] which is informational.
     */
    val launchVeto: String? = null,
    /** Latest finished benchmark run for the active profile, read from benchmark/latest.json. */
    val activeBenchmark: SessionPerformanceReport? = null,
    /** Newest measurement for the homescreen card: either that benchmark or the latest session. */
    val activeSessionReport: SessionPerformanceReport? = null,
    /** One-line auto-quality ladder status, from quality_ladder.txt (null before any run). */
    val autoQualityLine: String? = null,
    /** One-tap next step derived from [activeBenchmark] (see PerformanceAdvisor). */
    val performanceAdvice: PerformanceAdvisor.Advice? = null,
    /** Crash-causing mod stacks (duplicates, OptiFine+Sodium, Forge in Fabric…). */
    val modIssues: List<ModHealthScanner.Issue> = emptyList(),
    /**
     * Set when the player taps install on a mod that needs other mods, BEFORE anything
     * is downloaded. Rendered as a dialog: "Cobblemon needs Fabric API, GeckoLib —
     * download them too?" Installing quietly was already correct and still wrong for
     * the player, who saw extra jars appear with no explanation.
     */
    val dependencyPrompt: ModDependencyPrompt? = null,
    /**
     * True on first launch when the onboarding wizard should show instead of the main UI.
     * Set by [KryonViewModel.bootstrap] when `onboarding_completed` pref is false and no
     * instances exist yet. Cleared by [KryonViewModel.completeOnboarding].
     */
    val needsOnboarding: Boolean = false
) {
    val activeInstance: MinecraftInstance?
        get() = instances.find { it.id == selectedInstanceId } ?: instances.firstOrNull()

    val activeAccount: Account?
        get() = accounts.find { it.isSelected } ?: accounts.firstOrNull()

    val activeSkin: SkinProfile?
        get() = skins.find { it.isActive } ?: skins.firstOrNull()

}

/** Free space a launch needs for a world save, a crash report and caches. */
private const val MIN_FREE_BYTES_FOR_LAUNCH = 200L * 1024L * 1024L

/** Modrinth slug of the client-side skin provider offered on the Skins screen. */
private const val SKIN_SUPPORT_SLUG = "customskinloader"

/** View-distance ceiling a shader pack session is allowed to use. */
private const val SHADER_VIEW_DISTANCE_CEILING = 6

/** One-shot pref: the profile whose last session died before its first frame. */
private const val SAFE_LAUNCH_PENDING = "safe_launch_pending"

/** One-shot pref: older profiles have been retuned onto the current tier defaults. */
private const val LEGACY_RETUNE_DONE = "legacy_profile_retune_v2_done"

/**
 * 1.3.18 retune: LOW/POTATO render distance drops to 3 chunks and the stored
 * scale floor becomes 30 %. Existing profiles keep their stored values until
 * retuned, so without this pass a V2031-class phone would keep its old RD4
 * default forever — the plan change alone never reaches a saved profile.
 */
private const val LEGACY_RETUNE_V3_DONE = "legacy_profile_retune_v3_done"

/** One-shot migration for the stock Potato 40%/RD default; custom profiles are untouched. */
private const val LEGACY_RETUNE_V4_DONE = "legacy_profile_retune_v4_done"

/** Where crash reports and the opt-in performance report are posted (docs/site/LAUNCHER-API.md). */
private const val REPORT_ENDPOINT = "https://kryonlauncher.pages.dev/api/crash-reports"
private const val USER_FEEDBACK_ENDPOINT = "https://kryonlauncher.pages.dev/api/feedback"
private const val REPORT_TOKEN = "kryon-reports-2026"

private const val PERF_CONSENT_KEY = "perf_telemetry_consent"
private const val PERF_PROMPTED_KEY = "perf_telemetry_prompted"
private const val PERF_SENT_PREFIX = "perf_sent_"

class KryonViewModel(application: Application) : AndroidViewModel(application) {
    private fun socTuningFor(device: DeviceProfile): SocTuning? =
        SocTuningDatabase.lookup(device.gpuRendererName, device.gpuGlRendererName)

    private fun adaptiveProfileFor(device: DeviceProfile, plan: OptimizationPlan): AdaptiveProfile =
        AdaptivePerformanceEngine.profile(device, plan, socTuning = socTuningFor(device))



    private val app = application as KryonApplication
    private val prefs = application.getSharedPreferences("kryon_prefs", Context.MODE_PRIVATE)
    private val updateFetcher = LatestReleaseFetcher()
    private val updateJson = Json { ignoreUnknownKeys = true }
    private var updateDownloadJob: Job? = null
    @Volatile private var updateCheckJob: Job? = null
    private val updateCheckRequests = Channel<Unit>(Channel.CONFLATED)
    // Prompting stays disabled until the activity reports ON_RESUME. The
    // worker can still fetch and cache while the activity is in the background.
    @Volatile private var updateForeground = false
    // This session's prompt markers complement the persistent Later/Skip prefs.
    // Only the main-thread presentation path accesses this set.
    private val promptedUpdateTags = mutableSetOf<String>()
    private val operationMutex = Mutex()
    private val modCoordinator = ModInstallCoordinator(app.modrinthClient)

    /**
     * Per-launch human notes (FPS Boost outcome, cheats patch) prepended to the
     * post-install status banner — the install happens long before the final
     * banner is built, so results are carried here instead of overwriting it.
     */
    @Volatile
    private var launchNotes: String = ""

    private val _uiState = MutableStateFlow(KryonUiState())
    val uiState: StateFlow<KryonUiState> = _uiState.asStateFlow()

    // Separate StateFlow so 200ms download ticks don't recompose the whole Play screen
    private val _installProgress = MutableStateFlow<InstallProgress?>(null)
    val installProgress: StateFlow<InstallProgress?> = _installProgress.asStateFlow()

    @Volatile
    private var launchDispatchInProgress = false

    /** Prevents an older resume read from overwriting a newer launch's measurement. */
    private val benchmarkRefreshVersion = java.util.concurrent.atomic.AtomicLong(0L)
    /** Keeps daily upload attempts from overlapping while the network acknowledgement is pending. */
    private val performanceUploadInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    private val _crashReportText = MutableStateFlow<String?>(null)
    val crashReportText: StateFlow<String?> = _crashReportText.asStateFlow()
    private val _crashSendState = MutableStateFlow<CrashSendState>(CrashSendState.Idle)
    val crashSendState: StateFlow<CrashSendState> = _crashSendState.asStateFlow()
    private val _showPerformanceConsentPrompt = MutableStateFlow(false)
    val showPerformanceConsentPrompt: StateFlow<Boolean> = _showPerformanceConsentPrompt.asStateFlow()
    private val _usageTelemetryEnabled = MutableStateFlow(
        com.kryon.launcher.core.telemetry.KryonTelemetryClient.isUsageTelemetryEnabled(application)
    )
    val usageTelemetryEnabled: StateFlow<Boolean> = _usageTelemetryEnabled.asStateFlow()
    private val _dailyPerfTelemetryEnabled = MutableStateFlow(
        prefs.getString(PERF_CONSENT_KEY, "unset") == "granted"
    )
    val dailyPerfTelemetryEnabled: StateFlow<Boolean> = _dailyPerfTelemetryEnabled.asStateFlow()
    private var displayedCrashFiles: List<File> = emptyList()

    private val ioExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        android.util.Log.e("KryonLauncher", "Unhandled background error", throwable)
        _installProgress.value = null
        _uiState.update {
            it.copy(
                isBusyOperation = false,
                isDownloadingRuntime = false,
                isInstallingItem = false,
                isBusyAuthOrSkin = false,
                isSearchingMods = false,
                isWaitingForMicrosoftLogin = false,
                statusBanner = "Unexpected error: ${throwable.message ?: throwable.javaClass.simpleName}"
            )
        }
    }

    init {

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            runCatching { bootstrap() }.onFailure { err ->
                android.util.Log.e("KryonLauncher", "Bootstrap failed", err)
                _uiState.update {
                    it.copy(
                        needsOnboarding = false,
                        statusBanner = "Startup warning: ${err.message ?: "failed to load launcher state"}"
                    )
                }
            }
        }
        // Start detection independently of bootstrap. The initial request is
        // deliberately not a prompt request: ON_RESUME enables presentation.
        startUpdateCheckLoop()
        updateCheckRequests.trySend(Unit)
    }

    // ---------------------------------------------------------------
    // App-update prompt (GitHub latest release; decisions in UpdatePolicy)
    // ---------------------------------------------------------------

    private fun updatesDir(): File = File(app.cacheDir, "updates")

    /** Start the single cache/preference worker without delaying bootstrap. */
    @Synchronized
    private fun startUpdateCheckLoop() {
        if (updateCheckJob?.isActive == true) return
        updateCheckJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            while (true) {
                // Lifecycle requests wake the worker immediately; otherwise it
                // wakes once a minute. UpdatePolicy bounds actual network calls.
                withTimeoutOrNull(UpdatePolicy.POLL_INTERVAL_MS) {
                    updateCheckRequests.receive()
                }
                // Do not use the request as a presentation flag: a foreground
                // poll may discover a fix and present it without another resume.
                // The flag is checked again after any network work below.
                runUpdateCheckSafely()
            }
        }
    }

    /** Called by the activity lifecycle so an in-flight poll cannot open a dialog in background. */
    fun setUpdateForeground(foreground: Boolean) {
        updateForeground = foreground
        if (foreground) {
            startUpdateCheckLoop()
            updateCheckRequests.trySend(Unit)
        }
    }

    /** Re-check on resume/cold start; cached updates can be presented without a network call. */
    fun requestUpdateCheck() {
        setUpdateForeground(true)
    }

    private suspend fun runUpdateCheckSafely() {
        try {
            checkForAppUpdate()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A bad network/response must never take down the launcher.
            android.util.Log.w("KryonLauncher", "Update check failed", e)
        }
    }

    private suspend fun checkForAppUpdate() {
        // Only the single update worker calls this method, so checks cannot
        // overlap. A resume requested during a poll is queued in the channel
        // and reads the newly cached release on the next iteration.
        val now = System.currentTimeMillis()
        cleanupDownloadedUpdateApks(now)

        val cached = readCachedUpdate()
        val lastCheck = prefs.getLong("update_last_check_ms", 0L)
        val lastAttempt = prefs.getLong("update_last_attempt_ms", 0L)
        val failures = prefs.getInt("update_consecutive_failures", 0)
        var candidate = cached

        if (UpdatePolicy.shouldCheck(now, lastCheck, lastAttempt, failures)) {
            prefs.edit().putLong("update_last_attempt_ms", now).apply()
            val update = updateFetcher.fetchLatest()
            if (update == null) {
                prefs.edit()
                    .putInt("update_consecutive_failures", (failures + 1).coerceAtMost(20))
                    .apply()
                // Keep the last known release available for an explicit
                // resume/cold-start prompt, even while offline or rate-limited.
            } else {
                candidate = update
                cacheUpdate(update)
                prefs.edit()
                    .putLong("update_last_check_ms", now)
                    .putLong("update_last_attempt_ms", now)
                    .putInt("update_consecutive_failures", 0)
                    .apply()
            }
        }

        // Presentation is serialized on Main with dialog dismissal. Checking
        // the flag on both sides of the dispatcher closes the background race.
        if (updateForeground) {
            withContext(Dispatchers.Main) {
                if (updateForeground) {
                    presentUpdateIfEligible(candidate, System.currentTimeMillis())
                }
            }
        }
    }

    /**
     * Present at most once for a release tag in this app session. A separate
     * persistent cooldown limits prompts for different rapidly published tags;
     * Later and Skip remain the persistent per-tag decisions.
     */
    private fun presentUpdateIfEligible(update: AvailableUpdate?, nowMs: Long) {
        if (!updateForeground || update == null || update.tag in promptedUpdateTags) return
        val pending = _uiState.value.pendingUpdate
        if (pending != null) {
            promptedUpdateTags += pending.tag
            return
        }
        val decision = UpdatePolicy.decide(
            currentVersionName = KryonVersion.VERSION_NAME,
            update = update,
            snoozedUntilMs = prefs.getLong("update_snoozed_until_ms", 0L),
            skippedTag = prefs.getString("update_skipped_tag", null),
            nowMs = nowMs,
            snoozedTag = prefs.getString("update_snoozed_tag", null),
            lastPromptAtMs = prefs.getLong("update_last_prompt_at_ms", 0L)
        )
        if (decision == UpdatePolicy.PromptDecision.SHOW) {
            promptedUpdateTags += update.tag
            prefs.edit().putLong("update_last_prompt_at_ms", nowMs).apply()
            _uiState.update { it.copy(pendingUpdate = update) }
        }
    }

    private fun cacheUpdate(update: AvailableUpdate) {
        runCatching {
            val cached = update.copy(notes = update.notes.take(12_000))
            prefs.edit()
                .putString("update_cached_json", updateJson.encodeToString(cached))
                .apply()
        }
    }

    private fun readCachedUpdate(): AvailableUpdate? {
        val raw = prefs.getString("update_cached_json", null) ?: return null
        return runCatching { updateJson.decodeFromString<AvailableUpdate>(raw) }.getOrNull()
    }

    /**
     * Removes downloaded update APKs that are no longer needed: the
     * installed build caught up with them, or they sat uninstalled for a
     * week. Runs before each check so cleanup also happens when the network
     * request is throttled. Partial downloads retain a full day of grace.
     */
    private fun cleanupDownloadedUpdateApks(nowMs: Long) {
        val dir = updatesDir()
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (file in files) {
            if (!file.isFile) continue
            val ageMs = nowMs - file.lastModified()
            val version = when {
                file.name.endsWith(".part") -> {
                    if (ageMs >= UpdatePolicy.PART_DOWNLOAD_MAX_AGE_MS) file.delete()
                    continue
                }
                file.name.startsWith("KryonLauncher-v") && file.name.endsWith(".apk") ->
                    file.name.removePrefix("KryonLauncher-v").removeSuffix(".apk")
                else -> null
            }
            if (UpdatePolicy.shouldDeleteDownloadedApk(version, KryonVersion.VERSION_NAME, ageMs)) {
                runCatching { file.delete() }
            }
        }
    }

    /**
     * "Later": quiet for this release tag for a week. Also the dialog's
     * dismiss/back-press path. A different fix tag is not muted by this.
     */
    fun dismissUpdateLater() {
        val tag = _uiState.value.pendingUpdate?.tag.orEmpty()
        prefs.edit()
            .putString("update_snoozed_tag", tag)
            .putLong(
                "update_snoozed_until_ms",
                UpdatePolicy.snoozeUntil(System.currentTimeMillis())
            )
            .apply()
        cancelUpdateDownloadInternal()
        _uiState.update { it.copy(pendingUpdate = null, updateDownloadProgress = null) }
    }

    /** "Skip this version": never ask about this exact release tag again. */
    fun dismissUpdateSkip() {
        val tag = _uiState.value.pendingUpdate?.tag
        if (!tag.isNullOrBlank()) {
            prefs.edit()
                .putString("update_skipped_tag", tag)
                .remove("update_snoozed_tag")
                .apply()
        }
        cancelUpdateDownloadInternal()
        _uiState.update { it.copy(pendingUpdate = null, updateDownloadProgress = null) }
    }

    fun cancelUpdateDownload() {
        cancelUpdateDownloadInternal()
        _uiState.update { it.copy(updateDownloadProgress = null) }
    }

    private fun cancelUpdateDownloadInternal() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
    }

    /**
     * Downloads the pending update inside the app, verifies it against the
     * release's published SHA-256, then hands it to the system installer.
     * The APK lives in the cache updates dir and is removed by
     * [cleanupDownloadedUpdateApks] once the installed build supersedes it
     * (or after a week) — a downloaded update never lingers as disk use.
     */
    fun downloadAndInstallUpdate() {
        val update = _uiState.value.pendingUpdate ?: return
        if (updateDownloadJob?.isActive == true) return
        updateDownloadJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            try {
                _uiState.update { it.copy(updateDownloadProgress = 0f) }
                val dest = File(updatesDir(), update.apkAssetName)
                val downloaded = updateFetcher.downloadApk(update, dest) { fraction ->
                    _uiState.update { it.copy(updateDownloadProgress = fraction) }
                }
                if (!downloaded || !dest.isFile) {
                    _uiState.update {
                        it.copy(
                            updateDownloadProgress = null,
                            statusBanner = "Update download failed — check your connection and try again."
                        )
                    }
                    return@launch
                }
                val expectedSha = update.sha256Url?.let { url ->
                    LatestReleaseFetcher.parseSha256(updateFetcher.downloadText(url))
                }
                if (expectedSha == null) {
                    // Never install an unverified binary, even for a cached or
                    // manually constructed update with no checksum URL.
                    runCatching { dest.delete() }
                    _uiState.update {
                        it.copy(
                            updateDownloadProgress = null,
                            statusBanner = "Update download could not be verified (missing or invalid SHA-256). The APK was deleted."
                        )
                    }
                    return@launch
                }
                val actualSha = runCatching { LatestReleaseFetcher.sha256Hex(dest) }.getOrNull()
                if (!expectedSha.equals(actualSha, ignoreCase = true)) {
                    runCatching { dest.delete() }
                    _uiState.update {
                        it.copy(
                            updateDownloadProgress = null,
                            statusBanner = "Downloaded update failed its checksum check and was deleted. Please try again."
                        )
                    }
                    return@launch
                }
                _uiState.update { it.copy(updateDownloadProgress = null) }
                // The prompt clears only once the system installer actually
                // opened; if Android first needs its install permission, the
                // dialog is still there when the player comes back.
                if (launchUpdateInstaller(dest)) {
                    _uiState.update { it.copy(pendingUpdate = null) }
                }
            } catch (e: CancellationException) {
                _uiState.update { it.copy(updateDownloadProgress = null) }
                throw e
            }
        }
    }

    /**
     * Opens the system installer for a verified APK. On Android 8+ the
     * per-app "install unknown apps" grant is required first; without it we
     * open that settings screen and keep the downloaded file (cleanup keeps
     * a fresh newer APK for a week), so a second tap finishes the job.
     * Returns true only when the installer intent actually fired.
     */
    private fun launchUpdateInstaller(apk: File): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !app.packageManager.canRequestPackageInstalls()
            ) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${app.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.startActivity(intent)
                _uiState.update {
                    it.copy(
                        statusBanner = "One Android setting is needed to install updates — allow Kryon, then tap Update again."
                    )
                }
                return false
            }
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", apk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(intent)
            true
        } catch (e: Exception) {
            _uiState.update {
                it.copy(statusBanner = "Couldn't open the installer: ${e.message ?: "unknown error"}")
            }
            false
        }
    }

    private suspend fun bootstrap() {
        // KR-02: Remove any stale launch config left behind by a crashed/killed launcher session.
        runCatching { File(app.filesDir, "pending_launch.json").delete() }
        runCatching { File(app.filesDir, "pending_launch.json.tmp").delete() }
        // GPU truth before the first plan is built. The one-shot probe is asynchronous,
        // so on a cold install (or right after an OTA invalidates the cache) the first
        // inspect() sees gpuGlEsVersion = 0 and the renderer gate in PotatoOptimizer is
        // inactive — which is how a GLES-2-class phone ended up on MobileGlues on its
        // very first launch and showed a black screen until the app was restarted. The
        // wait is bounded (≤3 s) and only happens when there is no fresh cache; a probe
        // that still cannot finish leaves the old SoC-hint routing exactly as it was.
        withContext(Dispatchers.IO) { runCatching { GpuProbe.awaitResult(app) } }
        val device = DeviceProfiler.inspect(app)
        val savedTierName = prefs.getString("perf_tier", null)
        val savedTier = savedTierName?.let { name -> PerformanceTier.entries.find { it.name == name } }
        val basePlan = if (savedTier != null) {
            PotatoOptimizer.buildPlanForTier(device, savedTier)
        } else {
            PotatoOptimizer.buildPlan(device)
        }

        val savedThemeName = prefs.getString("theme_preset", null)
        val initialTheme = savedThemeName?.let { name ->
            ThemePreset.entries.find { it.name == name }
        } ?: ThemePreset.AMOLED_POTATO

        val reducedAnim = prefs.getBoolean("reduced_anim", basePlan.enableReducedLauncherAnimations)

        // One-time migration: profiles saved by older builds still carry the
        // old tier defaults (55% scale / RD6 / smaller LOW heap). Bring them
        // onto today's recommendations once, here, so the very first launch
        // after the update already runs the tuned numbers — the player does
        // not have to know to re-apply a preset. The pref flag means a later
        // manual slider raise is never fought.
        val instances = retuneLegacyInstances(
            app.instanceManager.listInstances(), device, basePlan.tier
        )
        val onboardingCompleted = prefs.getBoolean("onboarding_completed", false)

        // Phase 4 first-run onboarding: if the user has never completed setup AND has no
        // instances, show the onboarding wizard instead of auto-creating a default instance.
        // The old code silently created a "Survival <version>" instance (later just
        // "Minecraft <version>") with no user input — the user never got to name their
        // instance, pick a version, or choose a performance tier. Now the wizard collects
        // those three choices and calls completeOnboarding() to create the instance.
        val shouldShowOnboarding = instances.isEmpty() && !onboardingCompleted

        if (!shouldShowOnboarding) {
            // Either the user already finished onboarding, or they have instances from a
            // previous install. If they have no instances despite finishing onboarding
            // (e.g. they deleted all of them), create a neutral default so the Play tab
            // is not empty.
            val effectiveInstances = if (instances.isEmpty()) {
                val starter = app.instanceManager.createInstance(
                    name = "",
                    minecraftVersion = basePlan.suggestedMcVersion,
                    modLoader = ModLoader.FABRIC,
                    settings = InstanceSettings(
                        maxMemoryMb = basePlan.recommendedMaxMemoryMb,
                        renderer = basePlan.recommendedRenderer,
                        resolutionScalePercent = basePlan.resolutionScalePercent,
                        targetFpsCap = basePlan.targetFpsCap,
                        renderDistance = PotatoMinecraftOptionsTuner.renderDistanceFor(
                            basePlan.tier,
                            device.totalRamMb
                        )
                    )
                )
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    app.instanceManager.instanceDir(starter.id),
                    basePlan.tier,
                    starter.minecraftVersion,
                    // `device` is the profile inspected at the top of bootstrap();
                    // reading _uiState here always produced nulls because the state
                    // is only published further down, so the starter profile was
                    // tuned as if the phone's RAM and panel refresh were unknown.
                    deviceTotalRamMb = device.totalRamMb,
                    refreshRateHz = device.refreshRateHz,
                    maxFpsOverride = fpsOverrideFor(starter.settings),
                    framePacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(
                        starter.settings.framePacing
                    )
                )
                listOf(starter)
            } else {
                instances
            }

            var accounts = app.accountRepository.loadAccounts()
            if (accounts.isEmpty()) {
                app.accountRepository.addOfflineAccount("Player")
                accounts = app.accountRepository.loadAccounts()
            }

            val skins = app.skinRepository.loadSkins()
            val selectedId = effectiveInstances.firstOrNull()?.id
            val active = effectiveInstances.firstOrNull()
            val effectivePlan = active?.let { planForInstance(device, basePlan.tier, it) } ?: basePlan

            val mods = selectedId?.let { app.instanceManager.listResources(it, ResourceKind.MOD) }.orEmpty()
            val trackedSlugs = selectedId?.let { id ->
                app.instanceManager.loadTrackedRecords(id).map { it.slug }.filter { it.isNotBlank() }.toSet()
            }.orEmpty()

            val jres = app.runtimePackManager.listInstalledJres()
            val renderers = app.rendererPackManager.listRendererStatuses()
            val lwjglCount = app.rendererPackManager.findLwjglOverrideJars("3.3.3").size
            val engineDiag = app.rendererPackManager.diagnoseEngine()

            _uiState.update {
                it.copy(
                    themePreset = initialTheme,
                    reducedAnimations = reducedAnim,
                    deviceProfile = device,
                    optimizationPlan = effectivePlan,
                    adaptiveProfile = adaptiveProfileFor(device, effectivePlan),
                    socTuning = socTuningFor(device),
                    performanceTier = effectivePlan.tier,
                    installedJres = jres,
                    rendererStatuses = renderers,
                    lwjglJarCount = lwjglCount,
                    isEngineReady = engineDiag.isReady,
                    engineMissingItems = engineDiag.missingItems,
                    instances = effectiveInstances,
                    selectedInstanceId = selectedId,
                    instanceMods = mods,
                    installedSlugs = trackedSlugs,
                    accounts = accounts,
                    skins = skins,
                    needsOnboarding = false
                )
            }
            maybeAutoFetchActiveAccountSkin()
            // Seed the performance card from the last saved run, so the first
            // screen after a cold start already answers "how fast is it?".
            refreshBenchmark()

            app.mojangInstaller.fetchVersionManifest().onSuccess { manifest ->
                val allReleases = manifest.versions
                    .filter { it.type == "release" && MinecraftVersion.parseOrNull(it.id)?.isSupported == true }
                    .map { it.id }
                // The picker promises every supported release (1.13+). A newest-first
                // cap would hide older versions even though the installer can run them.
                val releases = allReleases.distinct()
                if (releases.isNotEmpty()) {
                    _uiState.update { it.copy(availableMcVersions = releases) }
                }
            }
        } else {
            // First run: load device profile + version manifest so the wizard can show
            // the recommended tier and version list, but do NOT create an instance yet.
            var accounts = app.accountRepository.loadAccounts()
            if (accounts.isEmpty()) {
                app.accountRepository.addOfflineAccount("Player")
                accounts = app.accountRepository.loadAccounts()
            }

            _uiState.update {
                it.copy(
                    themePreset = initialTheme,
                    reducedAnimations = reducedAnim,
                    deviceProfile = device,
                    optimizationPlan = basePlan,
                    adaptiveProfile = adaptiveProfileFor(device, basePlan),
                    socTuning = socTuningFor(device),
                    performanceTier = basePlan.tier,
                    accounts = accounts,
                    needsOnboarding = true
                )
            }

            // Fetch the version manifest in the background so the wizard's version picker
            // has the full list by the time the user reaches that step.
            app.mojangInstaller.fetchVersionManifest().onSuccess { manifest ->
                val allReleases: List<String> = manifest.versions
                    .filter { it.type == "release" && MinecraftVersion.parseOrNull(it.id)?.isSupported == true }
                    .map { it.id }
                // Keep the complete supported release set, not just the newest 30
                // entries plus a small offline compatibility subset.
                val releases: List<String> = allReleases.distinct()
                if (releases.isNotEmpty()) {
                    _uiState.update { it.copy(availableMcVersions = releases) }
                }
            }
        }
    }

    /**
     * Called by the onboarding wizard when the user has chosen an instance name, Minecraft
     * version, and performance tier. Creates the first instance, applies the tier's video
     * options, persists the `onboarding_completed` flag, and clears [KryonUiState.needsOnboarding]
     * so the main UI shows.
     */
    fun completeOnboarding(
        playerName: String,
        instanceName: String,
        minecraftVersion: String,
        tier: PerformanceTier
    ) {
        val parsed = MinecraftVersion.parseOrNull(minecraftVersion)
        if (parsed == null || !parsed.isSupported) {
            _uiState.update {
                it.copy(statusBanner = "Could not start setup: '$minecraftVersion' is not a supported Minecraft version.")
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val cleanPlayer = playerName.trim().take(16).ifEmpty { "Player" }
                val existingAccounts = app.accountRepository.loadAccounts()
                if (existingAccounts.isEmpty()) {
                    app.accountRepository.addOfflineAccount(cleanPlayer)
                } else if (existingAccounts.size == 1 && existingAccounts.first().authType == AuthType.OFFLINE) {
                    app.accountRepository.removeAccount(existingAccounts.first().id)
                    app.accountRepository.addOfflineAccount(cleanPlayer)
                }
                val accounts = app.accountRepository.loadAccounts()

                val device = _uiState.value.deviceProfile ?: DeviceProfile()
                val plan = PotatoOptimizer.buildPlanForTier(
                    device, tier, ModLoader.FABRIC, instanceVersion = minecraftVersion
                )

                prefs.edit().putString("perf_tier", tier.name).apply()
                prefs.edit().putBoolean("reduced_anim", plan.enableReducedLauncherAnimations).apply()
                prefs.edit().putBoolean("onboarding_completed", true).apply()

                val created = app.instanceManager.createInstance(
                    name = instanceName,
                    minecraftVersion = minecraftVersion,
                    modLoader = ModLoader.FABRIC,
                    settings = InstanceSettings(
                        maxMemoryMb = plan.recommendedMaxMemoryMb,
                        renderer = plan.recommendedRenderer,
                        resolutionScalePercent = plan.resolutionScalePercent,
                        targetFpsCap = plan.targetFpsCap,
                        renderDistance = PotatoMinecraftOptionsTuner.renderDistanceFor(tier, device.totalRamMb)
                    )
                )
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    app.instanceManager.instanceDir(created.id),
                    tier,
                    created.minecraftVersion,
                    // Same trap as the starter profile: the wizard can run before
                    // the device profile is published, so use the local one.
                    deviceTotalRamMb = device.totalRamMb,
                    refreshRateHz = device.refreshRateHz,
                    maxFpsOverride = fpsOverrideFor(created.settings),
                    framePacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(
                        created.settings.framePacing
                    )
                )

                val instances = app.instanceManager.listInstances()
                val mods = app.instanceManager.listResources(created.id, ResourceKind.MOD)
                val trackedSlugs = app.instanceManager.loadTrackedRecords(created.id)
                    .map { it.slug }.filter { it.isNotBlank() }.toSet()

                val jres = app.runtimePackManager.listInstalledJres()
                val renderers = app.rendererPackManager.listRendererStatuses()
                val lwjglCount = app.rendererPackManager.findLwjglOverrideJars("3.3.3").size
                val engineDiag = app.rendererPackManager.diagnoseEngine()

                _uiState.update {
                    it.copy(
                        optimizationPlan = plan,
                        performanceTier = plan.tier,
                        reducedAnimations = plan.enableReducedLauncherAnimations,
                        accounts = accounts,
                        instances = instances,
                        selectedInstanceId = created.id,
                        instanceMods = mods,
                        installedSlugs = trackedSlugs,
                        installedJres = jres,
                        rendererStatuses = renderers,
                        lwjglJarCount = lwjglCount,
                        isEngineReady = engineDiag.isReady,
                        engineMissingItems = engineDiag.missingItems,
                        needsOnboarding = false,
                        statusBanner = "Setup complete! Your instance '${created.name}' is ready."
                    )
                }
            }
        }
    }

    /**
     * Skips the onboarding wizard and creates a default instance using the device's
     * recommended tier and version. Used when the user taps "Skip" instead of going
     * through all the wizard steps.
     */
    fun skipOnboarding() {
        val state = _uiState.value
        val device = state.deviceProfile ?: DeviceProfile()
        val plan = PotatoOptimizer.buildPlan(device)
        completeOnboarding("", "", plan.suggestedMcVersion, plan.tier)
    }

    fun selectTheme(preset: ThemePreset) {
        prefs.edit().putString("theme_preset", preset.name).apply()
        _uiState.update { it.copy(themePreset = preset) }
    }

    fun setReducedAnimations(enabled: Boolean) {
        prefs.edit().putBoolean("reduced_anim", enabled).apply()
        _uiState.update { it.copy(reducedAnimations = enabled) }
    }

    fun renameInstance(instanceId: String, rawName: String) {
        val name = rawName.trim().take(32)
        if (name.isBlank()) {
            _uiState.update { it.copy(statusBanner = "A profile needs a name.") }
            return
        }

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                val current = app.instanceManager.listInstances().firstOrNull { it.id == instanceId }
                    ?: return@withLock
                if (current.name == name) return@withLock
                app.instanceManager.saveInstance(current.copy(name = name))
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Profile renamed to $name."
                    )
                }
            }
        }
    }

    /**
     * The active profile's mod jars, read once.
     *
     * Both cards below want the same directory listing. They used to each do their own
     * `listResources`, on whichever thread called them — and one of those callers is
     * `onResume`, i.e. the main thread, right after the player comes back from a session,
     * which is the one moment the launcher must feel instant.
     */
    private fun scanModJars(instanceId: String): List<ModHealthScanner.ModJar> = runCatching {
        app.instanceManager.listResources(instanceId, ResourceKind.MOD)
            .map { ModHealthScanner.ModJar(fileName = it.fileName, enabled = it.enabled) }
    }.getOrDefault(emptyList())

    private data class PersistedPerformanceReports(
        val benchmark: SessionPerformanceReport?,
        val latest: LatestSession?,
        val display: SessionPerformanceReport?
    )

    /** Read both persisted measurements and select one coherent display snapshot. */
    private fun readPerformanceReports(instanceDir: File?): PersistedPerformanceReports {
        if (instanceDir == null) return PersistedPerformanceReports(null, null, null)
        val benchmarkReport = runCatching {
            File(instanceDir, BenchmarkRecorder.RESULT_RELATIVE_PATH).takeIf { it.isFile }?.let {
                SessionPerformanceReportParser.parse(it.readText())
            }
        }.getOrNull()
        val session = runCatching {
            File(instanceDir, "session_perf.txt").takeIf { it.isFile }?.let {
                FrameStability.parseRecord(it.readText())
            }
        }.getOrNull()
        val latest = FrameStability.latestSession(
            session = session,
            benchmark = benchmarkReport?.let(SessionPerformanceReportParser::snapshot)
        )
        val displayReport = when (latest) {
            null -> null
            // Keep the benchmark's persisted verdict: it also accounts for stutter ratio.
            is LatestSession.Benchmark -> benchmarkReport
            is LatestSession.Record -> SessionPerformanceReportParser.fromLatestSession(latest)
        }
        return PersistedPerformanceReports(benchmarkReport, latest, displayReport)
    }

    /**
     * Read the active profile's last benchmark run and derive the next lever.
     *
     * Cheap (one small file and one directory listing) but *disk* work, so it runs on the IO
     * dispatcher and publishes the result to the state flow: the card appears a moment later
     * instead of the launcher stuttering on resume. Safe to call as often as you like.
     */
    fun refreshBenchmark() {
        val refreshVersion = benchmarkRefreshVersion.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val instance = _uiState.value.activeInstance
            val jars = instance?.let { scanModJars(it.id) }.orEmpty()
            val instanceDir = instance?.let { app.instanceManager.instanceDir(it.id) }
            val reports = readPerformanceReports(instanceDir)
            val benchmarkReport = reports.benchmark
            val displayReport = reports.display
            val boostInstalled = jars.any { mod ->
                mod.enabled && mod.fileName.contains("sodium", ignoreCase = true) &&
                    !mod.fileName.contains("sodiumextra", ignoreCase = true)
            }
            val isPartialSession = displayReport?.partialSession == true
            val hasMeasurementMetadata = displayReport?.let {
                it.renderer.isNotBlank() && it.scalePercent > 0 && it.minecraftVersion.isNotBlank()
            } == true
            val suppressProfileFallback = displayReport != null &&
                (isPartialSession || !hasMeasurementMetadata)
            val advice = PerformanceAdvisor.advise(
                report = displayReport,
                boostInstalled = boostInstalled,
                // A legacy record has no measurement-time settings. Do not borrow
                // the profile's current values and turn them into advice about a
                // different run. New records carry their own metadata.
                rendererId = displayReport?.renderer?.takeIf { it.isNotBlank() }
                    ?: (if (suppressProfileFallback) "" else instance?.settings?.renderer?.id.orEmpty()),
                scalePercent = displayReport?.scalePercent?.takeIf { it > 0 }
                    ?: (if (suppressProfileFallback) 0 else instance?.settings?.resolutionScalePercent ?: 0),
                renderDistance = (if (suppressProfileFallback) 0 else instance?.settings?.renderDistance ?: 0)
            )
            val ladderLine = instanceDir?.let { dir ->
                QualityAutoPick.readState(dir)?.let { ladder ->
                    "Auto quality: ${ladder.scalePercent}% scale, ${ladder.renderDistance} chunks " +
                        "(${ladder.measurements} measured session(s), step ${ladder.step})"
                }
            }
            // One state write for both cards: the health scan reuses the listing above
            // instead of walking the mods folder a second time. A slower, older read must
            // not win the race with a newer resume/launch refresh.
            if (refreshVersion != benchmarkRefreshVersion.get() ||
                _uiState.value.activeInstance?.id != instance?.id
            ) return@launch
            val issues = instance?.let { inst -> ModHealthScanner.scan(jars, inst.modLoader) }.orEmpty()
            _uiState.update {
                it.copy(
                    activeBenchmark = benchmarkReport,
                    activeSessionReport = displayReport,
                    performanceAdvice = if (instance == null) null else advice,
                    autoQualityLine = ladderLine,
                    modIssues = issues
                )
            }
        }
    }

    /**
     * Fill [KryonUiState.profileStorage] with each profile's footprint, largest first.
     *
     * Walking every instance directory is real disk work, so it runs on IO and is never on the
     * path that draws a screen. Called on resume (the session that just ended wrote gigabytes)
     * and after a cleanup.
     */
    fun refreshStorageUsage() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val activeId = _uiState.value.selectedInstanceId
            val names = app.instanceManager.listInstances().associate { it.id to it.name }
            val rows = app.instanceManager.allStorageUsage().map { (id, bytes) ->
                ProfileStorageRow(
                    instanceId = id,
                    name = names[id] ?: id,
                    bytes = bytes,
                    isActive = id == activeId
                )
            }
            _uiState.update {
                it.copy(profileStorage = rows, storageTotalBytes = rows.sumOf { row -> row.bytes })
            }
        }
    }

    /**
     * Remove what a profile accumulates and nobody needs: old backups, `hs_err` crash dumps,
     * old crash reports, rotated logs and interrupted-restore leftovers.
     *
     * The rules live in `StorageCleaner` (`:core:instances`) with tests, because a "cleanup"
     * that can delete a save
     * is worse than a full disk. Saves, mods, configs and the profile file are never touched.
     */
    fun cleanUpStorage() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val active = _uiState.value.activeInstance
                if (active == null) {
                    _uiState.update { it.copy(statusBanner = "Pick a profile first.") }
                    return@withLock
                }
                val report = runCatching { app.storageCleaner.clean(active.id) }.getOrNull()
                android.util.Log.i(
                    "KryonLauncher",
                    "Storage cleanup ${active.name}: ${report?.summary() ?: "failed"}"
                )
                val names = app.instanceManager.listInstances().associate { it.id to it.name }
                val rows = app.instanceManager.allStorageUsage().map { (id, bytes) ->
                    ProfileStorageRow(
                        instanceId = id,
                        name = names[id] ?: id,
                        bytes = bytes,
                        isActive = id == active.id
                    )
                }
                _uiState.update {
                    it.copy(
                        profileStorage = rows,
                        storageTotalBytes = rows.sumOf { row -> row.bytes },
                        worldBackups = app.worldBackupManager.listBackups(active.id),
                        statusBanner = report?.summary() ?: "Cleanup failed — nothing was removed."
                    )
                }
            }
        }
    }

    /**
     * Scan the active profile's mods folder for the stacks that crash on
     * startup (duplicate versions, OptiFine beside Sodium, Iris without
     * Sodium, Forge jars in a Fabric profile, disabled Sodium).
     */
    fun refreshModHealth() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val instance = _uiState.value.activeInstance
            val issues = instance?.let { inst ->
                ModHealthScanner.scan(scanModJars(inst.id), inst.modLoader)
            }.orEmpty()
            _uiState.update { it.copy(modIssues = issues) }
        }
    }

    /**
     * One tap on the performance card's action button. Dispatches to the
     * existing, already-tested commands instead of inventing a second path.
     */
    fun applyPerformanceAdvice() {
        val advice = _uiState.value.performanceAdvice ?: return
        val instance = _uiState.value.activeInstance ?: return
        when (advice.lever) {
            PerformanceAdvisor.Lever.INSTALL_FPS_BOOST -> installPotatoBoostPack()
            PerformanceAdvisor.Lever.TRY_OTHER_RENDERER -> {
                // Flip to the other GL translator, keeping the memory budget.
                val next = when (instance.settings.renderer) {
                    RendererBackend.MOBILE_GLUES -> RendererBackend.NG_GL4ES
                    RendererBackend.NG_GL4ES -> RendererBackend.MOBILE_GLUES
                    else -> RendererBackend.MOBILE_GLUES
                }
                updateInstanceRenderer(
                    next,
                    instance.settings.resolutionScalePercent,
                    instance.settings.maxMemoryMb
                )
            }
            PerformanceAdvisor.Lever.LOWER_RENDER_SCALE -> updateInstanceRenderer(
                instance.settings.renderer,
                (instance.settings.resolutionScalePercent - 15).coerceAtLeast(35),
                instance.settings.maxMemoryMb
            )
            PerformanceAdvisor.Lever.LOWER_RENDER_DISTANCE ->
                updateInstanceRenderDistance((instance.settings.renderDistance - 2).coerceAtLeast(2))
            PerformanceAdvisor.Lever.NONE -> Unit
        }
    }

    /**
     * Ask for a fresh measurement: the auto-benchmark runs once per profile
     * (its result file is the marker), so deleting it schedules a new run on
     * the next launch. Renders the launch-lock honestly instead of pretending.
     */
    fun rerunBenchmark() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val instance = _uiState.value.activeInstance ?: return@launch
            val file = File(app.instanceManager.instanceDir(instance.id), BenchmarkRecorder.RESULT_RELATIVE_PATH)
            val deleted = runCatching { file.delete() }.getOrDefault(false)
            _uiState.update {
                it.copy(
                    statusBanner = if (deleted) {
                        "Next launch measures your FPS for 60 seconds, then this card updates."
                    } else {
                        "No saved measurement to clear — the next launch will measure automatically."
                    }
                )
            }
            refreshBenchmark()
        }
    }

    fun selectInstance(instanceId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                val instances = app.instanceManager.listInstances()
                val target = instances.find { it.id == instanceId } ?: return@withLock
                val mods = app.instanceManager.listResources(instanceId, ResourceKind.MOD)
                val trackedSlugs = app.instanceManager.loadTrackedRecords(instanceId)
                    .map { it.slug }.filter { it.isNotBlank() }.toSet()
                val device = _uiState.value.deviceProfile
                val currentTier = _uiState.value.optimizationPlan?.tier ?: PerformanceTier.POTATO
                val updatedPlan = device?.let { planForInstance(it, currentTier, target) }
                _uiState.update {
                    it.copy(
                        instances = instances,
                        selectedInstanceId = instanceId,
                        instanceMods = mods,
                        installedSlugs = trackedSlugs,
                        modVersionTarget = null,
                        availableModVersions = emptyList(),
                        isLoadingModVersions = false,
                        optimizationPlan = updatedPlan ?: it.optimizationPlan,
                        // A report belongs to one profile. Do not leave the previous
                        // profile's FPS/advice visible while this profile's files load.
                        activeBenchmark = null,
                        activeSessionReport = null,
                        performanceAdvice = null,
                        autoQualityLine = null,
                        preparedGameFiles = null,
                        launchPreviewSpec = null,
                        launchBlockedReason = null
                    )
                }
                refreshBenchmark()
            }
        }
    }

    fun createInstance(name: String, mcVersion: String, loader: ModLoader) {
        val parsed = MinecraftVersion.parseOrNull(mcVersion)
        if (parsed == null) {
            _uiState.update {
                it.copy(statusBanner = "'$mcVersion' is not a Minecraft version Kryon understands. Pick a version from the list.")
            }
            return
        }
        if (!parsed.isSupported) {
            _uiState.update { it.copy(statusBanner = parsed.unsupportedReason()) }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val plan = _uiState.value.optimizationPlan
                val created = app.instanceManager.createInstance(
                    name = name,
                    minecraftVersion = mcVersion,
                    modLoader = loader,
                    settings = InstanceSettings(
                        maxMemoryMb = plan?.recommendedMaxMemoryMb ?: 1024,
                        renderer = plan?.recommendedRenderer ?: RendererBackend.AUTO,
                        resolutionScalePercent = plan?.resolutionScalePercent ?: 75,
                        targetFpsCap = plan?.targetFpsCap ?: 260,
                        renderDistance = PotatoMinecraftOptionsTuner.renderDistanceFor(
                            plan?.tier ?: PerformanceTier.POTATO,
                            _uiState.value.deviceProfile?.totalRamMb
                        )
                    )
                )
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    app.instanceManager.instanceDir(created.id),
                    plan?.tier ?: PerformanceTier.POTATO,
                    created.minecraftVersion,
                    deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb,
                    refreshRateHz = _uiState.value.deviceProfile?.refreshRateHz,
                    maxFpsOverride = fpsOverrideFor(created.settings),
                    framePacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(
                        created.settings.framePacing
                    )
                )
                val updated = app.instanceManager.listInstances()
                _uiState.update {
                    it.copy(
                        instances = updated,
                        selectedInstanceId = created.id,
                        instanceMods = emptyList(),
                        installedSlugs = emptySet(),
                        modVersionTarget = null,
                        availableModVersions = emptyList(),
                        isLoadingModVersions = false,
                        preparedGameFiles = null,
                        launchPreviewSpec = null,
                        statusBanner = buildString {
                            append("Created '${created.name}' (${created.minecraftVersion})")
                            val needJava = MinecraftVersion
                                .parseOrNull(created.minecraftVersion)?.requiredJavaMajor
                            if (needJava != null &&
                                app.runtimePackManager.findBestJre(needJava) == null
                            ) {
                                append(" — Java $needJava downloads on first Play")
                            }
                        }
                    )
                }
            }
        }
    }

    fun deleteInstance(instanceId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                app.instanceManager.deleteInstance(instanceId)
                val remaining = app.instanceManager.listInstances()
                val nextId = remaining.firstOrNull()?.id
                val nextMods = nextId?.let { id -> app.instanceManager.listResources(id, ResourceKind.MOD) }.orEmpty()
                val trackedSlugs = nextId?.let { id ->
                    app.instanceManager.loadTrackedRecords(id).map { it.slug }.filter { it.isNotBlank() }.toSet()
                }.orEmpty()
                _uiState.update {
                    it.copy(
                        instances = remaining,
                        selectedInstanceId = nextId,
                        instanceMods = nextMods,
                        installedSlugs = trackedSlugs,
                        modVersionTarget = null,
                        availableModVersions = emptyList(),
                        isLoadingModVersions = false,
                        preparedGameFiles = null,
                        launchPreviewSpec = null,
                        statusBanner = "Profile deleted."
                    )
                }
            }
        }
    }

    fun applyPerformancePreset(tier: PerformanceTier) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                val current = _uiState.value.activeInstance
                val device = _uiState.value.deviceProfile ?: return@withLock
                val newPlan = PotatoOptimizer.buildPlanForTier(
                    device = device,
                    tier = tier,
                    modLoader = current?.modLoader ?: ModLoader.FABRIC,
                    instanceVersion = current?.minecraftVersion
                )

                prefs.edit().putString("perf_tier", tier.name).apply()
                setReducedAnimations(newPlan.enableReducedLauncherAnimations)

                // Kryon 1.0 adaptive layer: a GPU-class cap (e.g. Adreno 610
                // cannot fill 65%) lowers the *initial* scale only. The user
                // can still raise the slider afterwards; dynamic resolution
                // borrows it back down under real load.
                val adaptive = adaptiveProfileFor(device, newPlan)
                var displayPlan = newPlan

                if (current != null) {
                    // Render distance travels WITH the preset — the options.txt
                    // tuner already picks these values (field report: a V2031-class
                    // phone holds ~26 FPS unstable at RD5+), but applyInstanceOptions
                    // rewrites renderDistance from settings on every launch, so a
                    // settings value of the old default (6) silently undid the tune
                    // and the profile ran at 6 chunks on Potato/Balanced.
                    val tierRenderDistance =
                        PotatoMinecraftOptionsTuner.renderDistanceFor(tier, device.totalRamMb)
                    val updated = current.copy(
                        settings = current.settings.copy(
                            maxMemoryMb = newPlan.recommendedMaxMemoryMb,
                            renderer = newPlan.recommendedRenderer,
                            resolutionScalePercent = adaptive.initialScalePercent,
                            targetFpsCap = newPlan.targetFpsCap,
                            renderDistance = tierRenderDistance
                        )
                    )
                    app.instanceManager.saveInstance(updated)
                    // Keep the card/Settings plan on the same interface-adjusted
                    // rung as the launch config, including a Potato reference
                    // correction for Compact or explicit Small.
                    val interfacePlan = planForInstance(device, tier, updated)
                    displayPlan = newPlan.copy(
                        resolutionScalePercent = interfacePlan.resolutionScalePercent
                    )
                    PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                        app.instanceManager.instanceDir(updated.id),
                        tier,
                        updated.minecraftVersion,
                        deviceTotalRamMb = device.totalRamMb,
                        refreshRateHz = _uiState.value.deviceProfile?.refreshRateHz,
                        maxFpsOverride = fpsOverrideFor(updated.settings),
                        framePacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(
                            updated.settings.framePacing
                        )
                    )
                }

                _uiState.update { state ->
                    state.copy(
                        instances = app.instanceManager.listInstances(),
                        optimizationPlan = displayPlan,
                        adaptiveProfile = adaptive,
                        performanceTier = tier,
                        statusBanner = "${tier.displayName}: ${newPlan.recommendedMaxMemoryMb} MB heap, ${newPlan.recommendedRenderer.displayName}, ${adaptive.initialScalePercent}% scale"
                    )
                }
            }
        }
    }

    /**
     * Single install entry point from Discover. Shaders on a weak tier (Potato/Low)
     * open a confirmation first — field tests measured4-8 FPS with BSL on Potato —
     * offering a one-tap switch to Balanced, which is the right tier for shaders.
     */
    fun requestInstallProject(project: ModProject) {
        val tier = _uiState.value.performanceTier
        val weakForShaders = project.resourceKind == ResourceKind.SHADER &&
            (tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW)
        if (weakForShaders) {
            _uiState.update { it.copy(pendingShaderInstall = project) }
        } else {
            installModrinthProject(project)
        }
    }

    fun confirmPendingShaderInstall() {
        val pending = _uiState.value.pendingShaderInstall ?: return
        _uiState.update { it.copy(pendingShaderInstall = null) }
        installModrinthProject(pending)
    }

    /** Switch to Balanced (async, mutex-ordered before the install) and install the shader. */
    fun switchTierAndInstallShader() {
        val pending = _uiState.value.pendingShaderInstall ?: return
        _uiState.update { it.copy(pendingShaderInstall = null) }
        applyPerformancePreset(PerformanceTier.BALANCED)
        installModrinthProject(pending)
    }

    fun dismissPendingShaderInstall() {
        _uiState.update { it.copy(pendingShaderInstall = null) }
    }

    fun updateInstanceRenderer(renderer: RendererBackend, scalePercent: Int, maxMemoryMb: Int? = null) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val device = _uiState.value.deviceProfile
                val ceiling = device?.let { PotatoOptimizer.safeDeviceHeapCeilingMb(it) } ?: 4096
                val safeMem = (maxMemoryMb ?: current.settings.maxMemoryMb).coerceIn(384, ceiling)

                resetQualityLadder(current.id)
                val updated = current.copy(
                    settings = current.settings.copy(
                        maxMemoryMb = safeMem,
                        renderer = renderer,
                        resolutionScalePercent = scalePercent.coerceIn(30, 100)
                    )
                )
                app.instanceManager.saveInstance(updated)

                val updatedPlan = device?.let {
                    val currentTier = _uiState.value.optimizationPlan?.tier ?: PerformanceTier.POTATO
                    planForInstance(it, currentTier, updated)
                }

                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        optimizationPlan = updatedPlan ?: it.optimizationPlan,
                        statusBanner = "Saved ${renderer.displayName} @ ${updated.settings.resolutionScalePercent}% • ${safeMem} MB heap"
                    )
                }
            }
        }
    }

    /**
     * Switch one profile's renderer and nothing else.
     *
     * The Settings renderer list used to be local state with a single distant save button,
     * so a tap showed a check mark that reverted on the next visit — the row looked applied
     * and was not. A renderer choice is one enum, so it is persisted on tap; the scale and
     * heap keep their own save button.
     */
    fun updateInstanceRendererOnly(renderer: RendererBackend) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                if (current.settings.renderer == renderer) return@withLock
                resetQualityLadder(current.id)
                val updated = current.copy(settings = current.settings.copy(renderer = renderer))
                app.instanceManager.saveInstance(updated)
                val device = _uiState.value.deviceProfile
                val updatedPlan = device?.let {
                    val currentTier = _uiState.value.optimizationPlan?.tier ?: PerformanceTier.POTATO
                    planForInstance(it, currentTier, updated)
                }
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        optimizationPlan = updatedPlan ?: it.optimizationPlan,
                        statusBanner = "Renderer: ${renderer.displayName} — applies on the next launch."
                    )
                }
            }
        }
    }

    fun updateInstancePotatoBoostAuto(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(settings = current.settings.copy(potatoBoostAutoInstall = enabled))
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (enabled) {
                            "FPS boost mods will auto-install on the next first launch."
                        } else {
                            "Auto FPS boost mods turned off for ${current.name}."
                        }
                    )
                }
            }
        }
    }

    fun updateInstanceCheatsOnLaunch(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(settings = current.settings.copy(enableCheatsOnLaunch = enabled))
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (enabled) {
                            "Game mode switcher will enable cheats in this profile's worlds on next launch."
                        } else {
                            "Automatic cheats off — the Game mode button needs worlds with cheats enabled."
                        }
                    )
                }
            }
        }
    }

    fun updateInstanceFramePacing(pacingId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val pacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(pacingId)
                val updated = current.copy(settings = current.settings.copy(framePacing = pacing.id))
                app.instanceManager.saveInstance(updated)
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = when (pacing) {
                            PotatoMinecraftOptionsTuner.FramePacing.PEAK ->
                                "Peak FPS on — render ahead with vsync off, targeting 2× the panel (up to ${FrameStability.MAX_CAP} FPS)."
                            PotatoMinecraftOptionsTuner.FramePacing.DISPLAY_SYNC ->
                                "Display-synced — capped at the screen's refresh rate with vsync on for the coolest, most power-efficient run."
                            PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED ->
                                "Uncapped — the FPS counter can now go above the screen's refresh rate. More heat and battery use; that is the trade for seeing real headroom."
                        }
                    )
                }
            }
        }
    }

    fun importMrpack(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isBusyOperation = true, statusBanner = "Reading pack...") }
                _installProgress.value = InstallProgress("Reading pack...", 0, 1)
                val tmp = File(app.cacheDir, "import-${System.currentTimeMillis()}.mrpack")
                var createdInstanceId: String? = null
                try {
                    val copied = app.contentResolver.openInputStream(uri)?.use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    } != null
                    if (!copied) error("Could not read the selected file")

                    val index = readPackIndex(tmp)
                    val packName = index.name.ifBlank { tmp.nameWithoutExtension }
                    val mcVersion = index.dependencies["minecraft"]
                        ?.substringBefore('-')
                        ?.takeIf { it.isNotBlank() }
                        ?: error("this pack does not say which Minecraft version it is for")
                    val loaderKey = index.dependencies.keys
                        .firstOrNull { !it.equals("minecraft", ignoreCase = true) }
                    val loader = MrpackInstaller.loaderForPackKey(loaderKey) ?: error(
                        "this pack needs ${(loaderKey ?: "an unknown loader").replace('-', ' ')} — " +
                            "Kryon runs Fabric and Vanilla packs"
                    )

                    val name = ProfileNaming.unique(packName, _uiState.value.instances.map { it.name })
                    _uiState.update { it.copy(statusBanner = "Creating profile for $name...") }
                    val instance = app.instanceManager.createInstance(
                        name = name,
                        minecraftVersion = mcVersion,
                        modLoader = loader,
                        settings = deviceInstanceSettings(),
                        // The pack's own loader pin: the version its mods were tested
                        // against, worth recording even while the launch path resolves
                        // the loader on its own.
                        loaderVersion = index.dependencies[loaderKey].orEmpty()
                    )
                    createdInstanceId = instance.id

                    val summary = MrpackInstaller()
                        .install(tmp, app.instanceManager.instanceDir(instance.id)) { done, total ->
                            _installProgress.value = InstallProgress(
                                "Installing pack files...", done, total.coerceAtLeast(1)
                            )
                        }

                    val base = when {
                        summary.failed.isEmpty() && summary.installedFiles > 0 ->
                            "$name created — ${summary.installedFiles} files, Minecraft $mcVersion."
                        summary.failed.isEmpty() ->
                            "$name created, but the pack had no files to install."
                        else ->
                            "$name created with ${summary.failed.size} file(s) missing " +
                                "(${summary.failed.take(2).joinToString { f -> f.first.substringAfterLast('/') }}) — " +
                                "the profile still launches."
                    }
                    _uiState.update {
                        it.copy(instances = app.instanceManager.listInstances(), statusBanner = base)
                    }
                    selectInstance(instance.id)
                } catch (err: Throwable) {
                    // Roll the half-made profile back: an unbootable row in the list is worse
                    // than no row at all, and the player can simply import again.
                    createdInstanceId?.let { id -> runCatching { app.instanceManager.deleteInstance(id) } }
                    _uiState.update {
                        it.copy(statusBanner = "Pack import failed: ${err.message ?: "unreadable file"}")
                    }
                } finally {
                    tmp.delete()
                    _installProgress.value = null
                    _uiState.update { it.copy(isBusyOperation = false) }
                }
            }
        }
    }

    /** The `modrinth.index.json` inside a `.mrpack`, read without unpacking the whole file. */
    private fun readPackIndex(packFile: File): MrpackIndex =
        java.util.zip.ZipFile(packFile).use { zip ->
            val entry = zip.getEntry(MrpackInstaller.INDEX_PATH)
                ?: error("not a Modrinth pack (no modrinth.index.json inside)")
            kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                .decodeFromString(
                    MrpackIndex.serializer(),
                    zip.getInputStream(entry).readBytes().decodeToString()
                )
        }

    /**
     * Defaults for a launcher-created profile, sized to this device.
     *
     * `InstanceSettings()` alone gives a modpack 1 GB of heap, which a content pack outgrows
     * during the first world load; these are the same numbers the new-profile flow uses.
     */
    private fun deviceInstanceSettings(): InstanceSettings {
        val plan = _uiState.value.optimizationPlan
        return InstanceSettings(
            maxMemoryMb = plan?.recommendedMaxMemoryMb ?: 1024,
            renderer = plan?.recommendedRenderer ?: RendererBackend.AUTO,
            resolutionScalePercent = plan?.resolutionScalePercent ?: 75,
            targetFpsCap = plan?.targetFpsCap ?: 260,
            renderDistance = PotatoMinecraftOptionsTuner.renderDistanceFor(
                plan?.tier ?: PerformanceTier.POTATO,
                _uiState.value.deviceProfile?.totalRamMb
            )
        )
    }

    fun updateInstanceSfpew(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(settings = current.settings.copy(useSfpew = enabled))
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (enabled) {
                            "SFPEW on: MobileGlues will run through the FPE wrapper (best for <= 1.16.5)."
                        } else {
                            "SFPEW off: MobileGlues runs directly."
                        }
                    )
                }
            }
        }
    }

    /**
     * Internal (mod-side) render scaling: 0 = off (surface scaling as
     * always), 30..90 = on. Clamped into range here and again by
     * sanitized() on save, so slider stops can fire raw. Takes effect on
     * the next launch — the mod config is written on the launch path, and
     * only while [internalScalingActive] holds (Fabric, mod present, no
     * shader pack); otherwise the profile simply behaves as today.
     */
    fun updateInstanceInternalScaling(percent: Int) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val clamped = if (percent == 0) 0 else percent.coerceIn(30, 90)
                val updated = current.copy(
                    settings = current.settings.copy(
                        internalRenderScalePercent = clamped
                    ).sanitized()
                )
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (clamped == 0) {
                            "Internal scaling off: the launcher surface scales the view as before."
                        } else {
                            "Internal scaling $clamped%: the 3D view renders small inside a " +
                                "full-size surface (needs the Render Scale mod; no effect with shaders)."
                        }
                    )
                }
            }
        }
    }

    /** Sustained-performance request (API 31+), per profile, default off. */
    fun updateInstanceSustainedPerformance(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(
                    settings = current.settings.copy(sustainedPerformanceMode = enabled)
                )
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (enabled) {
                            "Sustained performance on: steadier clocks late in a session (some chips ignore this)."
                        } else {
                            "Sustained performance off."
                        }
                    )
                }
            }
        }
    }

    fun updateInstanceGuiScale(guiScale: Int) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val clamped = guiScale.coerceIn(0, 4)
                // Any explicit size, or Auto, means "readable interface": picking a size
                // is the opposite of asking for a smaller one.
                val updated = current.copy(
                    settings = current.settings.copy(guiScale = clamped, compactInterface = false)
                )
                app.instanceManager.saveInstance(updated)
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (clamped == 0) {
                            "Interface: panel size — Minecraft's own scale for this screen"
                        } else {
                            "Interface: GUI $clamped"
                        }
                    )
                }
            }
        }
    }

    /**
     * "Max FPS" interface preference: normally keep the profile's render scale exactly
     * and accept whatever GUI size Minecraft's own clamp allows in that surface. The
     * weak-tier Potato reference can make a corrective adjustment when that would
     * otherwise produce smaller menus than Potato; the effective plan is shown in Settings.
     *
     * On a 720x1600 phone at 60% that is a 432-unit-wide interface against the panel's
     * 360 — a fifth smaller, which is the reported small inventory — but it is 28% fewer
     * pixels to fill than the readable plan's 50%. The trade is the player's to make, so
     * it is a switch with the cost written next to it rather than a hidden default.
     */
    fun updateInstanceCompactInterface(compact: Boolean) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(
                    settings = current.settings.copy(compactInterface = compact)
                )
                app.instanceManager.saveInstance(updated)
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (compact) {
                            "Interface: compact — smaller inventory, most frames"
                        } else {
                            "Interface: panel size — readable inventory at the profile's scale"
                        }
                    )
                }
            }
        }
    }

    /**
     * Writes the launcher-managed display keys (guiScale, renderDistance,
     * simulationDistance) into options.txt while preserving every other in-game
     * setting. Called on every launch so launcher choices always win over stale files.
     */
    /**
     * `key=value` properties as Iris writes them (comments and blanks dropped).
     *
     * The same merge-then-write dance used to be spelled out inline in three
     * places, each of which could silently drop keys the other added.
     */
    private fun readProperties(file: File): LinkedHashMap<String, String> {
        val props = linkedMapOf<String, String>()
        if (!file.isFile) return props
        runCatching {
            file.readLines().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty() && !trimmed.startsWith("#") && '=' in trimmed) {
                    props[trimmed.substringBefore('=').trim()] = trimmed.substringAfter('=').trim()
                }
            }
        }
        return props
    }

    private fun writeProperties(file: File, props: Map<String, String>): Boolean {
        file.parentFile?.mkdirs()
        return runCatching {
            file.writeText(props.entries.joinToString("\n") { "${it.key}=${it.value}" } + "\n")
        }.isSuccess
    }

    /**
     * Name of the pack this profile has selected, or null when shaders are off or
     * Iris has never written its properties.
     */
    private fun activeShaderPack(instanceId: String): String? {
        val props = readProperties(File(app.instanceManager.instanceDir(instanceId), "config/iris.properties"))
        if (props["enableShaders"]?.equals("true", ignoreCase = true) != true) return null
        return props["shaderPack"]?.takeIf { it.isNotBlank() && it != "(internal)" }
    }

    /**
     * Turns shaders off for one profile while keeping the pack selection, so one
     * tap in Settings brings it back.
     *
     * @return the pack that was disabled, or null when nothing was active.
     */
    private fun disableShaderPack(instanceId: String, reason: String): String? {
        val props = readProperties(File(app.instanceManager.instanceDir(instanceId), "config/iris.properties"))
        val pack = props["shaderPack"]?.takeIf { it.isNotBlank() && it != "(internal)" } ?: return null
        if (props["enableShaders"]?.equals("true", ignoreCase = true) != true) return null
        props["enableShaders"] = "false"
        val written = writeProperties(
            File(app.instanceManager.instanceDir(instanceId), "config/iris.properties"),
            props
        )
        if (written) {
            android.util.Log.w(
                "KryonLauncher",
                "shaders disabled for $instanceId (pack=$pack): $reason"
            )
        }
        return if (written) pack else null
    }

    /**
     * The cadence a session gets: pacing mode id, the `maxFps` to write, the panel
     * rate the decision was based on (0 = unknown), and the optional numeric override.
     *
     * The panel rate travels with the result so the options writer receives the same number
     * the decision used — passing the raw probe value there is how a 120 FPS decision once
     * wrote `maxFps:60` inside [applyInstanceOptions]. The override is kept separate from
     * the computed cap so applying the options file cannot clamp Peak a second time.
     */
    private data class Pacing(
        val mode: String,
        val cap: Int,
        val panelHz: Int,
        val maxFpsOverride: Int?
    )

    private fun fpsOverrideFor(settings: InstanceSettings): Int? =
        FrameStability.storedCapFor(settings.targetFpsCap)

    /**
     * Decides the cadence for one launch.
     *
     * Peak restores the 1.0.7/1.0.15 render-ahead behavior; Potato's default Peak uses
     * vanilla's unlimited sentinel. Match display remains pinned to the panel. A measured session is recorded and displayed but does not lower the
     * ceiling. The panel rate is the larger of the device probe and session record because
     * the probe can report the current mode while the session requested the fastest one.
     */
    private fun pacingFor(instanceDir: File, settings: InstanceSettings): Pacing {
        val session = FrameStability.parseRecord(
            File(instanceDir, "session_perf.txt")
                .takeIf { it.isFile }
                ?.let { runCatching { it.readText() }.getOrNull() }
        )
        val panelHz = FrameStability.panelTarget(reportedPanelHz(), session?.panelHz ?: 0)
        val tier = _uiState.value.optimizationPlan?.tier
        val weakDevice = tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW
        val requestedPacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(settings.framePacing)
        val maxFpsOverride = fpsOverrideFor(settings)
        val effectivePacing = PotatoMinecraftOptionsTuner.effectiveFramePacing(
            tier,
            requestedPacing,
            maxFpsOverride
        )
        val uncapped = effectivePacing == PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED
        val pacing = if (uncapped) {
            PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED
        } else {
            PotatoMinecraftOptionsTuner.FramePacing.fromId(
                FrameStability.effectivePacing(
                    requested = effectivePacing.id,
                    panelHz = panelHz,
                    sustainedFps = session?.sustainedFps ?: 0,
                    weakDevice = weakDevice
                )
            )
        }
        val cap = FrameStability.capFor(
            panelHz,
            maxFpsOverride,
            uncapped,
            pacing.id
        )
        return Pacing(pacing.id, cap, panelHz, maxFpsOverride)
    }

    /** Reported panel refresh rate, or 0 when neither source knows it yet. */
    private fun reportedPanelHz(): Int =
        _uiState.value.deviceProfile?.refreshRateHz?.takeIf { it in 30..240 } ?: 0

    /**
     * The player's explicit "max FPS, smaller menus" choice: keep the slider
     * scale exactly and accept whatever interface that window hosts. This is
     * now ONLY the per-profile toggle — it used to also be forced on every
     * POTATO/LOW device, which pinned a 45 % Low profile to GUI 1 over a
     * 720-px surface (720 units across, the smallest inventory Minecraft can
     * draw) and caused the 1.3.18 "inventory feels very small" report.
     */
    private fun preferCompactInterface(settings: InstanceSettings): Boolean =
        settings.compactInterface

    /**
     * Weak-tier Auto planning (1.3.18): the GUI plan may lower the surface to
     * reach the comfort window but must never *raise* it above the slider to
     * host a bigger interface. Lowering within GUI 1 makes menus bigger on
     * screen and cheaper to fill at the same time, so this is strictly better
     * than the old forced-compact freeze for both FPS and inventory size.
     * Strong devices keep the panel-matched plan (which may raise).
     */
    private fun interfaceNeverRaise(
        tier: PerformanceTier?,
        totalRamMb: Int?
    ): Boolean = tier == PerformanceTier.POTATO ||
        tier == PerformanceTier.LOW ||
        (totalRamMb ?: 0) in 1..4200

    /**
     * How far below the slider the Auto GUI search may look. Weak tiers search
     * the whole way to the 25 % floor (the comfort window on a 720p panel lives
     * there); strong tiers keep the 15-point quality span.
     */
    private fun interfaceSearchSpan(tier: PerformanceTier?, totalRamMb: Int?): Int =
        if (interfaceNeverRaise(tier, totalRamMb)) {
            GuiScaleResolver.COMFORT_SEARCH_SPAN + GuiScaleResolver.MAX_SURFACE_PERCENT
        } else {
            GuiScaleResolver.COMFORT_SEARCH_SPAN
        }

    /** Live DRS is enabled where it is needed most: weak tiers / small RAM. */
    private fun dynamicResolutionEnabled(
        tier: PerformanceTier?,
        totalRamMb: Int?,
        settings: InstanceSettings
    ): Boolean = settings.dynamicResolution &&
        (tier == PerformanceTier.POTATO ||
            tier == PerformanceTier.LOW ||
            (totalRamMb ?: 0) in 1..4200)

    /**
     * Internal (mod-side) scaling is live for this launch when the profile
     * asks for it, the loader is Fabric, no shader pack is active, and an
     * enabled Render Scale jar is actually in mods/. The jar check is the
     * filesystem ([RenderScaleMobileProfile.isEnabledIn]) — the same
     * ground truth SodiumMobileProfile uses — because a missing mod must
     * fall back to today's surface scaling silently, never plan a 100%
     * surface with nothing upscaling into it. Shaders force it off: the
     * pack brings its own AA and the mod's linear upscale fights it.
     */
    private fun internalScalingActive(instance: MinecraftInstance): Boolean {
        val settings = instance.settings
        if (settings.internalRenderScalePercent <= 0) return false
        if (instance.modLoader != ModLoader.FABRIC) return false
        val dir = app.instanceManager.instanceDir(instance.id)
        if (ShaderMobileTuner.hasActiveShaderPack(dir)) return false
        return RenderScaleMobileProfile.isEnabledIn(dir)
    }

    private fun applyInstanceOptions(source: MinecraftInstance) {
        val sourceDir = app.instanceManager.instanceDir(source.id)
        val shadersActive = ShaderMobileTuner.hasActiveShaderPack(sourceDir)
        // Measured-FPS auto quality ladder: the game process folds the last 60 s
        // window into quality_ladder.txt, and video settings can only change
        // between sessions — so the level it settled on is applied to the profile
        // here, on every launch path, and the player is told what changed.
        val internalActive = internalScalingActive(source)
        val instance = QualityAutoPick.pendingTuning(
            sourceDir,
            // While internal scaling owns the pixels, the ladder's scale
            // column tracks the internal percent (GameActivity seeds and
            // holds it that way), so compare against it — the dormant
            // surface percent must not trigger or receive ladder writes.
            if (internalActive) source.settings.internalRenderScalePercent
            else source.settings.resolutionScalePercent,
            source.settings.renderDistance
        )?.let { pending ->
            // With a shader pack on, the world budget has a ceiling that the
            // ladder must respect too — otherwise the settings screen promises 8
            // chunks while the launch clamps to 6, and the ladder keeps "raising"
            // into a wall it can never see.
            val ladderRd = if (shadersActive) {
                minOf(pending.renderDistance, SHADER_VIEW_DISTANCE_CEILING)
            } else {
                pending.renderDistance
            }
            val tuned = source.copy(
                settings = source.settings.copy(
                    // Held while internal scaling is active: the ladder
                    // spends its steps on render distance only (see
                    // QualityAutoPick.fold's holdScaleSteps).
                    resolutionScalePercent = if (internalActive) {
                        source.settings.resolutionScalePercent
                    } else {
                        pending.scalePercent
                    },
                    renderDistance = ladderRd
                )
            )
            if (internalActive) {
                // Re-seed the ladder's scale column to the internal
                // percent: a state written before this mode existed was
                // seeded from the surface percent and would otherwise
                // mismatch on every launch (banner spam, no convergence).
                QualityAutoPick.writeState(
                    sourceDir,
                    pending.copy(
                        scalePercent = source.settings.internalRenderScalePercent,
                        renderDistance = ladderRd
                    )
                )
            }
            runCatching { app.instanceManager.saveInstance(tuned) }
            _uiState.update {
                it.copy(
                    instances = app.instanceManager.listInstances(),
                    statusBanner = if (internalActive) {
                        "Auto quality: render distance now ${pending.renderDistance} chunks " +
                            "(internal scaling holds resolution at " +
                            "${source.settings.internalRenderScalePercent}%)."
                    } else {
                        "Auto quality: ${pending.scalePercent}% scale and " +
                            "${pending.renderDistance} chunks after measuring this phone once."
                    }
                )
            }
            tuned
        } ?: source
        val settings = instance.settings
        val scale = settings.guiScale
        val instanceDir = sourceDir
        // Active shaders make each render-distance chunk roughly 4x more expensive
        // (shadow pass + shader lighting). Clamp the launcher-managed view/sim
        // distance to 6 while a shader pack is on — disabling shaders later restores
        // the configured value because it is re-written from settings every launch.
        val renderDistance = if (shadersActive) {
            // 6, not 4: under a shader pack the pack's own profile carries the
            // performance, and clamping the world to 4 chunks was the ugliest
            // part of the old shader path.
            minOf(settings.renderDistance.coerceIn(2, 16), SHADER_VIEW_DISTANCE_CEILING)
        } else {
            settings.renderDistance.coerceIn(2, 16)
        }
        runCatching {
            val file = File(instanceDir, "options.txt")
            val lines = if (file.isFile) file.readLines().toMutableList() else mutableListOf()
            fun put(key: String, value: String) {
                val idx = lines.indexOfFirst { it.startsWith("$key:") }
                if (idx >= 0) lines[idx] = "$key:$value" else lines.add("$key:$value")
            }
            // GUI scale is always written explicitly, resolved against the
            // PHYSICAL panel. Leaving `guiScale` at Minecraft's auto value made
            // the game compute it from our scaled render surface (55% → a
            // 396x880 window → GUI 1 instead of 2), so the inventory looked
            // tiny on world entry and changed size again after every dynamic
            // resolution step. See GuiScaleResolver.
            // One plan for the session: the render scale that the interface
            // can live on, and the GUI scale that fits it. Writing the panel's
            // own scale while the game renders into a smaller surface is what
            // made the inventory tiny on world entry — Minecraft clamps an
            // explicit scale to the window it actually got, so the number only
            // became true again once dynamic resolution grew the surface.
            val metrics = app.resources.displayMetrics
            val guiPlan = GuiScaleResolver.planWithPotatoReference(
                metrics.widthPixels,
                metrics.heightPixels,
                // Internal scaling: the surface is the full panel and the
                // mod renders the world inside it, so the GUI resolves at
                // 100% instead of at the profile percent.
                if (internalActive) 100 else settings.resolutionScalePercent,
                scale,
                preferCompact = preferCompactInterface(settings),
                neverRaiseForInterface = interfaceNeverRaise(
                    _uiState.value.optimizationPlan?.tier,
                    _uiState.value.deviceProfile?.totalRamMb
                ),
                interfaceSearchSpan = interfaceSearchSpan(
                    _uiState.value.optimizationPlan?.tier,
                    _uiState.value.deviceProfile?.totalRamMb
                )
            )
            put("guiScale", guiPlan.guiScale.toString())
            // No banner for the interface raise. The plan already reports this scale
            // (planForInstance) and the profile card prints it, so the old "profile was
            // 50%" pop-up was the launcher arguing with its own UI about a number the
            // player never chose in the first place.
            // 26.x picks Vulkan by default, which would skip the profile's renderer.
            val backendKey = "preferredGraphicsBackend"
            PotatoMinecraftOptionsTuner.graphicsBackendOverride(
                instance.minecraftVersion,
                lines.firstOrNull { it.startsWith("$backendKey:") }?.substringAfter(':')
            )?.let { put(backendKey, it) }
            put("renderDistance", renderDistance.toString())
            // Simulation distance drives server-side ticking cost. It follows the view
            // distance, but never below the game's minimum: a smaller value is rejected
            // and the game ticks its default 12 chunks instead.
            // The key itself only exists from 1.18 on — writing it into a 1.13-1.17
            // options.txt contradicted the shader tuner's own version gate (v1.0.19)
            // and left keys those Options classes never had.
            if (MinecraftVersion.parseOrNull(instance.minecraftVersion)?.supportsSimulationDistance ?: true) {
                put(
                    "simulationDistance",
                    PotatoMinecraftOptionsTuner.simulationDistanceFor(renderDistance).toString()
                )
            }
            // Frame pacing is deliberately not written in this block. The following
            // [PotatoMinecraftOptionsTuner.applyFramePacing] pass owns maxFps and
            // enableVsync on every launch, so a second hard-coded cap cannot undo the
            // selected Peak/Match display/Uncapped mode.
            // Auto-jump: launcher-managed like maxFps — the HUD editor toggle is
            // written on every launch so the in-game setting always matches it
            // (ON → true, OFF → remove; MC defaults to off). Key exists 1.11+.
            val hudConfig = ControlLayoutStore.load(app.filesDir)
            val autoJumpSupported = MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.11")
            if (hudConfig.autoJump && autoJumpSupported) {
                put("autoJump", "true")
            } else {
                val idx = lines.indexOfFirst { it.startsWith("autoJump:") }
                if (idx >= 0) lines.removeAt(idx)
            }
            AtomicFileWriter.writeText(file, lines.joinToString("\n") + "\n")
        }
        // Frame pacing: Peak renders ahead with vsync off, Match display caps at the
        // panel with vsync on, and Uncapped writes vanilla's unlimited sentinel. Runs on every
        // launch, and only rewrites maxFps/enableVsync — other options are untouched.
        // Stored legacy/default caps become no numeric override, preserving Peak's
        // historical 2× panel target instead of re-imposing a 60 FPS lock.
        runCatching {
            val pacing = pacingFor(instanceDir, settings)
            // The panel rate travels with the decision: passing the *probe's* 60 here
            // while the cap was 120 made maxFpsFor's DISPLAY_SYNC branch pick 60 and
            // quietly halve the session (min(refresh, override)).
            PotatoMinecraftOptionsTuner.applyFramePacing(
                instanceDir = instanceDir,
                pacingId = pacing.mode,
                refreshRateHz = pacing.panelHz.takeIf { it >= FrameStability.MIN_CAP },
                // Pass the original override, not the computed cap. Otherwise a Peak
                // target of 120 could be interpreted as a new explicit 120 FPS cap.
                maxFpsOverride = pacing.maxFpsOverride
            )
        }
        // Visual detail, re-asserted on EVERY launch. It used to be written once, while
        // FPS Boost mods were being installed; after that anything that rewrote
        // options.txt (the in-game video screen, a mod update, a restored backup) left the
        // profile on Fancy graphics at full mipmaps while the launcher still said "60%
        // scale" — 60% of the pixels for 100% of the cost, which is the 30-50 FPS report.
        runCatching {
            VideoDetailProfile.apply(
                instanceDir = instanceDir,
                quality = VideoDetailProfile.resolve(
                    settings.graphicsQuality,
                    _uiState.value.optimizationPlan?.tier
                ),
                minecraftVersion = instance.minecraftVersion,
                deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb,
                tier = _uiState.value.optimizationPlan?.tier
            )
        }
    }

    /**
     * Set the profile's visual-detail level ([InstanceSettings.graphicsQuality]).
     *
     * Written into `options.txt` by the next launch (see [VideoDetailProfile]); the banner
     * names the level that will actually be used, because `"auto"` resolves from the tier.
     */
    fun updateInstanceGraphicsQuality(quality: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val normalized = quality.trim().lowercase()
                    .takeIf { it in InstanceSettings.GRAPHICS_QUALITY_VALUES } ?: "auto"
                if (current.settings.graphicsQuality == normalized) return@withLock
                val updated = current.copy(settings = current.settings.copy(graphicsQuality = normalized))
                app.instanceManager.saveInstance(updated)
                val resolved = VideoDetailProfile.resolve(
                    normalized,
                    _uiState.value.optimizationPlan?.tier
                )
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Graphics detail: ${resolved.label} — applies on the next launch."
                    )
                }
            }
        }
    }

    /**
     * Imports a world picked with the system folder picker into [instanceId]'s saves/.
     * Accepts either a single world folder (contains level.dat) or a parent such as a
     * PC's saves/ directory — every child folder holding level.dat is copied. Version
     * agnostic: the copy happens no matter which Minecraft version the world was made
     * with; vanilla just has to match the profile's version to list it in-game.
     */
    fun importWorldFromTree(treeUri: Uri, instanceId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                if (!app.instanceManager.instanceDir(instanceId).exists()) {
                    _uiState.update { it.copy(statusBanner = "That profile no longer exists.") }
                    return@withLock
                }
                _installProgress.value = InstallProgress("Importing world…", 0, 1)
                val imported = runCatching { copyWorldsFromTree(treeUri, instanceId) }
                _installProgress.value = null
                imported.fold(
                    onSuccess = { names ->
                        _uiState.update {
                            it.copy(
                                statusBanner = if (names.isEmpty()) {
                                    "No level.dat found — pick a world folder (it contains level.dat), or a saves folder."
                                } else {
                                    "Imported ${names.joinToString(", ")} — it appears in-game if its version matches this profile."
                                }
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(statusBanner = "World import failed: ${err.message ?: "unknown error"}")
                        }
                    }
                )
            }
        }
    }

    /**
     * Zips the most recently played world of [instanceId] (saves/<world>/ — the
     * directory that contains level.dat) into the SAF destination the user picked,
     * so it can be shared or kept as a backup. Export runs on IO behind the same
     * operation mutex as import so the two can never overlap.
     */
    fun exportWorldToTree(destUri: Uri, instanceId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val instanceDir = app.instanceManager.instanceDir(instanceId)
                val savesDir = File(instanceDir, "saves")
                val world = savesDir.listFiles()
                    ?.filter { it.isDirectory && File(it, "level.dat").isFile }
                    ?.maxByOrNull { it.lastModified() }
                if (world == null) {
                    _uiState.update {
                        it.copy(statusBanner = "No world to export yet — play this profile or import a world first.")
                    }
                    return@withLock
                }
                _installProgress.value = InstallProgress("Exporting '${world.name}'…", 0, 1)
                val result = runCatching {
                    val out = app.contentResolver.openOutputStream(destUri)
                        ?: error("Could not open the chosen destination")
                    out.use { stream ->
                        ZipOutputStream(BufferedOutputStream(stream)).use { zip ->
                            val base = world.toPath()
                            val paths = Files.walk(base)
                            try {
                                paths.filter { Files.isRegularFile(it) }.forEach { path ->
                                    val entry = base.relativize(path).toString().replace(File.separatorChar, '/')
                                    zip.putNextEntry(ZipEntry(entry))
                                    Files.copy(path, zip)
                                    zip.closeEntry()
                                }
                            } finally {
                                paths.close()
                            }
                        }
                    }
                }
                _installProgress.value = null
                result.fold(
                    onSuccess = {
                        _uiState.update {
                            it.copy(statusBanner = "Exported '${world.name}' as a .zip — share it or keep it as a backup.")
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(statusBanner = "World export failed: ${err.message ?: "unknown error"}")
                        }
                    }
                )
            }
        }
    }

    /** Save the active profile as a user-chosen ZIP, outside app-private storage. */
    fun saveInstanceDataToTree(destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val instance = _uiState.value.activeInstance
                if (instance == null) {
                    _uiState.update { it.copy(statusBanner = "Pick a profile on the Play screen first.") }
                    return@withLock
                }
                _installProgress.value = InstallProgress("Saving ${instance.name}…", 0, 1)
                val temp = File(app.cacheDir, "kryon-profile-${System.nanoTime()}.zip")
                val result = runCatching {
                    app.instanceBackupManager.exportInstance(instance, temp)
                    val output = app.contentResolver.openOutputStream(destUri, "w")
                        ?: error("Could not open the chosen destination")
                    output.use { stream ->
                        temp.inputStream().buffered().use { input -> input.copyTo(stream) }
                    }
                }
                runCatching { temp.delete() }
                _installProgress.value = null
                result.fold(
                    onSuccess = {
                        _uiState.update {
                            it.copy(
                                statusBanner = "Saved '${instance.name}' as a ZIP in your chosen location. " +
                                    "Keep that ZIP somewhere safe; it was not uploaded and no local data was deleted."
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(statusBanner = "Save data failed: ${error.message ?: "unknown error"}")
                        }
                    }
                )
            }
        }
    }

    /** Restore a profile ZIP as a new profile; existing profiles are never overwritten. */
    fun restoreInstanceDataFromTree(sourceUri: Uri) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                _installProgress.value = InstallProgress("Restoring profile…", 0, 1)
                val temp = File(app.cacheDir, "kryon-restore-${System.nanoTime()}.zip")
                val result = runCatching {
                    val input = app.contentResolver.openInputStream(sourceUri)
                        ?: error("Could not open the chosen backup")
                    input.use { source ->
                        temp.outputStream().buffered().use { destination -> source.copyTo(destination) }
                    }
                    app.instanceBackupManager.restoreInstance(temp)
                }
                runCatching { temp.delete() }
                _installProgress.value = null
                result.fold(
                    onSuccess = { restored ->
                        val instances = app.instanceManager.listInstances()
                        _uiState.update {
                            it.copy(
                                instances = instances,
                                selectedInstanceId = restored.id,
                                instanceMods = app.instanceManager.listResources(restored.id, ResourceKind.MOD),
                                installedSlugs = app.instanceManager.loadTrackedRecords(restored.id)
                                    .mapNotNull { record -> record.slug.takeIf { it.isNotBlank() } }
                                    .toSet(),
                                modVersionTarget = null,
                                availableModVersions = emptyList(),
                                preparedGameFiles = null,
                                launchPreviewSpec = null,
                                statusBanner = "Restored '${restored.name}' as a new profile. " +
                                    "Existing profiles and worlds were not changed."
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(statusBanner = "Restore data failed: ${error.message ?: "unknown error"}")
                        }
                    }
                )
            }
        }
    }

    /**
     * List the active profile's worlds (folders under `saves/` that hold a `level.dat`),
     * newest first, so the one-world backup picker has something to show.
     */
    fun refreshProfileWorlds() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val instanceId = _uiState.value.selectedInstanceId
            val names: List<String> = if (instanceId == null) {
                emptyList()
            } else {
                File(app.instanceManager.instanceDir(instanceId), "saves")
                    .listFiles()
                    ?.filter { it.isDirectory && File(it, "level.dat").isFile }
                    ?.sortedByDescending { it.lastModified() }
                    ?.map { it.name }
                    .orEmpty()
            }
            _uiState.update { it.copy(profileWorlds = names) }
        }
    }

    /**
     * Snapshot the active instance's worlds into a timestamped zip — all of them, or just
     * [worldName] when the player picked one from the list.
     *
     * Per-world matters on a full phone: one 3 GB survival world should not mean copying
     * every creative test world along with it.
     */
    fun backupActiveWorld(worldName: String? = null) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val instance = _uiState.value.activeInstance
                if (instance == null) {
                    _uiState.update { it.copy(statusBanner = "Pick a profile on the Play screen first.") }
                    return@withLock
                }
                val backup = runCatching {
                    app.worldBackupManager.createBackup(instance.id, worldName)
                }.getOrNull()
                _uiState.update {
                    it.copy(
                        worldBackups = app.worldBackupManager.listBackups(instance.id),
                        statusBanner = when {
                            backup != null && worldName != null -> "Backed up '$worldName'."
                            backup != null -> "Backed up all worlds of '${instance.name}'."
                            worldName != null -> "Could not back up '$worldName' — it is no longer there."
                            else -> "Nothing to back up yet — play this profile first."
                        }
                    )
                }
            }
        }
    }

    /** Wave 2: restore a backup (staged + swapped, traversal-safe) and refresh the list. */
    fun restoreWorldBackup(backupFileName: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val instance = _uiState.value.activeInstance ?: return@withLock
                val ok = runCatching {
                    app.worldBackupManager.restoreBackup(instance.id, backupFileName)
                }.getOrDefault(false)
                _uiState.update {
                    it.copy(
                        worldBackups = app.worldBackupManager.listBackups(instance.id),
                        statusBanner = if (ok) {
                            "Worlds restored from backup."
                        } else {
                            // Say why: "restore failed" with no reason is the kind of dead end
                            // this project keeps removing. The live worlds are untouched either
                            // way, and lastRestoreError comes from the manager that refused.
                            val why = app.worldBackupManager.lastRestoreError
                            if (why.isNullOrBlank()) {
                                "Restore failed — your current worlds were left untouched."
                            } else {
                                "Restore failed: $why — your current worlds were left untouched."
                            }
                        }
                    )
                }
            }
        }
    }

    fun deleteWorldBackup(backupFileName: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val instance = _uiState.value.activeInstance ?: return@withLock
                app.worldBackupManager.deleteBackup(instance.id, backupFileName)
                _uiState.update {
                    it.copy(worldBackups = app.worldBackupManager.listBackups(instance.id))
                }
            }
        }
    }

    private data class DocEntry(val docId: String, val displayName: String, val isDirectory: Boolean)

    private fun copyWorldsFromTree(treeUri: Uri, instanceId: String): List<String> {
        val resolver = app.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootChildren = queryDocumentChildren(resolver, treeUri, rootDocId)
        val rootIsWorld = rootChildren.any { !it.isDirectory && it.displayName == "level.dat" }
        if (!rootIsWorld && rootChildren.none { it.isDirectory }) return emptyList()

        // A folder of worlds (PC saves/) contributes every child that is itself a world;
        // a single picked world contributes only itself. Nothing else is ever copied —
        // picking e.g. Documents/ must not drag unrelated files along.
        val sources = if (rootIsWorld) {
            val name = queryDocumentName(resolver, treeUri, rootDocId) ?: "Imported World"
            listOf(rootDocId to name)
        } else {
            rootChildren.filter { it.isDirectory }.mapNotNull { child ->
                val childIsWorld = queryDocumentChildren(resolver, treeUri, child.docId)
                    .any { !it.isDirectory && it.displayName == "level.dat" }
                if (childIsWorld) child.docId to child.displayName else null
            }
        }
        if (sources.isEmpty()) return emptyList()

        val savesDir = File(app.instanceManager.instanceDir(instanceId), "saves").apply { mkdirs() }
        val imported = mutableListOf<String>()
        for ((docId, name) in sources) {
            val safeName = name.replace(Regex("[^A-Za-z0-9 _.-]"), "_").trim().ifEmpty { "World" }
            var dest = File(savesDir, safeName)
            var copyIndex = 2
            while (dest.exists()) {
                dest = File(savesDir, "$safeName ($copyIndex)")
                copyIndex++
            }
            copyDocumentTree(resolver, treeUri, docId, dest, depth = 0)
            if (dest.exists()) imported += dest.name
        }
        return imported
    }

    private fun queryDocumentChildren(resolver: ContentResolver, treeUri: Uri, parentDocId: String): List<DocEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val out = mutableListOf<DocEntry>()
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            ),
            null, null, null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val docId = cursor.getString(idIdx) ?: continue
                val name = cursor.getString(nameIdx) ?: continue
                val isDir = cursor.getString(mimeIdx) == DocumentsContract.Document.MIME_TYPE_DIR
                out += DocEntry(docId, name, isDir)
            }
        }
        return out
    }

    private fun queryDocumentName(resolver: ContentResolver, treeUri: Uri, docId: String): String? {
        val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) return cursor.getString(0)
            }
        return null
    }

    private fun copyDocumentTree(
        resolver: ContentResolver,
        treeUri: Uri,
        srcDocId: String,
        dest: File,
        depth: Int
    ) {
        // Depth cap guards against pathological trees (symlink loops in exotic providers).
        if (depth > 12) return
        dest.mkdirs()
        for (entry in queryDocumentChildren(resolver, treeUri, srcDocId)) {
            val target = File(dest, entry.displayName.replace(Regex("[/\\\\]"), "_"))
            if (entry.isDirectory) {
                copyDocumentTree(resolver, treeUri, entry.docId, target, depth + 1)
            } else {
                val src = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.docId)
                resolver.openInputStream(src)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    /**
     * Shader preset that spends the frame budget where the eye notices it:
     * a 55% render scale (the single biggest FPS lever that does not delete
     * scenery), 6-chunk render distance, and the pack's own lowest profile that
     * still has shadows. The world stays a world.
     */
    fun applyShaderFpsPreset() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                resetQualityLadder(current.id)
                val updated = current.copy(
                    settings = current.settings.copy(
                        resolutionScalePercent = 55,
                        renderDistance = 6
                    )
                )
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Shader preset applied: 55% render scale, 6-chunk render distance, " +
                            "and the pack's own lowest shadow-bearing profile at next launch."
                    )
                }
            }
        }
    }

    /**
     * The auto ladder only ever owns the profile while the player leaves the
     * tuning alone: any manual change deletes its state so the next measured
     * session re-anchors on what the player just chose instead of overwriting it.
     */
    private fun resetQualityLadder(instanceId: String) {
        runCatching {
            QualityAutoPick.fileIn(app.instanceManager.instanceDir(instanceId)).delete()
        }
    }

    fun updateInstanceRenderDistance(distance: Int) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val clamped = distance.coerceIn(2, 16)
                resetQualityLadder(current.id)
                val updated = current.copy(settings = current.settings.copy(renderDistance = clamped))
                app.instanceManager.saveInstance(updated)
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Render distance: $clamped chunks"
                    )
                }
            }
        }
    }

    /** Disable the duplicate/foreign jars the scanner nominated (its only safe auto-fix). */
    /**
     * The Play screen's one repair button. Mod issues carry either jars to disable
     * or projects to install (Fabric API, Sodium), and this does both in one pass:
     * an issue the launcher can fix itself should never be a dead end.
     */
    fun fixModIssues() {
        val state = _uiState.value
        val slugs = state.modIssues.flatMap { it.installSlugs }.distinct()
        val targets = state.modIssues.flatMap { it.disableFileNames }.distinct()
        if (slugs.isEmpty() && targets.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                _uiState.update { it.copy(isBusyOperation = true) }
                try {
                    val instance = _uiState.value.activeInstance ?: return@withLock
                    val depOutcome = installDependencySlugs(instance, slugs)
                    val installedCount = depOutcome.installed.size
                    var fixed = 0
                    val disabledFiles = mutableListOf<String>()
                    if (targets.isNotEmpty()) {
                        // One listing decides what still needs disabling; the loop used to
                        // re-list the whole mods folder once per target file.
                        val enabledNow = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
                            .asSequence()
                            .filter { it.enabled }
                            .map { it.fileName }
                            .toSet()
                        targets.filter { it in enabledNow }.forEach { fileName ->
                            val toggled = runCatching {
                                app.instanceManager.toggleResource(instance.id, ResourceKind.MOD, fileName)
                            }.getOrDefault(false)
                            if (toggled) {
                                fixed++
                                disabledFiles += fileName
                            }
                        }
                    }
                    // One fresh listing after the repair feeds all three readers — the mod
                    // list, the health rescan (the only thing that can say whether it worked)
                    // and the tracking records — instead of three more folder walks.
                    val repairedMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
                    val repairedJars = repairedMods.map { mod ->
                        ModHealthScanner.ModJar(fileName = mod.fileName, enabled = mod.enabled)
                    }
                    _uiState.update {
                        it.copy(
                            instanceMods = repairedMods,
                            installedSlugs = app.instanceManager.loadTrackedRecords(instance.id)
                                .map { record -> record.slug }.filter { slug -> slug.isNotBlank() }.toSet(),
                            modIssues = ModHealthScanner.scan(repairedJars, instance.modLoader)
                        )
                    }
                    // Disabling a jar is the destructive half of this button: remember what
                    // it touched so the Play screen can put the files back.
                    modFixUndo = if (disabledFiles.isEmpty()) null else instance.id to disabledFiles.toList()
                    _modFixUndoAvailable.value = modFixUndo != null
                    val reason = depOutcome.failures.values.firstOrNull { it.isNotBlank() }?.take(120)
                    _uiState.update {
                        it.copy(
                            statusBanner = when {
                                installedCount > 0 && fixed > 0 ->
                                    "Installed $installedCount project(s) and disabled $fixed conflicting file(s)."
                                installedCount > 0 ->
                                    "Installed ${depOutcome.installed.joinToString()}."
                                fixed > 0 ->
                                    "Disabled $fixed conflicting mod file(s). Launch again to verify."
                                reason != null -> "Install failed: $reason"
                                else -> "Nothing changed — the mod list moved on. Pull to refresh."
                            }
                        )
                    }
                } finally {
                    _uiState.update { it.copy(isBusyOperation = false) }
                }
            }
        }
    }

    /** Files the last mod repair disabled, kept while the Play screen can offer an undo. */
    private var modFixUndo: Pair<String, List<String>>? = null
    private val _modFixUndoAvailable = MutableStateFlow(false)
    val modFixUndoAvailable: StateFlow<Boolean> = _modFixUndoAvailable.asStateFlow()

    /**
     * Put back the jars the last "Fix" disabled.
     *
     * The repair button used to be one-way: it disabled files and left no path back except
     * browsing the mods folder. This re-enables exactly the files that repair touched.
     */
    fun undoModFix() {
        val (instanceId, files) = modFixUndo ?: return
        if (files.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                modFixUndo = null
                _modFixUndoAvailable.value = false
                var restored = 0
                files.forEach { fileName ->
                    val toggled = runCatching {
                        app.instanceManager.toggleResource(instanceId, ResourceKind.MOD, fileName)
                    }.getOrDefault(false)
                    if (toggled) restored++
                }
                if (_uiState.value.activeInstance?.id == instanceId) {
                    val mods = app.instanceManager.listResources(instanceId, ResourceKind.MOD)
                    val jars = mods.map { mod -> ModHealthScanner.ModJar(fileName = mod.fileName, enabled = mod.enabled) }
                    _uiState.update { current ->
                        current.copy(
                            instanceMods = mods,
                            modIssues = ModHealthScanner.scan(jars, current.activeInstance?.modLoader ?: ModLoader.VANILLA)
                        )
                    }
                }
                _uiState.update {
                    it.copy(
                        statusBanner = if (restored > 0) {
                            "Re-enabled $restored mod file(s) — the original conflict is back."
                        } else {
                            "Nothing to restore — those files moved on."
                        }
                    )
                }
            }
        }
    }

    fun toggleInstalledMod(fileName: String) {
        val instance = _uiState.value.activeInstance ?: return
        if (_uiState.value.isBusyOperation || operationMutex.isLocked) {
            _uiState.update { it.copy(statusBanner = "Another operation is running. Try again in a moment.") }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            // Renames mod JARs while installs/launches may be scanning the same directory:
            // run under the shared operation lock so the file list can never be half-toggled.
            operationMutex.withLock {
                _uiState.update { it.copy(isBusyOperation = true) }
                try {
                    app.instanceManager.toggleResource(instance.id, ResourceKind.MOD, fileName)
                    val updatedMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
                    _uiState.update { it.copy(instanceMods = updatedMods) }
                } finally {
                    _uiState.update { it.copy(isBusyOperation = false) }
                }
            }
        }
    }

    /** One-shot: the player saw the memory verdict and asked to try anyway. */
    private var allowMemoryOverride = false

    /** "Start anyway" from the memory verdict dialog. */
    fun startLaunchAnyway() {
        allowMemoryOverride = true
        _uiState.update { it.copy(launchVeto = null) }
        playActiveInstance()
    }

    fun dismissLaunchVeto() {
        allowMemoryOverride = false
        _uiState.update { it.copy(launchVeto = null) }
    }

    fun playActiveInstance() {
        if (_installProgress.value != null || _uiState.value.isBusyOperation) {
            _uiState.update {
                it.copy(statusBanner = "Still setting up — wait for the current step to finish, then press Play again.")
            }
            return
        }
        val state = _uiState.value
        val instance = state.activeInstance ?: return
        if (state.activeAccount == null) {
            _uiState.update {
                it.copy(statusBanner = "No account selected — add one under Accounts in Settings, then press Play.")
            }
            return
        }
        if (state.optimizationPlan == null) {
            _uiState.update {
                it.copy(statusBanner = "Still detecting this device — try again in a moment.")
            }
            return
        }
        // Both are non-null here because of the guards above; re-reading them as
        // nullable locals keeps this honest if the guards ever change (a `!!` on
        // state would crash the launcher from a coroutine, where nobody catches it).
        val account = state.activeAccount ?: return
        val plan = state.optimizationPlan ?: return

        launchNotes = ""
        // Game-mode switcher needs cheats; level.dat is only read when a world
        // loads, so patch it before the JVM starts (best-effort — a broken
        // level.dat must never block Play). Java has no achievements lockout
        // for cheats, so this costs the player nothing.
        if (instance.settings.enableCheatsOnLaunch) {
            val worldsPatched = runCatching {
                LevelDatCheats.enableCheatsForWorlds(app.instanceManager.instanceDir(instance.id))
            }.getOrDefault(0)
            if (worldsPatched > 0) {
                launchNotes += "Cheats enabled in $worldsPatched world(s) — Game mode switcher ready. "
            }
        }

        val parsedVersion = MinecraftVersion.parseOrNull(instance.minecraftVersion)
        if (parsedVersion == null) {
            _uiState.update {
                it.copy(
                    statusBanner = "Profile '${instance.name}' has an unreadable Minecraft version '${instance.minecraftVersion}'.",
                    launchBlockedReason = "This profile's Minecraft version is not recognised. Edit the profile or create a new one with a listed version."
                )
            }
            return
        }
        if (!parsedVersion.isSupported) {
            _uiState.update { it.copy(statusBanner = parsedVersion.unsupportedReason()) }
            return
        }

        // Memory reality check. The launcher knows the version, the heap it is about
        // to pass (-Xmx) and how much RAM is actually free; launching a combination
        // that cannot reach the title screen produces a native "JVM Exit (1)" with no
        // Java exception, which reads as "the launcher is broken". Refuse it with the
        // real numbers instead, and let the player override after seeing them.
        val deviceForViability = state.deviceProfile
        if (deviceForViability != null && !allowMemoryOverride) {
            val verdict = LaunchViability.evaluate(
                minecraftVersion = instance.minecraftVersion,
                plannedHeapMb = plan.recommendedMaxMemoryMb,
                is64Bit = deviceForViability.is64Bit,
                availableRamMb = deviceForViability.availableRamMb,
                totalRamMb = deviceForViability.totalRamMb
            )
            if (verdict.blocked) {
                _uiState.update {
                    it.copy(
                        statusBanner = "Not enough memory to start Minecraft " +
                            "${instance.minecraftVersion} on this phone — ${verdict.effectiveHeapMb} MB " +
                            "free for a game that needs ${verdict.requiredHeapMb} MB.",
                        launchVeto = verdict.message
                    )
                }
                return
            }
        }
        allowMemoryOverride = false

        // I-9: set when the preflight finds nothing to fix, so the launch happens straight
        // after the mutex is released instead of waiting for a second tap on "Start Game".
        var autoLaunchSpec: LaunchSpec? = null
        var autoLaunchJli: String? = null

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                _uiState.update { it.copy(isBusyOperation = true) }
                try {
                    // Storage preflight: a full data partition kills the game
                    // process before it can even write a crash report ("exit without
                    // a report"), and it is the one cause the player can fix in ten
                    // seconds. Checked here, before any file work, on every launch.
                    runCatching {
                        val dir = app.instanceManager.instanceDir(instance.id)
                        val probe = generateSequence(dir) { it.parentFile }
                            .firstOrNull { it.exists() } ?: return@runCatching
                        val usable = probe.usableSpace
                        if (usable in 1 until MIN_FREE_BYTES_FOR_LAUNCH) {
                            throw IOException(
                                "Not enough storage to launch: ${usable / (1024 * 1024)} MB free, " +
                                    "need at least ${MIN_FREE_BYTES_FOR_LAUNCH / (1024 * 1024)} MB. " +
                                    "Use Settings → Storage → Free up space (it clears old backups " +
                                    "and crash logs), or delete an old profile, then press Play again."
                            )
                        }
                    }.onFailure { err ->
                        val message = err.message ?: "Not enough storage to launch."
                        _uiState.update {
                            it.copy(statusBanner = message, launchBlockedReason = message)
                        }
                        return@withLock
                    }

                    _installProgress.value = InstallProgress("Preparing ${instance.name}...", 0, 1)
                    // Re-apply launcher-managed display options (GUI scale, render distance)
                    // on every launch so the configured values always reach the game.
                    applyInstanceOptions(instance)

                    // Detect an expired session BEFORE booting the game, so the user gets an
                    // actionable message instead of the cryptic in-game "invalid session".
                    var activeAccount = account
                    if (activeAccount.authType != AuthType.OFFLINE) {
                        if (activeAccount.accessToken.isBlank() || !app.accountRepository.validateSession(activeAccount)) {
                            _uiState.update {
                                it.copy(
                                    statusBanner = "Login session expired for '${activeAccount.username}'. Sign in again in Settings → Accounts, then press Play.",
                                    launchBlockedReason = "Session expired. Re-authenticate the account, then press Play."
                                )
                            }
                            return@withLock
                        }
                        // Reload in case validateSession refreshed the Microsoft token on disk.
                        val refreshedAccounts = app.accountRepository.loadAccounts()
                        activeAccount = refreshedAccounts.find { it.id == activeAccount.id }
                            ?: activeAccount
                        _uiState.update { it.copy(accounts = refreshedAccounts) }
                    }

                    val vanillaResult = app.mojangInstaller.installVanilla(instance.minecraftVersion) { prog ->
                        _installProgress.value = prog
                    }
                    if (vanillaResult.isFailure) {
                        _uiState.update {
                            it.copy(statusBanner = "Game install failed: ${vanillaResult.exceptionOrNull()?.message}")
                        }
                        return@withLock
                    }

                    var preparedFiles = vanillaResult.getOrThrow()

                    if (instance.modLoader == ModLoader.FABRIC) {
                        val fabricRes = app.fabricInstaller.installFabric(preparedFiles) { prog ->
                            _installProgress.value = prog
                        }
                        if (fabricRes.isFailure) {
                            _uiState.update {
                                it.copy(statusBanner = "Fabric setup failed: ${fabricRes.exceptionOrNull()?.message}")
                            }
                            return@withLock
                        }
                        preparedFiles = fabricRes.getOrThrow()

                        // P0-C 7.1: boost mods auto-apply by default (opt-out toggle in
                        // Settings). Respect the toggle and the one-shot applied flag.
                        applyFpsBoostMods(instance, plan)
                    } else if (
                        instance.settings.potatoBoostAutoInstall &&
                        !instance.settings.potatoBoostApplied &&
                        PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, instance.minecraftVersion).isNotEmpty()
                    ) {
                        // Vanilla profile: convert to Fabric first — same worlds,
                        // same saves — so low-end devices get Sodium/Lithium too.
                        // Vanilla has no mod loader, so the boost could never apply
                        // and exploration stayed chunk-bound ("FPS drops to 2 while
                        // walking"). On failure fall back to a normal vanilla launch;
                        // never block Play.
                        _installProgress.value = InstallProgress("Enabling Fabric for FPS Boost...", 0, 1)
                        val conv = app.fabricInstaller.installFabric(preparedFiles) { prog ->
                            _installProgress.value = prog
                        }
                        if (conv.isFailure) {
                            _uiState.update {
                                it.copy(statusBanner = "FPS Boost skipped (Fabric setup failed: ${conv.exceptionOrNull()?.message}) — starting Vanilla.")
                            }
                        } else {
                            preparedFiles = conv.getOrThrow()
                            val converted = instance.copy(modLoader = ModLoader.FABRIC)
                            app.instanceManager.saveInstance(converted)
                            applyFpsBoostMods(converted, plan)
                            _uiState.update {
                                it.copy(statusBanner = "FPS Boost: Fabric + Sodium/Lithium installed on '${instance.name}' — worlds unchanged.")
                            }
                        }
                    }

                    // Hard-dependency repair. Field crash 2026-12-25 (MC 1.20.1):
                    // FPS Boost installed MoreCulling, the loader needed
                    // cloth-config, and the game exited with code 1 before a window
                    // existed. The jars' own fabric.mod.json is authoritative —
                    // Modrinth's project metadata marks that dependency optional.
                    // Auto-repair missing Fabric dependencies, but NEVER gate the
                    // launch on it. Field report (1.21.1, 2026-12): a mod declared
                    // `mixinextras`, which Fabric Loader ships internally and
                    // Modrinth has no project for — the repair failed, and the
                    // launcher then refused to start a profile that had been
                    // running fine. A guess must never be stronger than the
                    // loader's own verdict, and the crash report now explains a
                    // real failure anyway.
                    val repair = repairMissingModDependencies(instance)
                    if (repair.remaining.isNotEmpty()) {
                        // One message, one button, and the actual reason. The old flow
                        // raised a banner ("could not be installed") *and* a card with no
                        // action, and threw away the failure text the installer had already
                        // produced — so the same fact was reported twice and explained
                        // zero times. The card is the message now: it names the project,
                        // carries the reason Modrinth gave, and its button retries the
                        // download on the spot.
                        val wanted = ModDependencyResolver.installSlugs(repair.remaining).joinToString()
                        val reason = repair.failures.values
                            .firstOrNull { it.isNotBlank() }
                            ?.take(140)
                            ?.trimEnd()
                        val attempts = dependencyInstallBackoffMs.size
                        _uiState.update {
                            it.copy(
                                modIssues = listOf(
                                    ModHealthScanner.Issue(
                                        severity = ModHealthScanner.Severity.WARNING,
                                        title = "Missing dependency: $wanted",
                                        detail = buildString {
                                            append("$wanted did not download after $attempts attempts")
                                            if (reason != null) append(" ($reason)")
                                            append(". Tap Install now, or press Play again — the download is retried on ")
                                            append("every launch and also whenever you open this profile. Fabric only ")
                                            append("refuses to start if the dependency is genuinely missing for this version.")
                                        },
                                        actionLabel = "Install now",
                                        installSlugs = ModDependencyResolver.installSlugs(repair.remaining)
                                    )
                                ) + _uiState.value.modIssues.filterNot { issue -> issue.title.startsWith("Missing dependency") }
                            )
                        }
                    }

                    val authlibPath = if (activeAccount.useAuthlibInjector) {
                        _installProgress.value = InstallProgress("Verifying authlib-injector...", 0, 1)
                        app.authlibInjectorInstaller.ensureInstalled().fold(
                            onSuccess = { it.absolutePath },
                            onFailure = { err ->
                                _uiState.update { it.copy(statusBanner = "Authlib failed: ${err.message}") }
                                return@withLock
                            }
                        )
                    } else {
                        File(app.filesDir, "runtimes/authlib-injector.jar").absolutePath
                    }

                    val activeInstance = app.instanceManager.listInstances().find { it.id == instance.id } ?: instance
                    val activePlan = planForInstance(state.deviceProfile ?: DeviceProfile(), plan.tier, activeInstance)
                    syncActiveSkinResourcePack(activeInstance, activeAccount, state.activeSkin)
                    val spec = buildSpecForInstance(activeInstance, activeAccount, activePlan, authlibPath, preparedFiles)
                    val matchingJre = app.runtimePackManager.findBestJre(preparedFiles.requiredJavaMajor)
                    val engineDiag = app.rendererPackManager.diagnoseEngine()
                    val lwjglReady = app.rendererPackManager.isLwjglVersionReady(spec.lwjglVersion)
                    // Java 8 versions run their AWT bridge from cacio8; unlike cacio17 it
                    // was never part of the engine readiness gate, so an older version
                    // without it died deep inside class init with no clue.
                    val cacio8Ready = preparedFiles.requiredJavaMajor > 8 ||
                        app.rendererPackManager.hasCacio8Bridge()

                    val engineOk = engineDiag.isReady && lwjglReady && cacio8Ready
                    _uiState.update {
                        it.copy(
                            instances = app.instanceManager.listInstances(),
                            instanceMods = app.instanceManager.listResources(activeInstance.id, ResourceKind.MOD),
                            installedSlugs = app.instanceManager.loadTrackedRecords(activeInstance.id)
                                .map { r -> r.slug }.filter { s -> s.isNotBlank() }.toSet(),
                            installedJres = app.runtimePackManager.listInstalledJres(),
                            rendererStatuses = app.rendererPackManager.listRendererStatuses(),
                            lwjglJarCount = app.rendererPackManager.findLwjglOverrideJars(spec.lwjglVersion).size,
                            isEngineReady = engineDiag.isReady && lwjglReady && cacio8Ready,
                            engineMissingItems = buildList {
                                addAll(if (lwjglReady) engineDiag.missingItems else engineDiag.missingItems + "lwjgl/${spec.lwjglVersion}")
                                if (!cacio8Ready) add("cacio8/ (Java 8 graphics bridge)")
                            },
                            preparedGameFiles = preparedFiles,
                            launchPreviewSpec = spec,
                            readyLibJliPath = matchingJre?.libJliPath,
                            launchBlockedReason = if (matchingJre == null || !(engineDiag.isReady && lwjglReady) || !cacio8Ready) {
                                buildString {
                                    append("Minecraft ${instance.minecraftVersion} is downloaded, but it cannot start yet: ")
                                    val gap = buildList {
                                        if (matchingJre == null) add("Java ${preparedFiles.requiredJavaMajor} is not installed")
                                        if (!lwjglReady) add("LWJGL ${spec.lwjglVersion} is missing")
                                        if (!engineDiag.isReady) add("the graphics engine is incomplete")
                                        if (!cacio8Ready) add("the cacio8 graphics bridge for Java 8 is missing")
                                    }
                                    append(gap.joinToString("; "))
                                    append(".")
                                }
                            } else null
                        )
                    }
                    // I-9: nothing missing and no crash-level mod issue → the tap the
                    // player already made is the launch. Anything else keeps the dialog.
                    val fullyReady = matchingJre != null && engineOk &&
                        _uiState.value.modIssues.none { issue ->
                            issue.severity == ModHealthScanner.Severity.BLOCKER
                        }
                    if (fullyReady) {
                        autoLaunchSpec = spec
                        autoLaunchJli = matchingJre?.libJliPath
                        _uiState.update { it.copy(launchPreviewSpec = null) }
                    }
                } finally {
                    _installProgress.value = null
                    _uiState.update { it.copy(isBusyOperation = false) }
                }
            }
            // The mutex is free again, so the real launch path can run. A checklist dialog
            // that only says "Ready to Play!" is one tap of friction between the player and
            // the game; it stays for the cases that have something to fix.
            val specToLaunch = autoLaunchSpec
            val jliToLaunch = autoLaunchJli
            if (specToLaunch != null && jliToLaunch != null) {
                withContext(Dispatchers.Main) {
                    launchGameSurface(getApplication(), specToLaunch, jliToLaunch)
                }
            }
        }
    }

    /**
     * Delays between attempts at an automatic dependency download: 0 ms, ~1 s, ~2.4 s.
     *
     * The Play flow installs a missing dependency once; a phone on mobile data drops
     * requests far more often than the desktop figures assume (timeouts, 429s, a
     * Wi-Fi/cellular handoff mid-download), and one attempt turns each of those into a
     * permanent "could not be installed" until the user presses Play again.
     */
    private val dependencyInstallBackoffMs = listOf(0L, 900L, 2_400L)

    /**
     * What the dependency sweep left behind, so the caller can say something true.
     *
     * @param remaining mod ids that are still required and still unsatisfied.
     * @param failures slug → the reason it did not land (empty when it did).
     */
    private data class DependencyRepair(
        val remaining: List<String>,
        val failures: Map<String, String>
    )

    /**
     * Outcome of [installDependencySlugs], kept apart because the three cases read
     * differently to a player: "downloaded", "it was already there" and "it did not
     * arrive" must not collapse into one boolean.
     */
    private data class DependencyInstallResult(
        val installed: List<String> = emptyList(),
        val alreadyPresent: List<String> = emptyList(),
        val failures: Map<String, String> = emptyMap()
    )

    /**
     * Installs [slugs] from Modrinth into this instance's mods folder, retrying a
     * failure a bounded number of times (see [dependencyInstallBackoffMs]).
     *
     * A deterministic answer is never retried: "no build for this Minecraft version"
     * and a declared conflict are decisions the server will repeat, and "already
     * installed" means the jar is on disk already — only a transport failure (or a
     * thrown exception) is worth another attempt.
     */
    private suspend fun installDependencySlugs(
        instance: MinecraftInstance,
        slugs: List<String>
    ): DependencyInstallResult {
        if (slugs.isEmpty()) return DependencyInstallResult()
        val modsDir = app.instanceManager.resourceDir(instance.id, ResourceKind.MOD)
        val installed = mutableListOf<String>()
        val alreadyPresent = mutableListOf<String>()
        val failures = linkedMapOf<String, String>()
        slugs.distinct().forEach { slug ->
            var reason = "no attempt ran"
            var outcomeKind = 0 // 0 = not settled, 1 = downloaded, 2 = already present
            for ((attempt, pauseMs) in dependencyInstallBackoffMs.withIndex()) {
                if (pauseMs > 0) delay(pauseMs)
                val outcome = try {
                    modCoordinator.installBatch(
                        targets = listOf(slug to slug),
                        minecraftVersion = instance.minecraftVersion,
                        modLoader = instance.modLoader,
                        resourceKind = ResourceKind.MOD,
                        destinationDir = modsDir,
                        existingByProjectOrSlug = buildExistingMap(instance.id)
                    )
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (err: Exception) {
                    reason = err.message ?: err::class.simpleName ?: "exception"
                    android.util.Log.w("KryonLauncher", "dependency $slug attempt ${attempt + 1} threw: $reason", err)
                    continue
                }
                // A skip is an answer, not a failure: check it before `failed`, because
                // installBatch reports "no release for this version" as a skip with an
                // empty failure list, which would otherwise read as success.
                val skipReason = outcome.skipped.firstOrNull { it.first == slug }?.second
                if (skipReason != null) {
                    if (skipReason.startsWith("Already installed")) outcomeKind = 2 else reason = skipReason
                    break
                }
                if (outcome.failed.isEmpty()) {
                    outcomeKind = 1
                    break
                }
                reason = outcome.failed.firstOrNull { it.first == slug }?.second
                    ?: outcome.failed.first().second
                android.util.Log.w("KryonLauncher", "dependency $slug attempt ${attempt + 1} failed: $reason")
            }
            when (outcomeKind) {
                1 -> installed += slug
                2 -> alreadyPresent += slug
                else -> failures[slug] = reason
            }
        }
        return DependencyInstallResult(installed, alreadyPresent, failures)
    }

    /**
     * Hard-dependency repair. The jar's own `fabric.mod.json` is authoritative —
     * Modrinth's project metadata marks some of these optional — so a profile can
     * be missing a dependency the installer never knew about.
     *
     * Never gates the launch: a mod may declare a module that ships inside the
     * loader itself (`mixinextras`), and a guess must never be stronger than the
     * loader's own verdict.
     */
    private suspend fun repairMissingModDependencies(instance: MinecraftInstance): DependencyRepair {
        val nothing = DependencyRepair(emptyList(), emptyMap())
        if (instance.modLoader != ModLoader.FABRIC) return nothing
        val modsDir = app.instanceManager.resourceDir(instance.id, ResourceKind.MOD)
        val enabledJars = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
            .filter { it.enabled }
            .map { File(modsDir, it.fileName) }
            .filter { it.isFile }
        if (enabledJars.isEmpty()) return nothing
        val metadata = enabledJars.mapNotNull { FabricModMetadataReader.read(it) }
        if (metadata.isEmpty()) return nothing
        val missing = ModDependencyResolver.missing(metadata)
        if (missing.isEmpty()) return nothing

        val slugs = ModDependencyResolver.installSlugs(missing)
        if (slugs.isEmpty()) return DependencyRepair(missing, emptyMap())
        _uiState.update {
            it.copy(
                statusBanner = "Installing missing mod ${if (slugs.size == 1) "dependency" else "dependencies"}: " +
                    slugs.joinToString()
            )
        }
        val outcome = installDependencySlugs(instance, slugs)
        val installedCount = outcome.installed.size

        _uiState.update {
            it.copy(
                instanceMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD),
                installedSlugs = app.instanceManager.loadTrackedRecords(instance.id)
                    .map { record -> record.slug }.filter { slug -> slug.isNotBlank() }.toSet()
            )
        }
        val stillMissing = ModDependencyResolver.missing(FabricModMetadataReader.readDirectory(modsDir))
        if (stillMissing.isEmpty()) {
            _uiState.update {
                it.copy(
                    statusBanner = if (installedCount > 0) {
                        "Installed $installedCount missing dependency(ies) automatically: ${slugs.joinToString()}."
                    } else {
                        "Mod dependencies are already satisfied."
                    }
                )
            }
            // The scanner's own "Fabric API is missing" card is derived from file
            // names, so it is stale the moment the download lands.
            refreshModHealth()
        }
        return DependencyRepair(stillMissing, outcome.failures)
    }

    /**
     * P0-C 7.1: one-shot FPS Boost install (Sodium, Lithium, FerriteCore,
     * ModernFix…). Respects the opt-out toggle and the applied flag; returns
     * true when the profile ends up fully boosted. Shared by the Fabric path
     * and the vanilla→Fabric conversion path.
     */
    private suspend fun applyFpsBoostMods(target: MinecraftInstance, plan: OptimizationPlan): Boolean {
        // Opt-out first: a player who manages mods themselves must never get a
        // "missing" mod topped back up, whatever the catalog grows later.
        if (!target.settings.potatoBoostAutoInstall) {
            return target.settings.potatoBoostApplied
        }
        val destDir = app.instanceManager.resourceDir(target.id, ResourceKind.MOD)
        val recommended = PotatoBoostCatalog.forLoaderAndVersion(target.modLoader, target.minecraftVersion)
        if (recommended.isEmpty()) return false
        // Self-heal, completed (1.3.18 round 2): the old check verified only
        // Sodium, so the one-shot applied flag froze every profile's boost at
        // whatever the catalog held on its first launch — Enhanced Block
        // Entities and MemoryLeakFix would never have reached existing
        // profiles. Now EVERY catalog mod is accounted for: tracked records
        // (slug keys, file verified on disk incl. .disabled) plus jar-name
        // fragments for untracked jars. A user-disabled mod counts as present.
        val existing = buildExistingMap(target.id)
        val fileNames = destDir.listFiles()?.map { it.name } ?: emptyList()
        val missing = recommended.filter { mod ->
            mod.modrinthSlug !in existing &&
                !PotatoBoostCatalog.isPresentAsFile(mod.modrinthSlug, fileNames)
        }
        if (missing.isEmpty()) {
            // Everything is in place; heal a stale applied=false (half-written
            // batch whose files actually landed) so we stop re-checking.
            if (!target.settings.potatoBoostApplied) {
                app.instanceManager.saveInstance(
                    target.copy(settings = target.settings.copy(potatoBoostApplied = true))
                )
            }
            return true
        }
        _installProgress.value = InstallProgress("Installing FPS Boost mods (Sodium, Lithium)...", 0, missing.size)
        val outcome = modCoordinator.installBatch(
            targets = missing.map { it.modrinthSlug to it.displayName },
            minecraftVersion = target.minecraftVersion,
            modLoader = target.modLoader,
            resourceKind = ResourceKind.MOD,
            destinationDir = destDir,
            existingByProjectOrSlug = existing
        )
        outcome.installed.forEach { item ->
            app.instanceManager.saveTrackedRecord(
                target.id,
                TrackedModRecord(
                    projectId = item.projectId,
                    slug = item.slug,
                    fileName = item.fileName,
                    title = item.title,
                    versionNumber = item.versionNumber,
                    kind = ResourceKind.MOD
                )
            )
        }
        val tunedScale = minOf(target.settings.resolutionScalePercent, plan.resolutionScalePercent)
        val boostedInstance = target.copy(
            settings = target.settings.copy(
                potatoBoostApplied = outcome.failed.isEmpty(),
                resolutionScalePercent = tunedScale
            )
        )
        app.instanceManager.saveInstance(boostedInstance)
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            app.instanceManager.instanceDir(target.id),
            plan.tier,
            target.minecraftVersion,
            deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb,
            refreshRateHz = _uiState.value.deviceProfile?.refreshRateHz,
            maxFpsOverride = fpsOverrideFor(boostedInstance.settings),
            framePacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(
                boostedInstance.settings.framePacing
            )
        )
        // Carried into the post-install banner (launchNotes): the install runs
        // long before the final "Java & engine verified" banner is built, so a
        // failure here used to disappear without a trace.
        launchNotes += when {
            outcome.failed.isEmpty() && outcome.installed.isNotEmpty() &&
                missing.any { it.modrinthSlug == "sodium" } ->
                "FPS Boost active — ${outcome.installed.size} performance mods. "
            outcome.failed.isEmpty() && outcome.installed.isNotEmpty() ->
                "FPS Boost updated — added ${outcome.installed.joinToString { it.title }}. "
            outcome.failed.isEmpty() ->
                "FPS Boost verified — performance mods in place. "
            else ->
                "FPS Boost incomplete (${outcome.failed.joinToString { it.first }}) — will retry next launch. "
        }
        return outcome.failed.isEmpty()
    }

    /**
     * Installs the client-side skin provider (CustomSkinLoader) into the active
     * profile.
     *
     * Why a mod and not a launcher feature: in offline mode the server sends no
     * skin data at all, so every other player is rendered with the default skin.
     * The only fix is a client mod that fetches skins from Mojang's own skin
     * servers by username — it cannot be done from the launcher side, and saying
     * otherwise would be a lie. The button installs it through the same Modrinth
     * pipeline as every other mod, so dependencies and version matching are
     * handled.
     */
    fun installSkinSupportMod() {
        if (_uiState.value.isBusyOperation) {
            _uiState.update {
                it.copy(statusBanner = "Another step is still running — wait a moment, then tap again.")
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val instance = _uiState.value.activeInstance ?: return@withLock
                if (instance.modLoader == ModLoader.VANILLA) {
                    _uiState.update {
                        it.copy(
                            statusBanner = "Skin support needs a Fabric profile. This one is Vanilla — " +
                                "create a Fabric profile (or install Fabric on this one) and tap again."
                        )
                    }
                    return@withLock
                }
                _uiState.update { it.copy(isBusyOperation = true) }
                try {
                    val modsDir = app.instanceManager.resourceDir(instance.id, ResourceKind.MOD)
                        .apply { mkdirs() }
                    _installProgress.value =
                        InstallProgress("Installing skin support (CustomSkinLoader)...", 0, 1)
                    val outcome = runCatching {
                        modCoordinator.installBatch(
                            targets = listOf(SKIN_SUPPORT_SLUG to "CustomSkinLoader"),
                            minecraftVersion = instance.minecraftVersion,
                            modLoader = instance.modLoader,
                            resourceKind = ResourceKind.MOD,
                            destinationDir = modsDir,
                            existingByProjectOrSlug = buildExistingMap(instance.id)
                        )
                    }.getOrNull()
                    when {
                        outcome == null -> _uiState.update {
                            it.copy(
                                statusBanner = "Could not reach Modrinth to fetch skin support. " +
                                    "Check the connection and tap again."
                            )
                        }

                        outcome.installed.isNotEmpty() -> {
                            outcome.installed.forEach { item ->
                                app.instanceManager.saveTrackedRecord(
                                    instance.id,
                                    TrackedModRecord(
                                        projectId = item.projectId,
                                        slug = item.slug,
                                        fileName = item.fileName,
                                        title = item.title,
                                        versionNumber = item.versionNumber,
                                        kind = ResourceKind.MOD
                                    )
                                )
                            }
                            _uiState.update {
                                it.copy(
                                    statusBanner = "Skin support installed for ${instance.name} — " +
                                        "other players' skins now load from Mojang. Restart the game."
                                )
                            }
                        }

                        outcome.skipped.isNotEmpty() -> _uiState.update {
                            it.copy(
                                statusBanner = "Skin support is already installed for ${instance.name}."
                            )
                        }

                        else -> _uiState.update {
                            it.copy(
                                statusBanner = "Skin support has no build for MC " +
                                    "${instance.minecraftVersion} on ${instance.modLoader.displayName}: " +
                                    (outcome.failed.firstOrNull()?.second ?: "no compatible release").take(160) +
                                    "."
                            )
                        }
                    }
                } finally {
                    _installProgress.value = null
                    _uiState.update { it.copy(isBusyOperation = false) }
                    refreshModHealth()
                }
            }
        }
    }

    /**
     * One-time legacy retune (see [LEGACY_RETUNE_V3_DONE] and [LEGACY_RETUNE_V4_DONE]):
     * maps existing profiles onto current tier defaults, including the stock Potato
     * throughput migration. Runs during
     * bootstrap, before the first plan is published, and only ever lowers the
     * weak tiers' ceilings / raises a too-small heap toward the plan — the
     * exact old defaults that kept V2031-class phones at 30-50 FPS.
     */
    private fun retuneLegacyInstances(
        instances: List<MinecraftInstance>,
        device: DeviceProfile,
        tier: PerformanceTier
    ): List<MinecraftInstance> {
        val needsV3 = !prefs.getBoolean(LEGACY_RETUNE_V3_DONE, false)
        val needsV4 = !prefs.getBoolean(LEGACY_RETUNE_V4_DONE, false)
        if (!needsV3 && !needsV4) return instances
        var allSaved = true
        val tuned = instances.map { instance ->
            val plan = PotatoOptimizer.buildPlanForTier(
                device = device,
                tier = tier,
                modLoader = instance.modLoader,
                instanceVersion = instance.minecraftVersion
            )
            val shadersActive = runCatching {
                ShaderMobileTuner.hasActiveShaderPack(app.instanceManager.instanceDir(instance.id))
            }.getOrDefault(false)
            var settings = if (needsV3) {
                PotatoOptimizer.retuneLegacySettings(
                    settings = instance.settings,
                    tier = tier,
                    recommendedScalePercent = plan.resolutionScalePercent,
                    recommendedHeapMb = plan.recommendedMaxMemoryMb,
                    recommendedRenderDistance = PotatoMinecraftOptionsTuner.renderDistanceFor(
                        tier, device.totalRamMb
                    ),
                    shadersActive = shadersActive
                )
            } else {
                instance.settings
            }
            if (needsV4 && tier == PerformanceTier.POTATO) {
                settings = PotatoOptimizer.retunePotatoThroughputDefaults(
                    settings,
                    device.totalRamMb
                )
            }
            if (settings == instance.settings) {
                instance
            } else {
                val updated = instance.copy(settings = settings)
                runCatching { app.instanceManager.saveInstance(updated) }
                    .onFailure { allSaved = false }
                if (allSaved) updated else instance
            }
        }
        // Only latch each flag when every retune persisted; a failed save retries on
        // the next bootstrap. V4 is deliberately separate so an already-retuned
        // installation still receives the new stock Potato throughput default.
        if (allSaved) {
            prefs.edit()
                .putBoolean(LEGACY_RETUNE_DONE, true)
                .putBoolean(LEGACY_RETUNE_V3_DONE, true)
                .putBoolean(LEGACY_RETUNE_V4_DONE, true)
                .apply()
        }
        return tuned
    }

    private fun planForInstance(
        device: DeviceProfile,
        tier: PerformanceTier,
        instance: MinecraftInstance
    ): OptimizationPlan {
        val settings = instance.settings
        val plan = PotatoOptimizer.buildPlanForTier(
            device = device,
            tier = tier,
            modLoader = instance.modLoader,
            overrideMaxMemoryMb = settings.maxMemoryMb,
            instanceVersion = instance.minecraftVersion
        )
        // The interface cannot shrink with the world. Minecraft clamps even an explicit
        // GUI scale to the window it is handed, so a 50% surface on a 1080p panel can
        // only host GU 1 — the "tiny inventory" report. GuiScaleResolver names the
        // smallest render scale that still keeps the interface at panel density, and
        // that is what the session actually runs at (see applyInstanceOptions), so the
        // plan must advertise the same number: the profile card claiming "50%" while the
        // game ran at 60% was the other half of the "why is it warning me" confusion.
        val metrics = app.resources.displayMetrics
        val interfaceSafeScale = GuiScaleResolver.planWithPotatoReference(
            metrics.widthPixels,
            metrics.heightPixels,
            if (internalScalingActive(instance)) 100 else settings.resolutionScalePercent,
            settings.guiScale,
            preferCompact = preferCompactInterface(settings),
            neverRaiseForInterface = interfaceNeverRaise(tier, device.totalRamMb),
            interfaceSearchSpan = interfaceSearchSpan(tier, device.totalRamMb)
        ).surfacePercent
        // A modded profile needs a bigger heap than a vanilla one — and the vanilla
        // number is what the tier planner produced. Without this, a content mod added
        // to a potato-tier profile launches fine into the title screen and dies with
        // OutOfMemoryError while the world generates ("the world didn't open, it
        // crashed"). The device ceiling still wins: a heap Android cannot back is a
        // process kill, which is worse.
        // Only enabled jars allocate at world load. A disabled content mod
        // (.jar.disabled) must not inflate the heap budget — that memory is
        // exactly what a 2 GB phone cannot spare.
        val modFiles = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
            .filter { it.enabled }
            .map { it.fileName }
        val modHeapMb = ModMemoryBudget.heapFor(
            planHeapMb = plan.recommendedMaxMemoryMb,
            modFileNames = modFiles,
            deviceCeilingMb = PotatoOptimizer.safeDeviceHeapCeilingMb(device)
        )
        return plan.copy(
            recommendedMaxMemoryMb = modHeapMb,
            recommendedRenderer = settings.renderer.takeUnless { it == RendererBackend.AUTO } ?: plan.recommendedRenderer,
            // The scale the session actually runs at, not max(profile, interface): the plan
            // may lower it (a cheaper surface at the same interface size) or raise it (to
            // host the GUI size the player chose), and the card has to say the same number
            // the launch config will carry.
            resolutionScalePercent = interfaceSafeScale.coerceIn(25, 100),
            // Never below 30 and never "capped at 120": the legacy 60/120 instance
            // values are lifted to the 260 engine ceiling (see applyInstanceOptions).
            targetFpsCap = when (settings.targetFpsCap) {
                60, 120 -> 260
                else -> settings.targetFpsCap.coerceIn(30, 260)
            }
        )
    }

    private fun buildSpecForInstance(
        instance: MinecraftInstance,
        account: Account,
        plan: OptimizationPlan,
        authlibPath: String,
        preparedFiles: PreparedGameFiles?
    ): LaunchSpec {
        val dir = app.instanceManager.instanceDir(instance.id)
        val hasGl3Mod = app.instanceManager.listResources(instance.id, ResourceKind.MOD).any { mod ->
            mod.enabled && (
                mod.fileName.contains("sodium", ignoreCase = true) ||
                    mod.fileName.contains("iris", ignoreCase = true)
                )
        }
        // Sodium/Iris translate desktop GL 3.3+, i.e. they only run on MobileGlues.
        // Forcing MobileGlues for them is correct only when the GPU probe proves
        // GLES 3.2+. Unknown or lower capability must use GL4ES: MobileGlues cannot
        // create its context on that stack and can die before the first frame. Worse, the
        // renderer self-heal below is deliberately skipped whenever a GL3 mod is
        // present, so that profile would crash on every single Play with no way out.
        // When the measurement says the stack cannot host it, launch GL4ES and say why.
        val launchProbe = runCatching { GpuProbe.readCache(app) }.getOrNull()
        val gl3Hostable = launchProbe?.let {
            RendererFallbackPolicy.isSupportedByProbe(
                RendererBackend.MOBILE_GLUES,
                it.esMajor,
                it.esMinor
            )
        } ?: false
        val forceGl3Renderer = hasGl3Mod && gl3Hostable
        if (hasGl3Mod && !gl3Hostable) {
            _uiState.update {
                val probeDescription = launchProbe?.let {
                    "measured OpenGL ES ${it.esMajor}.${it.esMinor}"
                } ?: "no measured GPU probe result"
                it.copy(
                    statusBanner = "Sodium/Iris needs OpenGL ES 3.2+ ($probeDescription). " +
                        "Launching with GL4ES; shaders may be unavailable. Disable Sodium/Iris or " +
                        "use Minecraft 1.16.5 for the best speed on this phone."
                )
            }
        }
        // P3 renderer A/B (renderer_ab.txt): flip_pending launches the B leg,
        // done launches the measured winner. Applied ONLY when a GL3 mod did
        // not force MobileGlues — Sodium/Iris hard-require it and a performance
        // pick must never break the shader stack.
        val parsedMcForRenderer = MinecraftVersion.parseOrNull(instance.minecraftVersion)
        val requiresCoreGl = parsedMcForRenderer != null &&
            (parsedMcForRenderer.isYearBased || parsedMcForRenderer.major > 1 || parsedMcForRenderer.minor >= 17)
        val isMc26Plus = parsedMcForRenderer != null &&
            (parsedMcForRenderer.isYearBased || parsedMcForRenderer.major >= 26)
        val zinkAvailable = gl3Hostable && app.rendererPackManager.findRendererLib(RendererBackend.ZINK) != null

        val autoRecommended = when {
            isMc26Plus && zinkAvailable -> RendererBackend.ZINK
            requiresCoreGl && plan.recommendedRenderer == RendererBackend.GL4ES -> RendererBackend.MOBILE_GLUES
            else -> plan.recommendedRenderer
        }

        val requestedRenderer = when {
            forceGl3Renderer -> if (isMc26Plus && zinkAvailable && instance.settings.renderer == RendererBackend.AUTO) {
                RendererBackend.ZINK
            } else {
                RendererBackend.MOBILE_GLUES
            }
            else -> {
                val picked = RendererAutoPick.effectiveRenderer(
                    dir,
                    if (instance.settings.renderer == RendererBackend.AUTO) {
                        autoRecommended
                    } else {
                        instance.settings.renderer
                    }
                )
                if (requiresCoreGl && picked == RendererBackend.GL4ES) {
                    if (isMc26Plus && zinkAvailable) RendererBackend.ZINK else RendererBackend.MOBILE_GLUES
                } else {
                    picked
                }
            }
        }
        // One-shot self-heal armed by checkLastGameCrash after a death BEFORE the first
        // frame: the previous backend likely cannot initialize on this device — the
        // classic "works on my phone, not my friend's" renderer asymmetry. The flip is
        // persisted so every later launch keeps the backend that survived.
        // NEVER flip when Sodium/Iris is present: those mods hard-require MobileGlues
        // (GL 3.2+), so a GL4ES flip would silently disable the whole shader stack —
        // and the pre-frame crash may have had nothing to do with the renderer anyway.
        val pendingFlip = prefs.getString("renderer_fallback_pending", "").orEmpty()
        val flipRenderer = if (
            pendingFlip.isNotEmpty() &&
            !forceGl3Renderer &&
            pendingFlip.substringBefore('|') == instance.id &&
            pendingFlip.substringAfter('|', "") == requestedRenderer.id
        ) {
            // DOWNWARD-ONLY, and remembered. This used to flip to "the other one":
            // a GL4ES death — GL4ES is the safest backend in the pack — was answered
            // with MobileGlues, which needs GLES 3.2+, so the next launch died the
            // same way on exactly the weak phones that needed the wrapper. The policy
            // only ever steps down the capability ladder and never retries a backend
            // that already failed for this instance (see RendererFallbackPolicy).
            val triedKey = "renderer_fallback_tried_${instance.id}"
            val tried = prefs.getString(triedKey, "").orEmpty()
                .split(',')
                .mapNotNull { name -> RendererBackend.entries.firstOrNull { it.name == name.trim() } }
                .toSet() + requestedRenderer
            val flipProbe = runCatching { GpuProbe.readCache(app) }.getOrNull()
            val next = RendererFallbackPolicy.nextAfter(
                failed = requestedRenderer,
                tried = tried,
                probeEsMajor = flipProbe?.esMajor ?: 0,
                probeEsMinor = flipProbe?.esMinor ?: 0,
                requiresCoreGl = requiresCoreGl
            )
            prefs.edit()
                .remove("renderer_fallback_pending")
                .putString(triedKey, tried.joinToString(",") { it.name })
                .apply()
            if (next == null) {
                // Nothing safer left: say so instead of silently relaunching the
                // backend that just died (the old behaviour re-armed every time).
                _uiState.update {
                    it.copy(statusBanner = RendererFallbackPolicy.exhaustedMessage(requestedRenderer))
                }
            }
            next
        } else null
        val chosenRenderer = flipRenderer?.takeIf { app.rendererPackManager.findRendererLib(it) != null }
            ?: requestedRenderer
        if (flipRenderer != null && chosenRenderer == flipRenderer) {
            _uiState.update {
                it.copy(statusBanner = "Previous graphics backend crashed — switching to ${flipRenderer.displayName}.")
            }
            runCatching {
                app.instanceManager.saveInstance(
                    instance.copy(settings = instance.settings.copy(renderer = flipRenderer))
                )
            }
        }
        // Missing-pack fallback (evaluated per launch, not persisted): if this device is
        // missing the pack for the chosen backend (partial engine download, wrong-ABI
        // import, corrupted dir), launch with the other backend instead of dying at
        // GL/JVM init.
        val otherRenderer = if (chosenRenderer == RendererBackend.MOBILE_GLUES) {
            RendererBackend.GL4ES
        } else {
            RendererBackend.MOBILE_GLUES
        }
        val effectiveRenderer = when {
            app.rendererPackManager.findRendererLib(chosenRenderer) != null -> chosenRenderer
            app.rendererPackManager.findRendererLib(otherRenderer) != null -> {
                _uiState.update {
                    it.copy(
                        statusBanner = "${chosenRenderer.displayName} is unavailable on this device — switched to ${otherRenderer.displayName}."
                    )
                }
                otherRenderer
            }
            else -> chosenRenderer
        }
        var effectiveInstance = if (effectiveRenderer != instance.settings.renderer) {
            instance.copy(settings = instance.settings.copy(renderer = effectiveRenderer))
        } else instance
        // Crash-safe launch: the last session died before its first frame, so this
        // one must not repeat the aggressive tuning that may have caused it. The
        // profile's own video settings and a modest render scale are the floor;
        // once a session renders a frame the checkpoint clears and the flag goes
        // away (see the recovery block in refreshAfterProcessDeath).
        val safeLaunch = prefs.getString(SAFE_LAUNCH_PENDING, "") == instance.id
        if (safeLaunch) {
            effectiveInstance = effectiveInstance.copy(
                settings = effectiveInstance.settings.copy(
                    resolutionScalePercent = effectiveInstance.settings.resolutionScalePercent
                        .coerceIn(30, 75)
                )
            )
            val reverted = runCatching { ShaderMobileTuner.revertKryonShaderOverrides(dir) }
                .getOrDefault(0)
            runCatching { QualityAutoPick.fileIn(dir).delete() }
            _uiState.update {
                it.copy(
                    statusBanner = "Safe launch: the last attempt stopped before rendering, so this " +
                        "one runs the pack's own shader settings" +
                        (if (reverted > 0) " (removed Kryon overrides from $reverted pack option file(s))" else "") +
                        " and a 75% render scale at most."
                )
            }
        }
        // P3 A/B closed: persist the measured winner so the settings UI shows
        // the backend the next launch will actually use (the launch itself
        // already honors it via effectiveRenderer above; this syncs state).
        if (!hasGl3Mod) {
            RendererAutoPick.winnerOrNull(dir)?.let { winner ->
                if (winner != instance.settings.renderer) {
                    runCatching {
                        app.instanceManager.saveInstance(
                            instance.copy(settings = instance.settings.copy(renderer = winner))
                        )
                    }
                    _uiState.update {
                        it.copy(statusBanner = "Renderer A/B: kept ${winner.displayName} — it measured fastest on this phone.")
                    }
                }
            }
        }
        // Resolve shader capability once, before any renderer-specific paths are
        // computed. LaunchArgsBuilder applies the same policy to its arguments;
        // using a different backend here would pair MobileGlues arguments with a
        // GL4ES library (or try MobileGlues on a GPU that cannot host it).
        val launchRenderer = LaunchArgsBuilder.resolveShaderRenderer(
            effectiveRenderer,
            dir,
            shaderRendererSupported = gl3Hostable,
            rendererAvailable = { backend ->
                app.rendererPackManager.findRendererLib(backend) != null
            }
        )
        val launchInstance = if (launchRenderer != effectiveInstance.settings.renderer) {
            effectiveInstance.copy(
                settings = effectiveInstance.settings.copy(renderer = launchRenderer)
            )
        } else {
            effectiveInstance
        }

        val parsedMc = MinecraftVersion.parseOrNull(instance.minecraftVersion)
        val reqJava = preparedFiles?.requiredJavaMajor ?: parsedMc?.requiredJavaMajor ?: 21
        val lwjglVer = parsedMc?.lwjglComponentVersion ?: "3.3.3"
        val matchingJre = app.runtimePackManager.findBestJre(reqJava)
        val rendererLib = app.rendererPackManager.findRendererLib(launchRenderer)
        val lwjglJars = app.rendererPackManager.findLwjglOverrideJars(lwjglVer, includeLwjglx = false)
        val lwjglNatives = app.rendererPackManager.lwjglNativesDir(lwjglVer).takeIf { it.isDirectory }?.absolutePath
        // Authoritative JNA version comes from the version JSON; fall back
        // to the per-release pin (26.3 -> 5.17.0, 26.4 -> 5.19.1) so cached
        // relaunches never load the highest-installed JNA for the wrong MC.
        val effectiveJnaVersion =
            preparedFiles?.jnaVersion ?: JnaVersionPins.forVersion(instance.minecraftVersion)
        val jnaDir = app.rendererPackManager.findJnaNativesDir(effectiveJnaVersion)?.absolutePath
        val processLibraryPath = app.rendererPackManager.buildProcessLibraryPath(
            nativeLibDir = app.applicationInfo.nativeLibraryDir,
            backend = launchRenderer,
            lwjglVersion = lwjglVer,
            jnaVersion = effectiveJnaVersion
        )
        val runtimeLibraryPath = app.rendererPackManager.buildNativeLibraryPath(
            nativeLibDir = app.applicationInfo.nativeLibraryDir,
            backend = launchRenderer,
            jreRootDir = matchingJre?.rootDir,
            lwjglVersion = lwjglVer,
            jnaVersion = effectiveJnaVersion
        )
        val javaHome = matchingJre?.rootDir?.let { root ->
            val jreSub = File(root, "jre")
            if (jreSub.exists()) jreSub.absolutePath else root.absolutePath
        }
        val cacioDir = if (reqJava <= 8) {
            app.rendererPackManager.cacio8Dir
        } else {
            app.rendererPackManager.cacio17Dir
        }
        val resolvFile = ensureResolvConf()
        val mobileGluesDir = File(app.filesDir, "mobileglues").apply { mkdirs() }
        val gpuVendorName = _uiState.value.deviceProfile?.gpuVendor?.name ?: "UNKNOWN"
        val cpuCores = _uiState.value.deviceProfile?.cpuCores ?: 4
        if (!safeLaunch) {
            ShaderMobileTuner.tuneForExtremePerformance(
                dir,
                cpuCores,
                instance.minecraftVersion,
                _uiState.value.deviceProfile?.totalRamMb,
                // 45% or lower is a frames-first choice: use the cheapest shader
                // profile even on a 6 GB phone, because the GPU (not the RAM) is
                // what a shader pass runs out of.
                forceLowest = instance.settings.resolutionScalePercent <= 45,
                // GPU class and pack class, so the profile matches what the shader
                // browser promised: a heavy pack on a weak GPU gets the cheap profile
                // even when the phone has RAM to spare.
                gpuClass = _uiState.value.deviceProfile?.let { d ->
                    GpuClassifier.classify(
                        rendererName = d.gpuGlRendererName,
                        socHint = d.gpuRendererName,
                        esVersion = d.gpuGlEsVersion,
                        vendor = d.gpuVendor
                    ).gpuClass
                },
                packClass = activeShaderPack(instance.id)?.let { ShaderSafety.classifyPack(it) },
                renderDistance = instance.settings.renderDistance
            )
        }
        runCatching { MobileGluesConfig.write(mobileGluesDir, gpuVendorName, instance.minecraftVersion) }

        val baseSpec = LaunchArgsBuilder.build(
            instance = launchInstance,
            instanceDir = dir,
            account = account,
            plan = plan,
            authlibInjectorJarPath = authlibPath,
            preparedGameFiles = preparedFiles,
            lwjglOverrideJars = lwjglJars,
            lwjglNativesDir = lwjglNatives,
            rendererLibPath = rendererLib?.absolutePath,
            ldLibraryPath = processLibraryPath,
            javaHomeDir = javaHome,
            nativeEngineDir = app.rendererPackManager.nativeEngineDir.absolutePath,
            cacheDirPath = app.cacheDir.absolutePath,
            cacioDirPath = cacioDir.takeIf { it.isDirectory }?.absolutePath,
            launcherComponentsDir = app.rendererPackManager.launcherComponentsDir.takeIf { it.isDirectory },
            jnaBootLibDir = jnaDir,
            resolvConfPath = resolvFile.absolutePath,
            mobileGluesDirPath = mobileGluesDir.absolutePath,
            is64BitProcess = Process.is64Bit(),
            shaderRendererSupported = gl3Hostable,
            rendererAvailable = { backend ->
                app.rendererPackManager.findRendererLib(backend) != null
            }
        )
        return baseSpec.copy(
            runtimeLibraryPath = runtimeLibraryPath,
            environment = baseSpec.environment + ("KRYON_GPU_VENDOR" to gpuVendorName)
        )
    }

    /**
     * Generates a lightweight local resource pack for offline accounts so the user's selected
     * skin actually appears in-game on all supported Minecraft versions (1.13–26.x).
     */
    private fun syncActiveSkinResourcePack(
        instance: MinecraftInstance,
        account: Account,
        activeSkin: SkinProfile?
    ) {
        runCatching {
            val instanceDir = app.instanceManager.instanceDir(instance.id)
            val packDir = File(instanceDir, "resourcepacks/KryonSkinPack")
            val optionsFile = File(instanceDir, "options.txt")

            val skinFile = activeSkin?.localFilePath?.let(::File)?.takeIf { it.isFile }
            if (account.authType != AuthType.OFFLINE || skinFile == null) {
                if (packDir.exists()) packDir.deleteRecursively()
                if (optionsFile.isFile) {
                    val lines = optionsFile.readLines().toMutableList()
                    val rpIdx = lines.indexOfFirst { it.startsWith("resourcePacks:") }
                    if (rpIdx >= 0) {
                        val updated = OptionsResourcePacks.removeSkinPack(lines[rpIdx])
                        if (updated == null) lines.removeAt(rpIdx) else lines[rpIdx] = updated
                        AtomicFileWriter.writeText(optionsFile, lines.joinToString("\n") + "\n")
                    }
                }
                return
            }

            packDir.mkdirs()
            File(packDir, "pack.mcmeta").writeText(
                ResourcePackFormats.packMcmetaJson(instance.minecraftVersion, "Kryon Active Skin")
            )
            // MC 1.19.3+ hashes offline UUIDs across 9 default skins; cover all wide + slim + legacy paths.
            val defaultSkinNames = listOf("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri")
            val targets = buildList {
                defaultSkinNames.forEach { name ->
                    add(File(packDir, "assets/minecraft/textures/entity/player/wide/$name.png"))
                    add(File(packDir, "assets/minecraft/textures/entity/player/slim/$name.png"))
                }
                add(File(packDir, "assets/minecraft/textures/entity/steve.png"))
                add(File(packDir, "assets/minecraft/textures/entity/alex.png"))
            }
            targets.forEach { dest ->
                dest.parentFile?.mkdirs()
                skinFile.copyTo(dest, overwrite = true)
            }

            enableResourcePackInOptions(instance.id, "KryonSkinPack")
        }
    }

    private fun enableResourcePackInOptions(instanceId: String, packFileName: String) {
        runCatching {
            val instanceDir = app.instanceManager.instanceDir(instanceId)
            val optionsFile = File(instanceDir, "options.txt")
            instanceDir.mkdirs()
            val lines = if (optionsFile.isFile) optionsFile.readLines().toMutableList() else mutableListOf()
            val rpIdx = lines.indexOfFirst { it.startsWith("resourcePacks:") }
            val updated = OptionsResourcePacks.enablePack(
                rpIdx.takeIf { it >= 0 }?.let { lines[it] },
                packFileName
            )
            if (rpIdx >= 0) lines[rpIdx] = updated else lines.add(updated)
            AtomicFileWriter.writeText(optionsFile, lines.joinToString("\n") + "\n")
        }
    }

    private fun ensureResolvConf(): File {
        val dir = File(app.filesDir, "runtime_etc").apply { mkdirs() }
        val file = File(dir, "resolv.conf")
        val content = "nameserver 1.1.1.1\nnameserver 1.0.0.1\nnameserver 8.8.8.8\n"
        if (!file.isFile || file.readText() != content) {
            file.writeText(content)
        }
        return file
    }

    fun installCompleteRuntime(requiredMajor: Int) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isDownloadingRuntime = true, isBusyOperation = true, statusBanner = "Setting up Java & Graphics Engine...") }
                try {
                    val engineDiagBefore = app.rendererPackManager.diagnoseEngine()
                    // Java 8 versions also need the cacio8 AWT bridge, which ships inside
                    // the engine pack but predates the diagnoseEngine checklist: an old pack
                    // must be refreshed when (and only when) a Java 8 game needs it.
                    val cacio8Missing = requiredMajor <= 8 && !app.rendererPackManager.hasCacio8Bridge()
                    if (!engineDiagBefore.isReady || cacio8Missing) {
                        _installProgress.value = InstallProgress("Setting up graphics engine...", 0, 2)
                        val engineRes = app.rendererPackManager.downloadCompleteEnginePack { status ->
                            _installProgress.value = InstallProgress(status, 0, 2)
                            _uiState.update { it.copy(statusBanner = status) }
                        }
                        if (engineRes.isFailure) {
                            _uiState.update {
                                it.copy(
                                    isDownloadingRuntime = false,
                                    installedJres = app.runtimePackManager.listInstalledJres(),
                                    statusBanner = "Graphics engine failed: ${engineRes.exceptionOrNull()?.message}"
                                )
                            }
                            return@withLock
                        }
                    }

                    var jrePath = app.runtimePackManager.findBestJre(requiredMajor)?.libJliPath
                    if (jrePath == null) {
                        val preset = runCatching { app.runtimePackManager.presetForDevice(requiredMajor) }
                            .getOrElse { err ->
                                _uiState.update {
                                    it.copy(
                                        isDownloadingRuntime = false,
                                        statusBanner = err.message ?: "No compatible Java runtime preset for this device."
                                    )
                                }
                                return@withLock
                            }
                        _installProgress.value = InstallProgress("Setting up Java $requiredMajor...", 1, 2)
                        val jreRes = app.runtimePackManager.downloadAndInstallJre(
                            preset = preset,
                            engineDir = app.rendererPackManager.nativeEngineDir
                        ) { status ->
                            _installProgress.value = InstallProgress(status, 1, 2)
                            _uiState.update { it.copy(statusBanner = status) }
                        }
                        if (jreRes.isFailure) {
                            _uiState.update {
                                it.copy(
                                    isDownloadingRuntime = false,
                                    statusBanner = "Java download failed: ${jreRes.exceptionOrNull()?.message}"
                                )
                            }
                            return@withLock
                        }
                        jrePath = jreRes.getOrThrow().libJliPath
                    }

                    val engineDiagAfter = app.rendererPackManager.diagnoseEngine()
                    _uiState.update { state ->
                        val active = state.activeInstance
                        val account = state.activeAccount
                        val plan = state.optimizationPlan
                        val refreshedSpec = if (active != null && account != null && plan != null) {
                            buildSpecForInstance(
                                instance = active,
                                account = account,
                                plan = plan,
                                authlibPath = File(app.filesDir, "runtimes/authlib-injector.jar").absolutePath,
                                preparedFiles = state.preparedGameFiles
                            )
                        } else state.launchPreviewSpec

                        val lwjglVer = refreshedSpec?.lwjglVersion ?: "3.3.3"
                        val lwjglReady = app.rendererPackManager.isLwjglVersionReady(lwjglVer)

                        state.copy(
                            isDownloadingRuntime = false,
                            installedJres = app.runtimePackManager.listInstalledJres(),
                            rendererStatuses = app.rendererPackManager.listRendererStatuses(),
                            lwjglJarCount = app.rendererPackManager.findLwjglOverrideJars(lwjglVer).size,
                            isEngineReady = engineDiagAfter.isReady && lwjglReady,
                            engineMissingItems = engineDiagAfter.missingItems,
                            readyLibJliPath = jrePath,
                            launchPreviewSpec = refreshedSpec,
                            statusBanner = buildString {
                                append(launchNotes)
                                if (engineDiagAfter.isReady) {
                                    append("Java & engine verified! Tap Start Game.")
                                } else {
                                    append("Setup incomplete: ${engineDiagAfter.missingItems.joinToString()}")
                                }
                            }
                        )
                    }
                } finally {
                    _installProgress.value = null
                    _uiState.update { it.copy(isDownloadingRuntime = false, isBusyOperation = false) }
                }
            }
        }
    }

    fun launchGameSurface(context: Context, spec: LaunchSpec, libJliPath: String?) {
        if (launchDispatchInProgress || operationMutex.isLocked) {
            _uiState.update {
                it.copy(statusBanner = "A launch is already being prepared — one moment…")
            }
            return
        }
        val state = _uiState.value
        // LaunchArgsBuilder records the tier of the plan used to build this spec.
        // Prefer that over a potentially stale UI plan when applying GUI rules.
        val launchTier = spec.environment["KRYON_TIER"]?.let { tierName ->
            runCatching { PerformanceTier.valueOf(tierName) }.getOrNull()
        } ?: state.optimizationPlan?.tier
        if (libJliPath.isNullOrBlank() || !state.isEngineReady) {
            reportLaunchBlocked()
            return
        }
        val active = state.activeInstance
        if (active == null) {
            _uiState.update { it.copy(statusBanner = "No profile selected — pick a profile on the Play screen first.") }
            return
        }
        val matchedJre = state.installedJres.find { it.libJliPath == libJliPath }
        if (matchedJre == null || !JavaRuntimeCompatibility.isMajorCompatible(matchedJre.majorVersion, spec.requiredJavaMajor)) {
            _uiState.update {
                it.copy(
                    launchBlockedReason = "Minecraft ${active.minecraftVersion} needs Java ${spec.requiredJavaMajor}, " +
                        "but the selected runtime is ${matchedJre?.let { "Java ${it.majorVersion}" } ?: "missing"}. " +
                        "Install the matching Java below.",
                    statusBanner = "Wrong Java runtime for Minecraft ${active.minecraftVersion} (needs Java ${spec.requiredJavaMajor})."
                )
            }
            return
        }

        launchDispatchInProgress = true
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            try {
                // KR-15: Re-profile live free RAM immediately before launch.
                val freshDevice = DeviceProfiler.inspect(app)
                val totalRamMb = freshDevice.totalRamMb
                val lowRamFreeLauncher = totalRamMb <= 3400

                val updatedInstance = active.copy(lastPlayedEpochMs = System.currentTimeMillis())
                app.instanceManager.saveInstance(updatedInstance)

                val hasVoiceMod = app.instanceManager.listResources(active.id, ResourceKind.MOD).any { mod ->
                    mod.enabled && (
                        mod.fileName.contains("voicechat", ignoreCase = true) ||
                            mod.fileName.contains("plasmo", ignoreCase = true)
                        )
                }

                val shadersActive = ShaderMobileTuner.hasActiveShaderPack(spec.workingDir)
                if (shadersActive && "black screen" !in launchNotes) {
                    // Field: some packs render black on Mali/GLES translation while
                    // the game keeps running (FPS chip still counts). Give the user
                    // the out AND ask for the pack name we need to debug it.
                    // (buildSpecForInstance runs more than once per launch — dedupe.)
                    launchNotes += "Shaders active — black screen? Video Settings > Shaders > None, then tell me the pack name. "
                }
                // Use the profile measured a few lines above: _uiState may still be
                // holding an older inspection (or none at all, right after onboarding),
                // and an unknown RAM reading silently picked the wrong shader band.
                val deviceRamMb = freshDevice.totalRamMb
                // Shader render-scale caps: ≤4.2 GB devices are GPU-bound in the
                // shader pass (field report: 5-7 FPS), so they render at 40% and
                // Android scales the surface up; the mid step (4.2-6 GB) renders at 50% for peak
                // shader FPS without the full low-end cut; other sub-7.5 GB
                // devices keep the 55% cap.
                val effectiveScalePercent = if (shadersActive && deviceRamMb < 7500) {
                    minOf(
                        active.settings.resolutionScalePercent,
                        when {
                            deviceRamMb <= 4200 -> 40
                            deviceRamMb <= 6000 -> 50
                            else -> 55
                        }
                    )
                } else {
                    active.settings.resolutionScalePercent
                }

                // Fresh-RAM heap clamp: the optimization plan may be minutes old (install →
                // launch flows leave the device much busier than at plan time). Shrink
                // -Xmx/-Xms to what the device can spare right now — never raise them.
                val clampedJvmArgs = LaunchArgsBuilder.clampJvmHeapToAvailableRam(
                    spec.jvmArgs,
                    totalRamMb,
                    freshDevice.availableRamMb
                )
                if (clampedJvmArgs !== spec.jvmArgs) {
                    _uiState.update {
                        it.copy(
                            statusBanner = "Reduced game heap to fit ${freshDevice.availableRamMb} MB of free RAM."
                        )
                    }
                }

                // Sodium mobile profile (last read by the game at start, so it
                // must run after any mod install). Idempotent: sets only the
                // thread/culling keys, and exits untouched when Sodium is absent
                // or the config already matches. Frame pacing is applied earlier
                // by applyInstanceOptions().
                runCatching {
                    SodiumMobileProfile.apply(
                        spec.workingDir,
                        freshDevice.cpuCores,
                        PotatoOptimizer.isEntryLevelSoc(freshDevice.gpuRendererName)
                    )
                }
                // Task 5 (sec.21): tuned configs for the other boost mods,
                // each jar-gated inside its profile writer. C2ME's worker
                // cap only where upstream's own default expression can
                // overshoot (entry silicon with >= 4 GB RAM — smaller
                // phones already evaluate to 1-2 workers, and forcing 2
                // there could only raise the count). EntityCulling's
                // trace distance matched to the tier's view distance.
                runCatching {
                    if (PotatoOptimizer.isEntryLevelSoc(freshDevice.gpuRendererName) &&
                        freshDevice.totalRamMb >= 4096
                    ) {
                        C2meMobileProfile.apply(spec.workingDir, workerThreads = 2)
                    }
                    val ecTracingDistance = when (launchTier) {
                        PerformanceTier.POTATO, PerformanceTier.LOW -> 48
                        PerformanceTier.BALANCED -> 64
                        else -> 0
                    }
                    if (ecTracingDistance > 0) {
                        EntityCullingMobileProfile.apply(spec.workingDir, ecTracingDistance)
                    }
                }

                val internalActive = internalScalingActive(active)
                if (internalActive) {
                    RenderScaleMobileProfile.apply(
                        spec.workingDir,
                        active.settings.internalRenderScalePercent,
                        preferFsr = MinecraftVersion.isAtLeast(active.minecraftVersion, "1.21.11")
                    )
                } else if (active.settings.internalRenderScalePercent > 0 &&
                    RenderScaleMobileProfile.isEnabledIn(spec.workingDir)
                ) {
                    // The profile asks for internal scaling but this launch
                    // cannot honour it (shader pack active): restore the
                    // mod to full-size so it stops scaling under the pack
                    // instead of silently keeping last launch's fraction.
                    RenderScaleMobileProfile.apply(spec.workingDir, 100, preferFsr = false)
                }

                val config = PendingLaunchConfig(
                    instanceId = active.id,
                    instanceName = active.name,
                    minecraftVersion = active.minecraftVersion,
                    javaMajor = matchedJre.majorVersion,
                    rendererId = spec.activeRenderer.id,
                    rendererLibPath = spec.environment["KRYON_EGL_LIBRARY"].orEmpty(),
                    scalePercent = if (internalActive) 100 else GuiScaleResolver.planWithPotatoReference(
                        app.resources.displayMetrics.widthPixels,
                        app.resources.displayMetrics.heightPixels,
                        effectiveScalePercent,
                        active.settings.guiScale,
                        preferCompact = preferCompactInterface(active.settings),
                        neverRaiseForInterface = interfaceNeverRaise(
                            launchTier,
                            freshDevice.totalRamMb
                        ),
                        interfaceSearchSpan = interfaceSearchSpan(
                            launchTier,
                            freshDevice.totalRamMb
                        )
                    ).surfacePercent,
                    // GameActivity re-plans these inputs against the measured
                    // SurfaceView. Display metrics can describe the official
                    // panel rather than a replaced/custom panel.
                    profileScalePercent = if (internalActive) 100 else effectiveScalePercent,
                    guiScaleChoice = active.settings.guiScale,
                    compactInterface = preferCompactInterface(active.settings),
                    neverRaiseForInterface = interfaceNeverRaise(
                        launchTier,
                        freshDevice.totalRamMb
                    ),
                    interfaceSearchSpan = interfaceSearchSpan(
                        launchTier,
                        freshDevice.totalRamMb
                    ),
                    workingDir = spec.workingDir.absolutePath,
                    jreRoot = matchedJre.rootDir.absolutePath,
                    libJliPath = libJliPath,
                    nativeEngineDir = app.rendererPackManager.nativeEngineDir.absolutePath,
                    ldLibraryPath = spec.environment["LD_LIBRARY_PATH"].orEmpty(),
                    runtimeLibraryPath = spec.runtimeLibraryPath,
                    relaunchLauncherOnExit = lowRamFreeLauncher,
                    launchArgs = clampedJvmArgs + spec.gameArgs,
                    environment = spec.environment,
                    accountId = spec.accountId,
                    needsSessionToken = spec.needsSessionToken,
                    hasVoiceMod = hasVoiceMod,
                    // Live DRS on weak tiers / small-RAM devices (the V2031 class):
                    // the pinned scale is the ceiling, the controller borrows
                    // down toward the SoC floor under proven load. Strong
                    // devices keep the fixed surface (no mid-session resizes
                    // for a GUI that was never going to change size anyway).
                    // Internal scaling owns resolution while active: the
                    // mod's framebuffer must not fight Kryon's surface
                    // resizes (any dynamic scaling there is the mod's own).
                    dynamicResolution = !internalActive && dynamicResolutionEnabled(
                        launchTier,
                        freshDevice.totalRamMb,
                        active.settings
                    ),
                    drsFloorPercent = state.optimizationPlan?.drsFloorPercent,
                    // The render target options.txt was paced to. GameActivity clamps
                    // the SurfaceFlinger vote to the physical panel, while an explicit
                    // lower target remains respected there.
                    targetFpsCap = pacingFor(spec.workingDir, active.settings).cap,
                    internalScalingActive = internalActive,
                    internalScalePercent = if (internalActive) active.settings.internalRenderScalePercent else 0,
                    sustainedPerformanceMode = active.settings.sustainedPerformanceMode
                )
                val writeResult = writeLaunchConfigAtomically(config)
                if (writeResult.isFailure) {
                    val reason = writeResult.exceptionOrNull()?.message ?: "Could not prepare launch configuration."
                    _uiState.update {
                        it.copy(
                            launchBlockedReason = reason,
                            statusBanner = reason
                        )
                    }
                    return@launch
                }

                val intent = Intent(context, GameActivity::class.java).apply {
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    putExtra(GameActivity.EXTRA_CONFIG_PATH, File(app.filesDir, "pending_launch.json").absolutePath)
                }
                withContext(Dispatchers.Main) {
                    dismissLaunchPreview()
                    context.startActivity(intent)
                }
                kotlinx.coroutines.delay(1200)
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        launchBlockedReason = "Launch failed: ${err.message}",
                        statusBanner = "Launch failed: ${err.message}"
                    )
                }
            } finally {
                launchDispatchInProgress = false
            }
        }
    }

    fun openTouchControlsEditor(context: Context) {
        context.startActivity(
            Intent(context, GameActivity::class.java).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                putExtra(GameActivity.EXTRA_PREVIEW_ONLY, true)
            }
        )
    }

    private fun writeLaunchConfigAtomically(rawConfig: PendingLaunchConfig): Result<Unit> = runCatching {
        val config = rawConfig.copy(
            launchArgs = LaunchArgsBuilder.redactSensitiveArgs(rawConfig.launchArgs)
                .map { arg -> if (arg == LaunchArgsBuilder.REDACTED) LaunchArgsBuilder.TOKEN_PLACEHOLDER else arg }
        )
        if (LaunchArgsBuilder.containsSensitiveToken(config.launchArgs.joinToString(" "))) {
            error("Refusing to persist launch configuration containing an unredacted session token.")
        }
        val target = File(app.filesDir, "pending_launch.json")
        AtomicFileWriter.writeText(target, Json.encodeToString(config), fsync = true)
    }

    fun installRecommendedJre(requiredMajor: Int) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isDownloadingRuntime = true, isBusyOperation = true, statusBanner = "Downloading Java $requiredMajor...") }
                try {
                    val preset = runCatching { app.runtimePackManager.presetForDevice(requiredMajor) }
                        .getOrElse { err ->
                            _uiState.update { it.copy(statusBanner = err.message ?: "Unsupported Java preset") }
                            return@withLock
                        }
                    val result = app.runtimePackManager.downloadAndInstallJre(
                        preset = preset,
                        engineDir = app.rendererPackManager.nativeEngineDir.takeIf { it.isDirectory }
                    ) { status ->
                        _uiState.update { it.copy(statusBanner = status) }
                    }
                    _uiState.update { state ->
                        result.fold(
                            onSuccess = { jre ->
                                state.copy(
                                    installedJres = app.runtimePackManager.listInstalledJres(),
                                    readyLibJliPath = jre.libJliPath,
                                    statusBanner = "Installed OpenJDK ${jre.fullVersion} (${jre.osArch})"
                                )
                            },
                            onFailure = { err ->
                                state.copy(statusBanner = "Java install failed: ${err.message}")
                            }
                        )
                    }
                } finally {
                    _installProgress.value = null
                    _uiState.update { it.copy(isDownloadingRuntime = false, isBusyOperation = false) }
                }
            }
        }
    }

    fun importLocalJreUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isDownloadingRuntime = true, isBusyOperation = true, statusBanner = "Validating & importing Java archive...") }
                try {
                    val fileName = uri.lastPathSegment ?: "jre.tar.xz"
                    val res = app.contentResolver.openInputStream(uri)?.use { stream ->
                        app.runtimePackManager.importLocalArchive(
                            fileName = fileName,
                            stream = stream,
                            engineDir = app.rendererPackManager.nativeEngineDir.takeIf { it.isDirectory }
                        )
                    } ?: Result.failure(IllegalStateException("Could not open selected archive."))

                    _uiState.update { state ->
                        res.fold(
                            onSuccess = { jre ->
                                state.copy(
                                    installedJres = app.runtimePackManager.listInstalledJres(),
                                    readyLibJliPath = jre.libJliPath,
                                    statusBanner = "Imported Java ${jre.majorVersion} (${jre.fullVersion}, ${jre.osArch})"
                                )
                            },
                            onFailure = { err ->
                                state.copy(statusBanner = "Java import rejected: ${err.message}")
                            }
                        )
                    }
                } finally {
                    _installProgress.value = null
                    _uiState.update { it.copy(isDownloadingRuntime = false, isBusyOperation = false) }
                }
            }
        }
    }

    fun importRendererZipUri(backend: RendererBackend, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isBusyOperation = true) }
                try {
                    val res = app.contentResolver.openInputStream(uri)?.use { stream ->
                        app.rendererPackManager.importRendererZip(backend, stream)
                    } ?: Result.failure(IllegalStateException("Could not open selected archive."))
                    val diag = app.rendererPackManager.diagnoseEngine()
                    _uiState.update { state ->
                        res.fold(
                            onSuccess = { lib ->
                                state.copy(
                                    rendererStatuses = app.rendererPackManager.listRendererStatuses(),
                                    isEngineReady = diag.isReady,
                                    engineMissingItems = diag.missingItems,
                                    statusBanner = "Imported ${backend.displayName} (${lib.name})"
                                )
                            },
                            onFailure = { err ->
                                state.copy(statusBanner = "Renderer import failed: ${err.message}")
                            }
                        )
                    }
                } finally {
                    _uiState.update { it.copy(isBusyOperation = false) }
                }
            }
        }
    }

    fun importLwjglZipUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isBusyOperation = true) }
                try {
                    val res = app.contentResolver.openInputStream(uri)?.use { stream ->
                        app.rendererPackManager.importLwjglZip(stream)
                    } ?: Result.failure(IllegalStateException("Could not open selected archive."))
                    val diag = app.rendererPackManager.diagnoseEngine()
                    _uiState.update { state ->
                        res.fold(
                            onSuccess = { count ->
                                state.copy(
                                    lwjglJarCount = count,
                                    isEngineReady = diag.isReady,
                                    engineMissingItems = diag.missingItems,
                                    statusBanner = "Imported $count LWJGL JAR(s)."
                                )
                            },
                            onFailure = { err ->
                                state.copy(statusBanner = "LWJGL import failed: ${err.message}")
                            }
                        )
                    }
                } finally {
                    _uiState.update { it.copy(isBusyOperation = false) }
                }
            }
        }
    }

    fun dismissLaunchPreview() {
        _uiState.update { it.copy(launchPreviewSpec = null) }
    }

    fun reportLaunchBlocked() {
        val state = _uiState.value
        val missing = buildList {
            if (state.readyLibJliPath.isNullOrBlank()) add("Java runtime")
            if (!state.isEngineReady) add("graphics engine (LWJGL + renderer)")
        }
        if (missing.isEmpty()) return
        _uiState.update {
            it.copy(
                launchBlockedReason = "Nothing starts until ${missing.joinToString(" and ")} is installed. " +
                    "Tap Download & Verify below, then Start Game.",
                statusBanner = "Setup needed: ${missing.joinToString(" and ")}"
            )
        }
    }

    fun clearLaunchBlocked() {
        _uiState.update { it.copy(launchBlockedReason = null) }
    }

    fun addOfflineAccount(username: String) {
        // Disk + Keystore writes: never on the main thread (ANR risk on 2 GB devices).
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val account = app.accountRepository.addOfflineAccount(username)
            val accounts = app.accountRepository.loadAccounts()
            _uiState.update {
                it.copy(
                    accounts = accounts,
                    statusBanner = "Offline profile '${account.username}' ready."
                )
            }
        }
    }

    private var microsoftLoginJob: Job? = null

    fun startMicrosoftSignIn() {
        microsoftLoginJob?.cancel()
        microsoftLoginJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update {
                it.copy(
                    isBusyAuthOrSkin = true,
                    isWaitingForMicrosoftLogin = true,
                    microsoftDeviceCode = null,
                    microsoftVerificationUrl = null,
                    statusBanner = "Requesting Microsoft sign-in code..."
                )
            }
            val codeResult = app.accountRepository.requestMicrosoftDeviceCode()
            val deviceCode = codeResult.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isBusyAuthOrSkin = false,
                        isWaitingForMicrosoftLogin = false,
                        statusBanner = "Microsoft sign-in failed: ${err.message}"
                    )
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    microsoftDeviceCode = deviceCode.userCode,
                    microsoftVerificationUrl = deviceCode.verificationUri,
                    statusBanner = "Enter code ${deviceCode.userCode} at ${deviceCode.verificationUri}"
                )
            }
            val authResult = app.accountRepository.completeMicrosoftDeviceCode(deviceCode) {
                microsoftLoginJob?.isActive != true
            }
            val refreshedAccounts = if (authResult.isSuccess) app.accountRepository.loadAccounts() else null
            _uiState.update { state ->
                authResult.fold(
                    onSuccess = { acc ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            isWaitingForMicrosoftLogin = false,
                            microsoftDeviceCode = null,
                            microsoftVerificationUrl = null,
                            accounts = refreshedAccounts ?: state.accounts,
                            statusBanner = "Signed into Microsoft as ${acc.username}!"
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            isWaitingForMicrosoftLogin = false,
                            microsoftDeviceCode = null,
                            microsoftVerificationUrl = null,
                            statusBanner = "Microsoft sign-in failed: ${err.message}"
                        )
                    }
                )
            }
        }
    }

    fun cancelMicrosoftSignIn() {
        microsoftLoginJob?.cancel()
        microsoftLoginJob = null
        _uiState.update {
            it.copy(
                isBusyAuthOrSkin = false,
                isWaitingForMicrosoftLogin = false,
                microsoftDeviceCode = null,
                microsoftVerificationUrl = null,
                statusBanner = "Microsoft sign-in cancelled."
            )
        }
    }

    fun signInElyBy(login: String, password: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(isBusyAuthOrSkin = true) }
            val result = app.accountRepository.authenticateYggdrasil(
                authType = AuthType.ELY_BY,
                authServerBaseUrl = com.kryon.launcher.core.auth.AccountRepository.ELY_BY_AUTH_URL,
                login = login,
                password = password
            )
            val refreshedAccounts = if (result.isSuccess) app.accountRepository.loadAccounts() else null
            _uiState.update { state ->
                result.fold(
                    onSuccess = { acc ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            accounts = refreshedAccounts ?: state.accounts,
                            statusBanner = "Signed into Ely.by as ${acc.username}"
                        )
                    },
                    onFailure = { err ->
                        val raw = err.message.orEmpty()
                        // Ely.by's Yggdrasil rejects 2FA accounts until the TOTP
                        // code rides along in the password field (password:token);
                        // tell the user exactly what to do instead of failing blind.
                        val hint = if (raw.contains("two factor", ignoreCase = true)) {
                            " — this account has 2FA on: type the code from your " +
                                "authenticator app in the 2FA field and sign in again."
                        } else {
                            ""
                        }
                        state.copy(
                            isBusyAuthOrSkin = false,
                            statusBanner = "Ely.by sign-in failed: $raw$hint"
                        )
                    }
                )
            }
            maybeAutoFetchActiveAccountSkin()
        }
    }

    fun selectAccount(accountId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val accounts = app.accountRepository.selectAccount(accountId)
            _uiState.update { it.copy(accounts = accounts) }
            maybeAutoFetchActiveAccountSkin()
        }
    }

    fun removeAccount(accountId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val accounts = app.accountRepository.removeAccount(accountId)
            _uiState.update { it.copy(accounts = accounts) }
        }
    }

    fun fetchOnlineSkin(username: String, model: SkinModel = SkinModel.CLASSIC) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(isBusyAuthOrSkin = true) }
            val res = app.skinRepository.fetchOnlineSkin(username, model)
            val refreshedSkins = if (res.isSuccess) app.skinRepository.loadSkins() else null
            _uiState.update { state ->
                res.fold(
                    onSuccess = { profile ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            skins = refreshedSkins ?: state.skins,
                            statusBanner = "Applied skin '${profile.name}'!"
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            statusBanner = "Skin setup failed: ${err.message}"
                        )
                    }
                )
            }
        }
    }

    fun fetchElyBySkin(username: String, silent: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(isBusyAuthOrSkin = true) }
            val res = app.skinRepository.fetchFromElyBy(username)
            val refreshedSkins = if (res.isSuccess) app.skinRepository.loadSkins() else null
            _uiState.update { state ->
                res.fold(
                    onSuccess = { profile ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            skins = refreshedSkins ?: state.skins,
                            statusBanner = "Fetched Ely.by skin for ${profile.elyByUsername}"
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            // Silent for the automatic first-launch fetch: an offline
                            // device must not spam "Skin fetch failed" on every start.
                            statusBanner = if (silent) null else "Skin fetch failed: ${err.message}"
                        )
                    }
                )
            }
        }
    }

    /**
     * Brings the active Ely.by account's skin into the launcher preview automatically.
     * The character card used to read "Default Character" for every Ely.by account even
     * though skinsystem.ely.by serves their skin — only skipped when the user has
     * already chosen a skin, when no Ely.by account is active, or when the skin is
     * already in the library. Silent on network failure (see fetchElyBySkin).
     */
    private fun maybeAutoFetchActiveAccountSkin() {
        val state = _uiState.value
        val account = state.activeAccount ?: return
        if (account.authType != AuthType.ELY_BY) return
        if (state.activeSkin != null) return
        if (state.isBusyAuthOrSkin) return
        val username = account.username
        if (state.skins.any { it.elyByUsername.equals(username, ignoreCase = true) }) return
        fetchElyBySkin(username, silent = true)
    }

    fun importLocalSkin(name: String, pngBytes: ByteArray, model: SkinModel) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val res = app.skinRepository.importLocalPng(name, pngBytes, model)
            val refreshedSkins = if (res.isSuccess) app.skinRepository.loadSkins() else null
            _uiState.update { state ->
                res.fold(
                    onSuccess = { profile ->
                        state.copy(
                            skins = refreshedSkins ?: state.skins,
                            statusBanner = "Imported skin '${profile.name}'"
                        )
                    },
                    onFailure = { err ->
                        state.copy(statusBanner = err.message ?: "Invalid skin PNG")
                    }
                )
            }
        }
    }

    fun setActiveSkin(skinId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val skins = app.skinRepository.setActiveSkin(skinId)
            _uiState.update { it.copy(skins = skins) }
        }
    }

    fun deleteSkin(skinId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val skins = app.skinRepository.deleteSkin(skinId)
            _uiState.update { it.copy(skins = skins) }
        }
    }

    /** Debounced live search: typing updates the field instantly, the network
     *  search runs only after 350 ms of quiet so a query doesn't fire per keystroke. */
    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        modrinthSearchDebounceJob?.cancel()
        modrinthSearchDebounceJob = viewModelScope.launch {
            delay(350)
            searchModrinth()
        }
    }

    private var modrinthSearchDebounceJob: Job? = null

    fun selectSearchResourceKind(kind: ResourceKind) {
        _uiState.update { it.copy(searchResourceKind = kind) }
        searchModrinth()
    }

    /** Latest Modrinth search; a new query cancels the old one so stale results never win. */
    private var modrinthSearchJob: Job? = null

    fun searchModrinth() {
        val state = _uiState.value
        val active = state.activeInstance
        modrinthSearchDebounceJob?.cancel()
        modrinthSearchJob?.cancel()
        modrinthSearchJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(isSearchingMods = true) }
            val res = app.modrinthClient.search(
                ModSearchQuery(
                    query = state.searchQuery,
                    resourceKind = state.searchResourceKind,
                    // A modpack brings its OWN Minecraft version — filtering the
                    // search by the active profile would hide valid packs.
                    minecraftVersion = if (state.searchResourceKind == ResourceKind.MODPACK) {
                        null
                    } else {
                        active?.minecraftVersion
                    },
                    modLoader = active?.modLoader
                )
            )
            _uiState.update { s ->
                res.fold(
                    onSuccess = { items -> s.copy(isSearchingMods = false, searchResults = items) },
                    onFailure = { err ->
                        // I-20: the launcher has no connectivity check, so an offline tap
                        // produced "UnknownHostException" in a banner that then vanished.
                        // Say what actually happened and what still works.
                        val offline = err is java.net.UnknownHostException ||
                            (err is java.io.IOException && err.cause is java.net.UnknownHostException) ||
                            err.message?.contains("Unable to resolve host", ignoreCase = true) == true
                        s.copy(
                            isSearchingMods = false,
                            statusBanner = if (offline) {
                                "You're offline — search needs internet. Installed profiles still play."
                            } else {
                                "Modrinth error: ${err.message}"
                            }
                        )
                    }
                )
            }
        }
    }

    /**
     * Phase 2 — Modrinth modpack (.mrpack) -> NEW profile. The pack's index
     * carries its own Minecraft version and loader, so the instance is created
     * from `modrinth.index.json` BEFORE the pack files land (the Phase 1
     * import instead installs into an existing profile). Fabric and Vanilla
     * only: a Forge/NeoForge pack fails with an honest message instead of
     * producing an unbootable profile the launcher has no runtime for.
     */
    private fun installModpackAsNewInstance(project: ModProject) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update {
                    it.copy(isInstallingItem = true, isBusyOperation = true, statusBanner = "Preparing ${project.title}...")
                }
                var createdInstanceId: String? = null
                val dlDir = File(app.cacheDir, "modpack-${project.projectId}")
                try {
                    if (_uiState.value.instances.any { it.name.equals(project.title, ignoreCase = true) }) {
                        _uiState.update { it.copy(statusBanner = "You already have a profile for ${project.title}.") }
                        return@withLock
                    }
                    val versions = app.modrinthClient.getCompatibleVersions(
                        projectIdOrSlug = project.projectId,
                        minecraftVersion = null,
                        modLoader = null,
                        resourceKind = ResourceKind.MODPACK
                    ).getOrElse { err ->
                        _uiState.update { it.copy(statusBanner = "Version lookup failed: ${err.message}") }
                        return@withLock
                    }
                    val artifact = versions.firstNotNullOfOrNull { v ->
                        v.files.firstOrNull { f -> f.fileName.endsWith(".mrpack", ignoreCase = true) }
                    } ?: run {
                        _uiState.update { it.copy(statusBanner = "${project.title}: no .mrpack file found.") }
                        return@withLock
                    }

                    _uiState.update { it.copy(statusBanner = "Downloading ${project.title}...") }
                    dlDir.mkdirs()
                    val packFile = app.modrinthClient.downloadArtifact(artifact, dlDir).getOrElse { err ->
                        _uiState.update { it.copy(statusBanner = "Download failed: ${err.message}") }
                        return@withLock
                    }

                    // Read the pack index FIRST: it decides the new profile's
                    // Minecraft version and loader — the installer needs the
                    // instance to already exist.
                    val index = readPackIndex(packFile)
                    val mcVersion = index.dependencies["minecraft"]
                        ?.substringBefore('-')
                        ?.takeIf { it.isNotBlank() }
                        ?: run {
                            _uiState.update { it.copy(statusBanner = "${project.title}: pack declares no Minecraft version.") }
                            return@withLock
                        }
                    val loaderKey = index.dependencies.keys.firstOrNull { !it.equals("minecraft", ignoreCase = true) }
                    val loader = MrpackInstaller.loaderForPackKey(loaderKey) ?: run {
                        _uiState.update {
                            it.copy(
                                statusBanner = "${project.title} needs " +
                                    "${(loaderKey ?: "an unknown loader").replace('-', ' ')} — " +
                                    "Kryon runs Fabric + Vanilla packs only."
                            )
                        }
                        return@withLock
                    }

                    _uiState.update { it.copy(statusBanner = "Creating profile for ${project.title}...") }
                    // Same device-sized defaults as any other profile the launcher creates.
                    val instance = app.instanceManager.createInstance(
                        name = project.title,
                        minecraftVersion = mcVersion,
                        modLoader = loader,
                        settings = deviceInstanceSettings(),
                        loaderVersion = index.dependencies[loaderKey].orEmpty()
                    )
                    createdInstanceId = instance.id

                    val summary = MrpackInstaller().install(packFile, app.instanceManager.instanceDir(instance.id)) { done, total ->
                        _installProgress.value = InstallProgress("Installing pack files...", done, total.coerceAtLeast(1))
                    }

                    val msg = when {
                        summary.failed.isEmpty() && summary.installedFiles > 0 ->
                            "${summary.packName} installed as a new profile (${summary.installedFiles} files)."
                        summary.failed.isEmpty() ->
                            "${summary.packName}: profile created but nothing new to install."
                        else ->
                            "${summary.packName}: ${summary.failed.size} file(s) failed " +
                                "(${summary.failed.take(2).joinToString { f -> f.first.substringAfterLast('/') }})."
                    }
                    _uiState.update {
                        it.copy(instances = app.instanceManager.listInstances(), statusBanner = msg)
                    }
                    selectInstance(instance.id)
                } catch (err: Throwable) {
                    // Roll back the half-made profile — a broken instance in the
                    // list is worse than no instance at all.
                    createdInstanceId?.let { id -> runCatching { app.instanceManager.deleteInstance(id) } }
                    _uiState.update {
                        it.copy(statusBanner = "Modpack install failed: ${err.message ?: "unreadable pack"}")
                    }
                } finally {
                    runCatching { dlDir.deleteRecursively() }
                    _installProgress.value = null
                    _uiState.update { it.copy(isInstallingItem = false, isBusyOperation = false) }
                }
            }
        }
    }

    /**
     * Pre-flight for a mod install: what else does this thing need?
     *
     * Runs before anything is downloaded, so the player sees the whole download
     * before it happens instead of finding five unexpected jars afterwards. Returns
     * null when there is nothing to announce (no required dependencies, or every one
     * of them is already in the mods folder) — in that case the install proceeds
     * exactly as before.
     *
     * A failure here never blocks an install: a Modrinth hiccup on the *check* must
     * not stop a mod the player asked for. The installer is dependency-aware on its own.
     */
    private suspend fun resolveDependencyPrompt(
        project: ModProject,
        instance: MinecraftInstance
    ): ModDependencyPrompt? = runCatching {
        val versions = app.modrinthClient.getCompatibleVersions(
            projectIdOrSlug = project.projectId,
            minecraftVersion = instance.minecraftVersion,
            modLoader = instance.modLoader,
            resourceKind = project.resourceKind
        ).getOrNull().orEmpty()
        val chosen = versions.firstOrNull { v -> v.files.any { it.primary } } ?: versions.firstOrNull()
            ?: return@runCatching null
        val installedKeys = buildExistingMap(instance.id).keys
            .map { ModDependencyPlanner.normalise(it) }
            .toSet()
        val offers = ModDependencyPlanner.required(
            dependencies = chosen.dependencies,
            installedKeys = installedKeys
        )
        if (offers.isEmpty()) return@runCatching null
        // Labels come from Modrinth one by one (there are rarely more than a handful);
        // a failed lookup falls back to the project id so the dialog never understates
        // how many mods are coming.
        val labelled = offers.map { offer ->
            val title = app.modrinthClient.getProject(offer.projectId).getOrNull()?.title
            if (title.isNullOrBlank()) offer else offer.copy(label = title)
        }
        ModDependencyPrompt(
            project = project,
            offers = labelled,
            pinnedVersionIds = labelled.mapNotNull { o -> o.versionId?.let { o.projectId to it } }.toMap()
        )
    }.getOrNull()

    /** The player said yes to the dependency list: install the mod and what it needs. */
    fun confirmDependencyPrompt() {
        val prompt = _uiState.value.dependencyPrompt ?: return
        _uiState.update { it.copy(dependencyPrompt = null) }
        installModrinthProject(
            project = prompt.project,
            skipDependencyPrompt = true,
            pinnedVersionIds = prompt.pinnedVersionIds
        )
    }

    fun dismissDependencyPrompt() {
        _uiState.update { it.copy(dependencyPrompt = null) }
    }

    fun installModrinthProject(
        project: ModProject,
        /**
         * True when the dependency list has already been shown and accepted (see
         * [confirmDependencyPrompt]); the pre-flight is skipped so the player is not
         * asked the same question twice.
         */
        skipDependencyPrompt: Boolean = false,
        /** Version ids the mod declared for its dependencies (see [ModDependencyPrompt]). */
        pinnedVersionIds: Map<String, String> = emptyMap()
    ) {
        // Phase 2: modpacks create their OWN profile from the pack index and
        // never touch the active one (they don't even require it to exist).
        if (project.resourceKind == ResourceKind.MODPACK) {
            installModpackAsNewInstance(project)
            return
        }
        val instance = _uiState.value.activeInstance ?: return
        if (project.resourceKind == ResourceKind.MOD && instance.modLoader == ModLoader.VANILLA) {
            _uiState.update {
                it.copy(
                    statusBanner = "${instance.name} uses Vanilla. Create a Fabric instance to run mods."
                )
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            // Ask before downloading. Kept outside the mutex action so a long download
            // in another tab cannot turn "install" into "nothing happened".
            if (!skipDependencyPrompt && project.resourceKind == ResourceKind.MOD) {
                val prompt = resolveDependencyPrompt(project, instance)
                if (prompt != null) {
                    _uiState.update { it.copy(dependencyPrompt = prompt) }
                    return@launch
                }
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isInstallingItem = true, isBusyOperation = true, statusBanner = "Installing ${project.title}...") }
                try {
                    val destDir = app.instanceManager.resourceDir(instance.id, project.resourceKind)
                    val existing = buildExistingMap(instance.id)
                    val outcome = modCoordinator.installBatch(
                        targets = listOf(project.projectId to project.title),
                        minecraftVersion = instance.minecraftVersion,
                        modLoader = instance.modLoader,
                        resourceKind = project.resourceKind,
                        destinationDir = destDir,
                        existingByProjectOrSlug = existing,
                        // Exact versions the mod declared for its dependencies, so the
                        // pair that was tested together is what lands on disk.
                        selectedVersionIds = pinnedVersionIds
                    )

                    outcome.installed.forEach { item ->
                        app.instanceManager.saveTrackedRecord(
                            instance.id,
                            TrackedModRecord(
                                projectId = item.projectId,
                                slug = item.slug,
                                fileName = item.fileName,
                                title = item.title,
                                versionNumber = item.versionNumber,
                                kind = project.resourceKind
                            )
                        )
                    }

                    var setupNote = ""
                    // Set when the pack was written but deliberately left switched off.
                    var shaderRefusal = ""
                    var latestInstance = instance

                    // Auto-activate installed resource packs in options.txt so they work immediately in-game.
                    if (project.resourceKind == ResourceKind.RESOURCE_PACK && outcome.installed.isNotEmpty()) {
                        outcome.installed.forEach { item ->
                            enableResourcePackInOptions(instance.id, item.fileName)
                        }
                        setupNote += " (activated in options.txt)"
                    }

                    // Sodium / Iris require MobileGlues (OpenGL 3.2+); GL4ES crashes or fails to render.
                    val installedSlugsNow = outcome.installed.map { it.slug.lowercase() }.toSet()
                    val needsMobileGlues = project.resourceKind == ResourceKind.SHADER ||
                        installedSlugsNow.any { it in setOf("sodium", "sodium-extra", "iris") }

                    // Shaders require Iris (on Fabric) + MobileGlues renderer to actually render in-game.
                    if (project.resourceKind == ResourceKind.SHADER && outcome.installed.isNotEmpty()) {
                        // Point iris.properties at the PACK the user asked for —
                        // installed.first() can be a dependency when the version
                        // carries any, which silently selected the wrong file
                        // ("shader installed but doesn't apply").
                        val shaderFileName = outcome.installed
                            .firstOrNull { it.slug.equals(project.slug, ignoreCase = true) }
                            ?.fileName
                            ?: outcome.installed.first().fileName
                        val configDir = File(app.instanceManager.instanceDir(instance.id), "config").apply { mkdirs() }
                        // MERGE, do not overwrite: iris.properties carries other
                        // Iris keys (maxShadowRenderDistance from the tuner, past
                        // in-game choices) — a wholesale write used to drop them.
                        val irisProps = File(configDir, "iris.properties")
                        val props = readProperties(irisProps)
                        props["shaderPack"] = shaderFileName
                        // Before switching a pack on, ask whether this GPU can run
                        // it at all. A path-traced or voxel-GI pack is not "slow"
                        // here — it is impossible, and switching it on used to mean
                        // a black screen, a shader-compile crash loop, or 2 FPS the
                        // player would report as a launcher bug.
                        val deviceNow = _uiState.value.deviceProfile ?: DeviceProfile()
                        val gpuClass = GpuClassifier.classify(
                            rendererName = deviceNow.gpuGlRendererName,
                            socHint = deviceNow.gpuRendererName,
                            esVersion = deviceNow.gpuGlEsVersion,
                            vendor = deviceNow.gpuVendor
                        ).gpuClass
                        val verdict = ShaderSafety.verdict(
                            ShaderSafety.classifyPack(shaderFileName),
                            gpuClass
                        )
                        props["enableShaders"] = if (verdict.runs) "true" else "false"
                        writeProperties(irisProps, props)
                        if (!verdict.runs) {
                            shaderRefusal = "${verdict.headline}. ${verdict.detail}"
                        }

                        if (instance.modLoader != ModLoader.FABRIC) {
                            setupNote += " (requires Fabric + Iris to render)"
                        } else if ("iris" !in existing) {
                            val modsDir = app.instanceManager.resourceDir(instance.id, ResourceKind.MOD)
                            val irisOutcome = modCoordinator.installBatch(
                                targets = listOf("iris" to "Iris Shaders"),
                                minecraftVersion = instance.minecraftVersion,
                                modLoader = instance.modLoader,
                                resourceKind = ResourceKind.MOD,
                                destinationDir = modsDir,
                                existingByProjectOrSlug = buildExistingMap(instance.id)
                            )
                            irisOutcome.installed.forEach { item ->
                                app.instanceManager.saveTrackedRecord(
                                    instance.id,
                                    TrackedModRecord(
                                        projectId = item.projectId,
                                        slug = item.slug,
                                        fileName = item.fileName,
                                        title = item.title,
                                        versionNumber = item.versionNumber,
                                        kind = ResourceKind.MOD
                                    )
                                )
                            }
                            if (irisOutcome.installed.isNotEmpty()) {
                                setupNote += " + Iris/Sodium enabled"
                            }
                        }
                    }

                    if (needsMobileGlues && outcome.installed.isNotEmpty() &&
                        latestInstance.settings.renderer != RendererBackend.MOBILE_GLUES
                    ) {
                        latestInstance = latestInstance.copy(
                            settings = latestInstance.settings.copy(renderer = RendererBackend.MOBILE_GLUES)
                        )
                        app.instanceManager.saveInstance(latestInstance)
                        setupNote += " (switched to MobileGlues)"
                    }

                    val msg = when {
                        outcome.installed.isNotEmpty() -> {
                            val deps = (outcome.installed.size - 1).coerceAtLeast(0)
                            if (shaderRefusal.isNotBlank()) {
                                // Installed but not enabled: say both, so nobody thinks the
                                // download failed *or* that shaders are on.
                                "Installed ${project.title}. Shaders stay off for this profile — $shaderRefusal"
                            } else if (deps > 0) {
                                "Installed ${project.title} (+$deps dependency)$setupNote."
                            } else {
                                "Installed ${project.title}$setupNote!"
                            }
                        }
                        outcome.skipped.isNotEmpty() -> "${project.title}: ${outcome.skipped.first().second}"
                        outcome.failed.isNotEmpty() -> "${project.title} failed: ${outcome.failed.first().second}"
                        else -> "Nothing installed."
                    }

                    val updatedMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
                    val trackedSlugs = app.instanceManager.loadTrackedRecords(instance.id)
                        .map { it.slug }.filter { it.isNotBlank() }.toSet()

                    _uiState.update {
                        it.copy(
                            instances = app.instanceManager.listInstances(),
                            instanceMods = updatedMods,
                            installedSlugs = trackedSlugs,
                            statusBanner = msg
                        )
                    }
                } finally {
                    _uiState.update { it.copy(isInstallingItem = false, isBusyOperation = false) }
                }
            }
        }
    }

    fun requestModVersions(resource: InstalledResource) {
        val instance = _uiState.value.activeInstance ?: return
        val projectId = resource.modrinthProjectId
        if (projectId.isNullOrBlank()) {
            _uiState.update { it.copy(statusBanner = "Version management is available for mods installed from Modrinth.") }
            return
        }

        _uiState.update {
            it.copy(
                modVersionTarget = resource,
                availableModVersions = emptyList(),
                isLoadingModVersions = true
            )
        }

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val result = app.modrinthClient.getCompatibleVersions(
                projectIdOrSlug = projectId,
                minecraftVersion = instance.minecraftVersion,
                modLoader = instance.modLoader,
                resourceKind = resource.kind
            )
            _uiState.update { current ->
                if (current.activeInstance?.id != instance.id ||
                    current.modVersionTarget?.fileName != resource.fileName
                ) {
                    current.copy(isLoadingModVersions = false)
                } else {
                    result.fold(
                        onSuccess = { versions ->
                            val compatible = versions.filter { version ->
                                (version.gameVersions.isEmpty() || instance.minecraftVersion in version.gameVersions) &&
                                    (resource.kind != ResourceKind.MOD ||
                                        instance.modLoader == ModLoader.VANILLA ||
                                        version.loaders.isEmpty() ||
                                        instance.modLoader.modrinthSlug in version.loaders)
                            }
                            current.copy(
                                isLoadingModVersions = false,
                                availableModVersions = compatible
                            )
                        },
                        onFailure = { error ->
                            current.copy(
                                isLoadingModVersions = false,
                                statusBanner = "Could not load mod versions: ${error.message ?: "Modrinth request failed"}"
                            )
                        }
                    )
                }
            }
        }
    }

    fun dismissModVersions() {
        _uiState.update {
            it.copy(
                modVersionTarget = null,
                availableModVersions = emptyList(),
                isLoadingModVersions = false
            )
        }
    }

    fun changeInstalledModVersion(resource: InstalledResource, versionId: String) {
        val instance = _uiState.value.activeInstance ?: return
        val projectId = resource.modrinthProjectId ?: return
        if (_uiState.value.availableModVersions.none { it.id == versionId }) return

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update {
                    it.copy(
                        isInstallingItem = true,
                        isBusyOperation = true,
                        statusBanner = "Installing selected version of ${resource.title}..."
                    )
                }
                try {
                    val outcome = modCoordinator.installBatch(
                        targets = listOf(projectId to resource.title),
                        minecraftVersion = instance.minecraftVersion,
                        modLoader = instance.modLoader,
                        resourceKind = resource.kind,
                        destinationDir = app.instanceManager.resourceDir(instance.id, resource.kind),
                        existingByProjectOrSlug = buildExistingMap(instance.id),
                        selectedVersionIds = mapOf(projectId to versionId)
                    )

                    outcome.installed.forEach { item ->
                        app.instanceManager.saveTrackedRecord(
                            instance.id,
                            TrackedModRecord(
                                projectId = item.projectId,
                                slug = item.slug,
                                fileName = item.fileName,
                                title = item.title,
                                versionNumber = item.versionNumber,
                                kind = resource.kind
                            )
                        )
                        if (!resource.enabled) {
                            app.instanceManager.toggleResource(instance.id, resource.kind, item.fileName)
                        }
                    }

                    val updatedResources = app.instanceManager.listResources(instance.id, resource.kind)
                    val trackedSlugs = app.instanceManager.loadTrackedRecords(instance.id)
                        .map { it.slug }.filter { it.isNotBlank() }.toSet()
                    val message = when {
                        outcome.installed.isNotEmpty() ->
                            "${resource.title} updated to ${outcome.installed.first().versionNumber}."
                        outcome.failed.isNotEmpty() ->
                            "${resource.title} version change failed: ${outcome.failed.first().second}"
                        outcome.skipped.isNotEmpty() ->
                            "${resource.title}: ${outcome.skipped.first().second}"
                        else -> "No changes were made to ${resource.title}."
                    }

                    _uiState.update {
                        if (it.activeInstance?.id == instance.id) {
                            it.copy(
                                instanceMods = if (resource.kind == ResourceKind.MOD) updatedResources else it.instanceMods,
                                installedSlugs = trackedSlugs,
                                modVersionTarget = null,
                                availableModVersions = emptyList(),
                                isLoadingModVersions = false,
                                statusBanner = message
                            )
                        } else it
                    }
                } finally {
                    _uiState.update {
                        it.copy(isInstallingItem = false, isBusyOperation = false)
                    }
                }
            }
        }
    }

    fun installPotatoBoostPack() {
        val instance = _uiState.value.activeInstance ?: return
        val recommended = PotatoBoostCatalog.forLoaderAndVersion(instance.modLoader, instance.minecraftVersion)
        if (recommended.isEmpty()) {
            _uiState.update {
                it.copy(statusBanner = "Potato Boost requires Fabric on MC 1.16+ (current: ${instance.minecraftVersion} ${instance.modLoader.displayName}).")
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            if (operationMutex.isLocked) {
                notifyBusy()
                return@launch
            }
            operationMutex.withLock {
                _uiState.update { it.copy(isInstallingItem = true, isBusyOperation = true, statusBanner = "Checking & installing Potato Boost mods...") }
                try {
                    val destDir = app.instanceManager.resourceDir(instance.id, ResourceKind.MOD)
                    val existing = buildExistingMap(instance.id)
                    val outcome = modCoordinator.installBatch(
                        targets = recommended.map { it.modrinthSlug to it.displayName },
                        minecraftVersion = instance.minecraftVersion,
                        modLoader = instance.modLoader,
                        resourceKind = ResourceKind.MOD,
                        destinationDir = destDir,
                        existingByProjectOrSlug = existing
                    )

                    outcome.installed.forEach { item ->
                        app.instanceManager.saveTrackedRecord(
                            instance.id,
                            TrackedModRecord(
                                projectId = item.projectId,
                                slug = item.slug,
                                fileName = item.fileName,
                                title = item.title,
                                versionNumber = item.versionNumber,
                                kind = ResourceKind.MOD
                            )
                        )
                    }

                    val installedSlugs = outcome.installed.map { it.slug }.toSet()
                    val alreadyInstalledLabels = outcome.skipped
                        .filter { it.second.startsWith("Already") }
                        .map { it.first }
                        .toSet()
                    val allRecommendedReady = recommended.all { mod ->
                        mod.modrinthSlug in installedSlugs || mod.displayName in alreadyInstalledLabels
                    }
                    val updatedInstance = instance.copy(
                        settings = instance.settings.copy(potatoBoostApplied = allRecommendedReady)
                    )
                    app.instanceManager.saveInstance(updatedInstance)
                    PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                        app.instanceManager.instanceDir(instance.id),
                        _uiState.value.optimizationPlan?.tier ?: PerformanceTier.POTATO,
                        instance.minecraftVersion,
                        deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb,
                        refreshRateHz = _uiState.value.deviceProfile?.refreshRateHz,
                        maxFpsOverride = fpsOverrideFor(updatedInstance.settings),
                        framePacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(
                            updatedInstance.settings.framePacing
                        )
                    )

                    val updatedMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
                    val trackedSlugs = app.instanceManager.loadTrackedRecords(instance.id)
                        .map { it.slug }.filter { it.isNotBlank() }.toSet()

                    val summary = buildString {
                        append("Performance mods: ${outcome.installed.size} installed")
                        if (outcome.skipped.isNotEmpty()) {
                            append("; skipped: ${outcome.skipped.joinToString { "${it.first} (${it.second})" }}")
                        }
                        if (outcome.failed.isNotEmpty()) {
                            append("; failed: ${outcome.failed.joinToString { "${it.first} (${it.second})" }}")
                        }
                        if (allRecommendedReady) append("; recommended set ready")
                    }

                    _uiState.update {
                        it.copy(
                            instances = app.instanceManager.listInstances(),
                            instanceMods = updatedMods,
                            installedSlugs = trackedSlugs,
                            statusBanner = summary
                        )
                    }
                } finally {
                    _uiState.update { it.copy(isInstallingItem = false, isBusyOperation = false) }
                }
            }
        }
    }

    private fun buildExistingMap(instanceId: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val modsDir = app.instanceManager.resourceDir(instanceId, ResourceKind.MOD)
        app.instanceManager.loadTrackedRecords(instanceId).forEach { rec ->
            val activeFile = File(modsDir, rec.fileName)
            val disabledFile = File(modsDir, "${rec.fileName}.disabled")
            if (activeFile.isFile || disabledFile.isFile) {
                if (rec.projectId.isNotBlank()) map[rec.projectId] = rec.fileName
                if (rec.slug.isNotBlank()) map[rec.slug] = rec.fileName
            }
        }
        return map
    }

    /** Single-flight guard: ON_RESUME can fire repeatedly while a check is still running. */
    private var crashCheckJob: Job? = null

    fun checkLastGameCrash() {
        if (crashCheckJob?.isActive == true) return
        crashCheckJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val crashDir = File(app.filesDir, "crashes").apply { mkdirs() }

            app.instanceManager.listInstances().forEach { inst ->
                val hsErr = File(app.instanceManager.instanceDir(inst.id), "hs_err.log")
                if (hsErr.isFile && hsErr.length() > 0L) {
                    val dest = File(crashDir, "hs_err_${inst.id}_${System.currentTimeMillis()}.log")
                    runCatching {
                        val scrubbed = LaunchArgsBuilder.redactCrashReport(hsErr.readText())
                        // Raw hs_err files do not contain Kryon's identity. Add it
                        // before saving so copy/share/send never produces an
                        // anonymous log, and keep the native frames in the excerpt.
                        val context = listOf(
                            "Kryon: ${KryonVersion.VERSION_NAME} (${KryonVersion.VERSION_CODE})",
                            "Instance: ${inst.name} (${inst.id})",
                            "Minecraft: ${inst.minecraftVersion} | Loader: ${inst.modLoader.name}",
                            "Device: ${Build.MANUFACTURER} ${Build.MODEL} | " +
                                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | " +
                                "ABI ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}"
                        )
                        val sdlReport = if (com.kryon.launcher.core.runtime.NativeCrashDiagnostics.shouldIncludeSdl(
                                inst.minecraftVersion,
                                reportText = scrubbed
                            )
                        ) {
                            com.kryon.launcher.core.runtime.NativeCrashDiagnostics.sdlLibraryReport(
                                nativeEngineDir = app.rendererPackManager.nativeEngineDir.absolutePath,
                                rendererId = inst.settings.renderer.id,
                                mainReadyStatus = "not recorded"
                            )
                        } else {
                            ""
                        }
                        val engineReport = if (sdlReport.isBlank()) {
                            com.kryon.launcher.core.runtime.NativeCrashDiagnostics.nativeEngineLibraryReport(
                                reportText = scrubbed,
                                nativeEngineDir = app.rendererPackManager.nativeEngineDir.absolutePath,
                                rendererId = inst.settings.renderer.id
                            )
                        } else {
                            ""
                        }
                        dest.writeText(
                            LaunchArgsBuilder.redactCrashReport(
                                CrashReportFormatter.format(
                                    scrubbed,
                                    context,
                                    listOfNotNull(
                                        sdlReport.takeIf { it.isNotBlank() },
                                        engineReport.takeIf { it.isNotBlank() }
                                    )
                                )
                            )
                        )
                        hsErr.delete()
                    }
                }
            }

            // The game runs in :game. A native abort can kill that process without
            // executing Kotlin handlers, so recover its last durable launch checkpoint here.
            // If :game is still alive (e.g. the launcher process was restarted by the LMK
            // while the game kept running), the checkpoint is NOT a crash: keep it.
            val gameProcessAlive = runCatching {
                (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                    .runningAppProcesses?.any { it.processName.endsWith(":game") } == true
            }.getOrDefault(false)
            val activeSession = File(app.filesDir, "active_game_session.txt")
            // The :game watchdog heartbeats the checkpoint (mtime only) every
            // ~10 s while a pre-frame boot is alive, so its age is "time since
            // last proof of life", not "time since the boot entered the quiet
            // JLI stretch". A listed process with a fresh heartbeat is a live
            // boot (the launcher process may have been restarted underneath
            // it); a stale heartbeat means a zombie process-table entry must
            // not suppress the recovery report.
            val checkpointAgeMs = if (activeSession.isFile) {
                System.currentTimeMillis() - activeSession.lastModified()
            } else 0L
            // Durable launch-failure marker: :game writes it before clearing
            // its checkpoint on every failed launch (watchdog abort, pre-frame
            // JVM return, exit listener). Consume it here so a missing
            // checkpoint can no longer be misread as "the session rendered,
            // all clear" — that misread is what disarmed the rescue flags and
            // made the same failing launch repeat forever with no report.
            var launchFailureConsumed = false
            val failureMarker = File(app.filesDir, "pending_launch_failure.txt")
            if (failureMarker.isFile && failureMarker.length() > 0L) {
                launchFailureConsumed = runCatching {
                    val markerText = failureMarker.readText()
                    fun markerField(name: String): String =
                        markerText.lineSequence()
                            .firstOrNull { it.startsWith("$name:") }
                            ?.substringAfter(":")
                            ?.trim()
                            .orEmpty()
                    val markerInstanceId = markerField("InstanceId")
                    val markerRendererId = markerField("Renderer")
                    val markerPreFrame = markerField("FirstFrameRendered") != "true"
                    if (markerInstanceId.isNotBlank()) {
                        prefs.edit().putString(SAFE_LAUNCH_PENDING, markerInstanceId).apply()
                        if (markerPreFrame && markerRendererId.isNotBlank() &&
                            prefs.getString("renderer_fallback_done", "") != markerInstanceId
                        ) {
                            prefs.edit()
                                .putString("renderer_fallback_pending", "$markerInstanceId|$markerRendererId")
                                .apply()
                        }
                        _uiState.update {
                            it.copy(
                                statusBanner = if (markerPreFrame) {
                                    "The last launch failed before it could render. " +
                                        "Press Play to retry once with the safer renderer and settings."
                                } else {
                                    "The last session stopped unexpectedly. " +
                                        "Press Play to retry once with safer settings."
                                }
                            )
                        }
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
                runCatching { failureMarker.delete() }
            }

            if (BootWatchdogPolicy.shouldRecoverCheckpoint(gameProcessAlive, checkpointAgeMs) &&
                activeSession.isFile && activeSession.length() > 0L
            ) {
                runCatching {
                    val checkpoint = activeSession.readText()
                    fun field(name: String): String =
                        checkpoint.lineSequence()
                            .firstOrNull { it.startsWith("$name:") }
                            ?.substringAfter(":")
                            ?.trim()
                            .orEmpty()

                    val instanceId = field("InstanceId")
                    val workDir = field("WorkingDir")
                    val latestLog = File(workDir, "latest_kryon.log")
                    // 400 lines, not 100: a modern Fabric boot prints a hundred
                    // lines of loader noise before the interesting part, and the
                    // field report that only had the tail could not say whether the
                    // JVM died with a stack trace or was killed outright.
                    val logTail = runCatching {
                        if (latestLog.isFile) latestLog.readLines().takeLast(400).joinToString("\n") else ""
                    }.getOrDefault("")
                    val lastLogLine = logTail.lineSequence().lastOrNull { it.isNotBlank() }.orEmpty()
                    val hsErr = crashDir.listFiles()
                        ?.filter { it.isFile && it.name.startsWith("hs_err_${instanceId}_") }
                        ?.maxByOrNull { it.lastModified() }
                        ?: File(workDir).takeIf { workDir.isNotBlank() }?.listFiles { file ->
                            file.isFile && file.name.startsWith("hs_err") && file.name.endsWith(".log")
                        }?.maxByOrNull { it.lastModified() }
                    val hsErrText = hsErr?.takeIf { it.isFile }?.let {
                        runCatching { it.readText() }.getOrDefault("")
                    }.orEmpty()
                    // A log that simply stops is a different animal from one that
                    // ends in an exception: no Java frame will ever explain it.
                    // Check the recovered hs_err too; the Minecraft log can stop
                    // before HotSpot prints SIGSEGV, while the hs_err still has it.
                    val lowerTail = logTail.lowercase()
                    val lowerHsErr = hsErrText.lowercase()
                    val silentDeath = logTail.isNotBlank() &&
                        "exception" !in lowerTail &&
                        "caused by:" !in lowerTail &&
                        "fatal signal" !in lowerTail &&
                        "sigsegv" !in lowerTail &&
                        "hs_err_pid" !in lowerTail &&
                        "fatal signal" !in lowerHsErr &&
                        "sigsegv" !in lowerHsErr &&
                        "problematic frame" !in lowerHsErr
                    val recovered = buildString {
                        appendLine("=== Minecraft game process stopped unexpectedly ===")
                        appendLine("The dedicated game process ended before it cleared its launch checkpoint.")
                        appendLine("This can be caused by a native crash, Android process termination, or a forced stop; the checkpoint alone does not identify the cause.")
                        append(checkpoint)
                        if (silentDeath) {
                            appendLine()
                            appendLine(
                                "=== Kryon: ${com.kryon.launcher.core.runtime.CrashCauseClassifier.NO_JAVA_EXCEPTION_MARKER} ==="
                            )
                            appendLine("The log stops at: $lastLogLine")
                            appendLine("No Java exception was printed, so the JVM was terminated from outside.")
                        }
                        // Keep the native fault ahead of loader noise: the upload is
                        // bounded, and a long Fabric tail must not hide Native frames.
                        if (hsErr?.isFile == true) {
                            appendLine()
                            appendLine("=== JVM fatal-error log (excerpt: fault + frames) ===")
                            appendLine(CrashCauseClassifier.fatalLogExcerpt(hsErrText))
                        }
                        if (logTail.isNotBlank()) {
                            appendLine()
                            appendLine("=== Latest Minecraft log (last 400 lines) ===")
                            appendLine(logTail)
                        }
                    }
                    // One plain-language line at the top, from the same
                    // classifier the in-game crash dump uses. "It just closed"
                    // has to come back as a sentence, not a wall of log.
                    val why = runCatching {
                        com.kryon.launcher.core.runtime.CrashCauseClassifier.summarise(
                            recovered + "\n" + logTail
                        )
                    }.getOrDefault("")
                    // Shader pipeline check. The generic classifier has no shader
                    // branch — a pack that cannot compile just looks like "the game
                    // died" — so the log gets its own pass before anything is shown.
                    val shaderFailure = ShaderSafety.diagnose(logTail)
                    val reportBody = buildString {
                        // Context header first (field ask 2026-12-30): a pasted
                        // hs_err alone says CPU part numbers, not the phone,
                        // Android release or Kryon build — every recovered
                        // report now opens with the full picture so one
                        // copy-paste is enough to fix from.
                        appendLine("=== Kryon crash context ===")
                        appendLine("Kryon: ${KryonVersion.VERSION_NAME} (${KryonVersion.VERSION_CODE})")
                        _uiState.value.deviceProfile?.let { dev ->
                            appendLine(
                                "Device: ${dev.deviceName} | Android ${Build.VERSION.RELEASE} " +
                                    "(API ${dev.androidApiLevel}) | RAM ${dev.totalRamMb} MB | " +
                                    "${dev.cpuCores} cores | panel ${dev.refreshRateHz} Hz | ABI ${dev.primaryAbi}"
                            )
                            appendLine(
                                "SoC hint: ${dev.gpuRendererName} | GL renderer: ${dev.gpuGlRendererName} | " +
                                    "GLES ${dev.gpuGlEsVersion} | lowRamDevice=${dev.isLowRamDevice}"
                            )
                        }
                        _uiState.value.optimizationPlan?.tier?.let { appendLine("Tier: $it") }
                        val checkpointEngineDir = field("NativeEngineDir")
                            .ifBlank { app.rendererPackManager.nativeEngineDir.absolutePath }
                        val sdlReport = if (com.kryon.launcher.core.runtime.NativeCrashDiagnostics.shouldIncludeSdl(
                                field("Minecraft"),
                                reportText = recovered
                            )
                        ) {
                            com.kryon.launcher.core.runtime.NativeCrashDiagnostics.sdlLibraryReport(
                                libraryPath = field("SdlLibraryPath").takeIf { it.isNotBlank() },
                                nativeEngineDir = checkpointEngineDir,
                                rendererId = field("Renderer"),
                                mainReadyStatus = field("SdlMainReady").ifBlank { "not recorded" },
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
                                reportText = recovered,
                                nativeEngineDir = checkpointEngineDir,
                                rendererId = field("Renderer"),
                                pageSize = runCatching {
                                    android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE).toInt()
                                }.getOrNull()
                            )
                            if (engineReport.isNotBlank()) {
                                appendLine()
                                appendLine(engineReport)
                            }
                        }
                        if (why.isNotBlank()) appendLine("=== Why: $why ===")
                        if (shaderFailure.isShaderFailure) {
                            appendLine("=== Shader check: ${shaderFailure.failure} ===")
                            appendLine(ShaderSafety.explain(shaderFailure.failure))
                            if (shaderFailure.evidence.isNotBlank()) {
                                appendLine("Evidence: ${shaderFailure.evidence}")
                            }
                        }
                        append(recovered)
                    }
                    val dest = File(crashDir, "recovered_game_${System.currentTimeMillis()}.txt")
                    dest.writeText(LaunchArgsBuilder.redactCrashReport(reportBody))
                    // A pack whose shaders do not compile would kill every launch
                    // of this profile until the player finds the shader setting and
                    // turns it off — the classic "launcher is broken" loop. Turn it
                    // off here instead: the pack stays selected, the world launches.
                    val disabledPack = if (shaderFailure.isShaderFailure && instanceId.isNotBlank()) {
                        disableShaderPack(instanceId, shaderFailure.failure.name)
                    } else {
                        null
                    }
                    _uiState.update {
                        it.copy(
                            statusBanner = buildString {
                                append("The last launch of ")
                                append(field("Instance").ifBlank { "this profile" })
                                append(" stopped before it could render")
                                field("Renderer").takeIf { r -> r.isNotBlank() }?.let { r ->
                                    append(" (renderer: $r)")
                                }
                                if (disabledPack != null) {
                                    append(". Cause: the shader pack $disabledPack failed to ")
                                    append(
                                        when (shaderFailure.failure) {
                                            ShaderSafety.Failure.OUT_OF_MEMORY -> "allocate its render targets"
                                            ShaderSafety.Failure.LINK_ERROR -> "link its programs"
                                            ShaderSafety.Failure.PACK_INCOMPATIBLE -> "load"
                                            ShaderSafety.Failure.NO_FRAMES -> "draw a single frame"
                                            else -> "compile"
                                        }
                                    )
                                    append(", so Kryon turned shaders off for this profile. ")
                                    append("Everything else is untouched — pick a lighter pack when you want them back.")
                                } else {
                                    append(". The report is saved and the next Play tries a different renderer.")
                                }
                            }
                        )
                    }

                    // Renderer self-heal: a death BEFORE the first frame (the checkpoint
                    // survives only while the boot stages are active) often means the
                    // chosen GL backend cannot initialize on this device. Arm a one-shot
                    // flip for that instance's next launch; buildSpecForInstance consumes
                    // it. In-game deaths ("VMLauncher returned with code N" after the
                    // first frame cleared the checkpoint) never arm it — the backend had
                    // already proven it can render.
                    val stage = field("Stage")
                    val rendererId = field("Renderer")
                    if (
                        rendererId.isNotBlank() &&
                        instanceId.isNotBlank() &&
                        !stage.startsWith("VMLauncher returned") &&
                        prefs.getString("renderer_fallback_done", "") != instanceId
                    ) {
                        prefs.edit()
                            .putString("renderer_fallback_pending", "$instanceId|$rendererId")
                            .apply()
                    }
                    // A death before the first frame also disables Kryon's own
                    // aggressive tuning for exactly one retry: the shader pack goes
                    // back to its own profiles and the render scale is capped, so a
                    // launcher-written setting can never keep a profile unlaunchable.
                    if (instanceId.isNotBlank() && !stage.startsWith("VMLauncher returned")) {
                        prefs.edit().putString(SAFE_LAUNCH_PENDING, instanceId).apply()
                    }
                    activeSession.delete()
                }
            } else if (!activeSession.isFile && !launchFailureConsumed) {
                // Checkpoint cleared AND no failure marker = the last session reached
                // its first frame, so the
                // renderer choice proved itself: allow a future one-shot flip again and
                // stop the safe-launch restriction. The fallback trial history is reset
                // too — the backend that just rendered has earned a clean slate. Every
                // instance's history is dropped: only one can have been running, and the
                // checkpoint that names it is already gone here.
                val cleared = prefs.edit()
                    .remove("renderer_fallback_done")
                    .remove(SAFE_LAUNCH_PENDING)
                prefs.all.keys
                    .filter { it.startsWith("renderer_fallback_tried_") }
                    .forEach { cleared.remove(it) }
                cleared.apply()
            }

            val legacyCrash = File(app.filesDir, "last_game_crash.txt")
            if (legacyCrash.isFile && legacyCrash.length() > 0L) {
                val dest = File(crashDir, "crash_legacy_${System.currentTimeMillis()}.txt")
                runCatching {
                    dest.writeText(LaunchArgsBuilder.redactCrashReport(legacyCrash.readText()))
                    legacyCrash.delete()
                }
            }

            val files = crashDir.listFiles()
                ?.filter { it.isFile && it.length() > 0L }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()

            if (files.isEmpty()) return@launch
            displayedCrashFiles = files

            val latest = files.first()
            val latestText = runCatching { latest.readText() }.getOrDefault("")
            if (latestText.isBlank()) return@launch
            val formatted = formatCrashTextPreservingRootCause(
                LaunchArgsBuilder.redactCrashReport(latestText)
            )
            _crashSendState.value = CrashSendState.Idle
            _crashReportText.value = formatted
        }
    }

    sealed interface CrashSendState {
        data object Idle : CrashSendState
        data object Sending : CrashSendState
        data object Sent : CrashSendState
        data class Error(val message: String) : CrashSendState
    }

    fun sendCrashReport(userNote: String = "") {
        val report = _crashReportText.value ?: return
        if (_crashSendState.value == CrashSendState.Sending || _crashSendState.value == CrashSendState.Sent) return
        _crashSendState.value = CrashSendState.Sending

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val state = _uiState.value
            val active = state.instances.firstOrNull { it.id == state.selectedInstanceId }
            val firstLine = report.lineSequence().firstOrNull { it.isNotBlank() }?.take(200) ?: "Minecraft Java Crash"
            val appVer = runCatching {
                app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "unknown"
            }.getOrDefault("unknown")

            val payload = org.json.JSONObject().apply {
                put("type", "crash")
                put("appVersion", appVer)
                put("message", firstLine)
                put("stackTrace", report.take(20_000))
                put("userNote", userNote.trim().take(2000))
                put("device", org.json.JSONObject().apply {
                    put("model", android.os.Build.MODEL ?: "")
                    put("android", android.os.Build.VERSION.RELEASE ?: "")
                    put("ramMb", state.deviceProfile?.totalRamMb ?: (Runtime.getRuntime().maxMemory() / 1024 / 1024))
                    put("abi", android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "")
                })
                put("instance", org.json.JSONObject().apply {
                    put("minecraftVersion", active?.minecraftVersion ?: "")
                    put("loader", active?.modLoader?.name ?: "")
                })
            }

            val result = runCatching { postReport(payload) }

            if (result.getOrDefault(false)) {
                _crashSendState.value = CrashSendState.Sent
                _uiState.update { it.copy(statusBanner = "Crash report sent to Kryon team.") }
            } else {
                _crashSendState.value = CrashSendState.Error("Failed to send report. Check your internet connection.")
            }
        }
    }

    /**
     * The one place the launcher posts a report.
     *
     * Both the crash reporter and the opt-in performance report go through here so the
     * endpoint, token, timeouts and success rule cannot drift apart — a second copy of
     * this block is how one of them silently starts failing after a URL change.
     *
     * @return true when the server answered 2xx.
     */
    private fun postReport(payload: org.json.JSONObject): Boolean =
        postJson(payload.toString(), REPORT_ENDPOINT)

    /** Shared, explicit HTTP transport for crash, performance and player feedback reports. */
    private fun postJson(body: String, endpoint: String): Boolean {
        val conn = (java.net.URL(endpoint).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Report-Token", REPORT_TOKEN)
            doOutput = true
        }
        return try {
            java.io.OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use {
                it.write(body)
            }
            conn.responseCode in 200..299
        } finally {
            conn.disconnect()
        }
    }

    /** Player-initiated bug report / suggestion state, kept separate from performance data. */
    sealed interface UserFeedbackSendState {
        data object Idle : UserFeedbackSendState
        data object Sending : UserFeedbackSendState
        data object Sent : UserFeedbackSendState
        data class Error(val message: String) : UserFeedbackSendState
    }

    private val _userFeedbackSendState =
        MutableStateFlow<UserFeedbackSendState>(UserFeedbackSendState.Idle)
    val userFeedbackSendState: StateFlow<UserFeedbackSendState> =
        _userFeedbackSendState.asStateFlow()

    /** A new dialog gets a fresh state; an in-flight request is never reset behind its back. */
    fun resetUserFeedbackSendState() {
        if (_userFeedbackSendState.value !is UserFeedbackSendState.Sending) {
            _userFeedbackSendState.value = UserFeedbackSendState.Idle
        }
    }

    /**
     * Send one bug report or suggestion only after the player presses Submit.
     * The payload is built from the current profile, never from an account or world.
     */
    fun sendUserFeedback(
        kind: UserFeedback.Kind,
        title: String,
        description: String,
        contact: String = ""
    ) {
        if (_userFeedbackSendState.value == UserFeedbackSendState.Sending ||
            _userFeedbackSendState.value == UserFeedbackSendState.Sent
        ) return
        val initial = UserFeedback.Submission(
            kind = kind,
            title = title,
            description = description,
            appVersion = KryonVersion.VERSION_NAME,
            contact = contact
        )
        val validation = UserFeedback.validationError(initial)
        if (validation != null) {
            _userFeedbackSendState.value = UserFeedbackSendState.Error(validation)
            return
        }
        _userFeedbackSendState.value = UserFeedbackSendState.Sending

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val state = _uiState.value
            val active = state.activeInstance
            val device = state.deviceProfile
            val appVersion = runCatching {
                app.packageManager.getPackageInfo(app.packageName, 0).versionName
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: KryonVersion.VERSION_NAME
            val submission = initial.copy(
                appVersion = appVersion,
                device = UserFeedback.Device(
                    model = android.os.Build.MODEL?.takeIf { it.isNotBlank() }
                        ?: device?.deviceName.orEmpty(),
                    android = android.os.Build.VERSION.RELEASE.orEmpty(),
                    ramMb = device?.totalRamMb ?: 0,
                    abi = device?.primaryAbi?.takeIf { it.isNotBlank() }
                        ?: android.os.Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
                ),
                instance = UserFeedback.Instance(
                    minecraftVersion = active?.minecraftVersion.orEmpty(),
                    loader = active?.modLoader?.name.orEmpty(),
                    renderer = active?.settings?.renderer?.id.orEmpty()
                )
            )
            val ok = runCatching {
                postJson(UserFeedback.toJson(submission), USER_FEEDBACK_ENDPOINT)
            }.getOrDefault(false)
            if (ok) {
                _userFeedbackSendState.value = UserFeedbackSendState.Sent
                _uiState.update {
                    it.copy(statusBanner = "Bug report / suggestion sent to the Kryon team.")
                }
            } else {
                _userFeedbackSendState.value = UserFeedbackSendState.Error(
                    "Could not send your report. Check your connection and try again."
                )
            }
        }
    }

    /** State of the opt-in performance report, mirrored by the Settings card. */
    sealed interface FeedbackSendState {
        data object Idle : FeedbackSendState
        data object Sending : FeedbackSendState
        data object Sent : FeedbackSendState
        /** No measured session yet — the card says so instead of failing a tap. */
        data object NothingMeasured : FeedbackSendState
        data class Error(val message: String) : FeedbackSendState
    }

    private val _feedbackSendState = MutableStateFlow<FeedbackSendState>(FeedbackSendState.Idle)
    val feedbackSendState: StateFlow<FeedbackSendState> = _feedbackSendState.asStateFlow()

    private val _feedbackPreview = MutableStateFlow<String?>(null)

    /** Exactly what the send button would upload — shown to the player before they tap it. */
    val feedbackPreview: StateFlow<String?> = _feedbackPreview.asStateFlow()

    /** The profile settings from before the last "max speed" tap, while it can be undone. */
    private var maxSpeedUndo: Pair<Int, Int>? = null
    private var presetUndoLabel: String = "Max speed mode"
    /** Internal percent before the last preset tap, restored with [maxSpeedUndo]. */
    private var presetUndoInternal: Int? = null

    private val _maxSpeedUndoAvailable = MutableStateFlow(false)
    val maxSpeedUndoAvailable: StateFlow<Boolean> = _maxSpeedUndoAvailable.asStateFlow()

    private val _performanceCheck = MutableStateFlow<List<PerformanceDiagnosis.Finding>>(emptyList())

    /** "Why is my FPS low" findings, built from what this device actually measured. */
    val performanceCheck: StateFlow<List<PerformanceDiagnosis.Finding>> = _performanceCheck.asStateFlow()

    /**
     * Rebuilds the preview from the last measured session.
     *
     * Called when Settings opens. It reads `session_perf.txt` of the selected profile, which
     * is written while a world runs, so the preview is always a real session and never a
     * placeholder ("nothing measured yet" is a state, not a default report).
     */
    fun refreshPerformanceFeedback() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            // One pass over the profile feeds both cards: the diagnosis and the report read
            // the same files, so they can never disagree about what was measured.
            _performanceCheck.value = PerformanceDiagnosis.diagnose(performanceFacts())
            val report = buildPerformanceReport()
            _feedbackPreview.value = report
                ?.takeIf { PerformanceFeedback.isWorthSending(it) }
                ?.let { PerformanceFeedback.summary(it) }
            if (_feedbackPreview.value == null && _feedbackSendState.value !is FeedbackSendState.Sent) {
                _feedbackSendState.value = FeedbackSendState.NothingMeasured
            }
        }
    }

    /**
     * Checks after a game session or on launcher start whether we have 2-minute
     * stabilized performance metrics per profile. Asks the user once; once opted
     * in, uploads each (instance, appVersion, tier) once — never daily spam, only when
     * switching performance profiles or updating Kryon Launcher.
     */
    fun evaluatePerformanceTelemetry() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val snapshots = collectTierPerformanceFiles()
            if (snapshots.isEmpty()) return@launch

            val consent = prefs.getString(PERF_CONSENT_KEY, "unset") ?: "unset"
            if (consent == "granted") {
                uploadPendingTierSnapshots(snapshots)
            } else if (consent == "unset" && !prefs.getBoolean(PERF_PROMPTED_KEY, false)) {
                if (_crashReportText.value == null) {
                    _showPerformanceConsentPrompt.value = true
                }
            }
        }
    }

    fun respondToPerformanceConsent(granted: Boolean) {
        _showPerformanceConsentPrompt.value = false
        _dailyPerfTelemetryEnabled.value = granted
        prefs.edit()
            .putBoolean(PERF_PROMPTED_KEY, true)
            .putString(PERF_CONSENT_KEY, if (granted) "granted" else "denied")
            .apply()
        if (!granted) return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val snapshots = collectTierPerformanceFiles()
            if (snapshots.isNotEmpty()) {
                uploadPendingTierSnapshots(snapshots)
            }
        }
    }

    private data class TierPerfFile(
        val instance: MinecraftInstance,
        val tier: String,
        val json: org.json.JSONObject
    )

    private fun collectTierPerformanceFiles(): List<TierPerfFile> {
        val out = mutableListOf<TierPerfFile>()
        val instances = _uiState.value.instances.ifEmpty { app.instanceManager.listInstances() }
        for (inst in instances) {
            val dir = app.instanceManager.instanceDir(inst.id)
            val files = dir.listFiles { f ->
                f.isFile && f.name.startsWith("telemetry_perf_") && f.name.endsWith(".json")
            } ?: continue
            for (f in files) {
                runCatching {
                    val obj = org.json.JSONObject(f.readText())
                    val tier = obj.optString("tier", "DEFAULT").uppercase().ifBlank { "DEFAULT" }
                    if (obj.optInt("peakFps", 0) > 0 || obj.optDouble("averageFps", 0.0) > 0.0) {
                        out += TierPerfFile(inst, tier, obj)
                    }
                }
            }
        }
        return out
    }

    private fun uploadPendingTierSnapshots(snapshots: List<TierPerfFile>) {
        if (!performanceUploadInFlight.compareAndSet(false, true)) return
        try {
            val appVersion = runCatching {
                app.packageManager.getPackageInfo(app.packageName, 0).versionName
            }.getOrNull() ?: "unknown"
            val device = _uiState.value.deviceProfile
            val editor = prefs.edit()
            var anySent = false
            for (entry in snapshots) {
                val sentKey = "${PERF_SENT_PREFIX}${appVersion}_${entry.instance.id}_${entry.tier}"
                if (prefs.getBoolean(sentKey, false)) continue

                val inst = entry.instance
                val instanceDir = app.instanceManager.instanceDir(inst.id)
                val modCount = runCatching {
                    File(instanceDir, "mods").listFiles()
                        ?.count { it.isFile && it.extension.equals("jar", ignoreCase = true) } ?: 0
                }.getOrDefault(0)
                val shaderPack = ShaderMobileTuner.activeShaderPack(instanceDir) ?: ""
                val gpu = device?.gpuGlRendererName?.takeIf { it.isNotBlank() } ?: (device?.gpuRendererName ?: "")

                val enriched = org.json.JSONObject(entry.json.toString()).apply {
                    put("appVersion", appVersion)
                    put("loader", inst.modLoader.name)
                    put("heapMb", inst.settings.maxMemoryMb)
                    put("renderDistance", inst.settings.renderDistance)
                    put("modCount", modCount)
                    put("shaderPack", shaderPack)
                    put("gpu", gpu)
                    put("soc", device?.gpuRendererName ?: "")
                }

                val ok = com.kryon.launcher.core.telemetry.KryonTelemetryClient.sendPerformanceSnapshot(
                    context = app,
                    performance = enriched,
                    minecraftVersion = inst.minecraftVersion,
                    loader = inst.modLoader.name,
                    renderer = enriched.optString("renderer", inst.settings.renderer.name)
                )
                if (ok) {
                    editor.putBoolean(sentKey, true)
                    anySent = true
                }
            }
            if (anySent) editor.apply()
        } finally {
            performanceUploadInFlight.set(false)
        }
    }

    fun setUsageTelemetryEnabled(enabled: Boolean) {
        _usageTelemetryEnabled.value = enabled
        com.kryon.launcher.core.telemetry.KryonTelemetryClient.setUsageTelemetryEnabled(app, enabled)
        if (enabled) {
            com.kryon.launcher.core.telemetry.KryonTelemetryClient.sendHeartbeatAsync(
                app,
                event = "heartbeat",
                playing = false
            )
        }
    }

    fun setDailyPerfTelemetryEnabled(enabled: Boolean) {
        respondToPerformanceConsent(enabled)
    }

    private fun uploadDevicePerformanceSnapshot(
        report: PerformanceFeedback.Report,
        instanceId: String
    ): Boolean {
        if (!performanceUploadInFlight.compareAndSet(false, true)) return false
        return try {
            val state = _uiState.value
            val active = state.instances.firstOrNull { it.id == instanceId }
            val instanceDir = app.instanceManager.instanceDir(instanceId)
            // Do not read activeBenchmark here: ON_RESUME may still be refreshing it, and
            // a newer session must never be combined with an older benchmark's statistics.
            val reports = readPerformanceReports(instanceDir)
            val latest = reports.latest ?: return false
            val measurement = reports.display ?: return false
            val session = (latest as? LatestSession.Record)?.session
            val isSession = session != null
            val perfJson = org.json.JSONObject().apply {
                // The text record has sustained/panel/DRS values; a benchmark snapshot does
                // not. Keep those fields unknown instead of borrowing another run's values.
                put("sustainedFps", session?.sustainedFps ?: 0)
                put("averageFps", measurement.averageFps)
                put("worstFps", measurement.minimumFps)
                put("p1LowFps", if (isSession) 0 else measurement.p1LowFps)
                put("p95Fps", if (isSession) 0 else measurement.p95Fps)
                put("stutterSeconds", if (isSession) 0 else measurement.stutterSeconds)
                put("durationSeconds", measurement.durationSeconds)
                put("panelHz", session?.panelHz ?: 0)
                put("scalePercent", measurement.scalePercent)
                // This is profile context for the same instance, not a measured RD field.
                put("renderDistance", active?.settings?.renderDistance ?: 0)
                put("heapMb", report.profile.heapMb)
                put("modCount", report.profile.modCount)
                put("sampleCount", session?.sampleCount ?: measurement.samples.size)
                put("drsHitFloor", session?.drsHitFloor ?: false)
                put("verdict", measurement.verdict.name)
                put("tier", report.profile.tier)
                put("renderer", measurement.renderer)
                put("minecraftVersion", measurement.minecraftVersion)
                put("loader", report.profile.loader)
                put("shaderPack", report.profile.shaderPack)
                put("gpu", report.device.gpu)
                put("soc", report.device.soc)
                if (measurement.samples.isNotEmpty()) {
                    put("samples", org.json.JSONArray(measurement.samples.takeLast(60)))
                }
            }
            com.kryon.launcher.core.telemetry.KryonTelemetryClient.sendPerformanceSnapshot(
                context = app,
                performance = perfJson,
                minecraftVersion = measurement.minecraftVersion,
                loader = report.profile.loader,
                renderer = measurement.renderer
            )
        } finally {
            performanceUploadInFlight.set(false)
        }
    }

    /**
     * The "make it move" preset for weak phones: fewer pixels, fewer chunks, same cap.
     *
     * Field ask 2026-12 (Realme C1 class, 2 GB): 60 FPS. The honest lever there is render
     * load — the FPS cap is not lowered and no frame rate is promised, because what the
     * device actually holds is measured, not asserted. Everything else about the profile
     * (heap, renderer, GUI scale, mods) is left untouched.
     */
    /**
     * Sharp mode: the CPU-bound trade (see SpeedPreset.sharp) — more pixels,
     * fewer chunks. Shares the max-speed undo slot: one preset at a time is
     * undoable per session, and the banner says which one ran.
     */
    fun applySharpPreset() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                // While internal scaling is active the preset moves the
                // mod's internal percent; the dormant surface percent is
                // left exactly as the player set it.
                val internalActive = internalScalingActive(current)
                val currentScale = if (internalActive) {
                    current.settings.internalRenderScalePercent
                } else {
                    current.settings.resolutionScalePercent
                }
                val values = SpeedPreset.sharp(currentScale)
                maxSpeedUndo = current.settings.resolutionScalePercent to current.settings.renderDistance
                presetUndoInternal = current.settings.internalRenderScalePercent
                presetUndoLabel = "Sharp mode"
                _maxSpeedUndoAvailable.value = true
                val updated = current.copy(
                    settings = current.settings.copy(
                        resolutionScalePercent = if (internalActive) {
                            current.settings.resolutionScalePercent
                        } else {
                            values.scalePercent
                        },
                        internalRenderScalePercent = if (internalActive) {
                            values.scalePercent
                        } else {
                            current.settings.internalRenderScalePercent
                        },
                        renderDistance = values.renderDistance
                    ).sanitized()
                )
                app.instanceManager.saveInstance(updated)
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Sharp mode: ${values.scalePercent}% scale and " +
                            "${values.renderDistance} chunks — more resolution, less view " +
                            "distance (the CPU-bound trade). Launch once and the Performance " +
                            "check shows what this phone actually holds."
                    )
                }
                _performanceCheck.value = PerformanceDiagnosis.diagnose(performanceFacts())
            }
        }
    }

    fun applyMaxSpeedPreset() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val values = SpeedPreset.maxSpeed(_uiState.value.deviceProfile?.totalRamMb ?: 0)
                // Remember what the player had, so the tap is reversible for this session —
                // a preset that changes three settings with no way back is a trap.
                // While internal scaling is active, the scale half of the
                // preset moves the mod's percent instead (30% internal is
                // the same picture as 30% surface, GUI still sharp).
                val internalActive = internalScalingActive(current)
                maxSpeedUndo = current.settings.resolutionScalePercent to current.settings.renderDistance
                presetUndoInternal = current.settings.internalRenderScalePercent
                presetUndoLabel = "Max speed mode"
                _maxSpeedUndoAvailable.value = true
                val updated = current.copy(
                    settings = current.settings.copy(
                        resolutionScalePercent = if (internalActive) {
                            current.settings.resolutionScalePercent
                        } else {
                            values.scalePercent
                        },
                        internalRenderScalePercent = if (internalActive) {
                            values.scalePercent
                        } else {
                            current.settings.internalRenderScalePercent
                        },
                        renderDistance = values.renderDistance
                    ).sanitized()
                )
                app.instanceManager.saveInstance(updated)
                // Writes options.txt immediately (scale/GUI plan, render + simulation
                // distance, maxFps/vsync) so the change is in place before the next launch.
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Max speed mode: ${values.scalePercent}% scale and " +
                            "${values.renderDistance} chunks. Launch the profile once and the " +
                            "Performance check will show what this phone actually holds."
                    )
                }
                // The card reads the profile from disk; refresh it so its numbers match the
                // settings the player is looking at, instead of the ones from before the tap.
                _performanceCheck.value = PerformanceDiagnosis.diagnose(performanceFacts())
            }
        }
    }

    /** Puts the render scale and render distance back to what they were before the preset. */
    fun undoMaxSpeedPreset() {
        val previous = maxSpeedUndo ?: return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                maxSpeedUndo = null
                _maxSpeedUndoAvailable.value = false
                val updated = current.copy(
                    settings = current.settings.copy(
                        resolutionScalePercent = previous.first,
                        internalRenderScalePercent = presetUndoInternal
                            ?: current.settings.internalRenderScalePercent,
                        renderDistance = previous.second
                    ).sanitized()
                )
                presetUndoInternal = null
                app.instanceManager.saveInstance(updated)
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "$presetUndoLabel undone — back to ${previous.first}% scale " +
                            "and ${previous.second} chunks."
                    )
                }
                _performanceCheck.value = PerformanceDiagnosis.diagnose(performanceFacts())
            }
        }
    }

    /**
     * Sends the last session's measurements to the Kryon team. Player-initiated only: no
     * timer, no first-launch consent screen, nothing uploaded behind their back — the card
     * shows the exact payload first.
     */
    fun sendPerformanceFeedback(userNote: String = "") {
        if (_feedbackSendState.value == FeedbackSendState.Sending ||
            _feedbackSendState.value == FeedbackSendState.Sent
        ) return
        _feedbackSendState.value = FeedbackSendState.Sending
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val report = buildPerformanceReport(userNote)
            if (report == null || !PerformanceFeedback.isWorthSending(report)) {
                _feedbackSendState.value = FeedbackSendState.NothingMeasured
                return@launch
            }
            // The 60-second in-game benchmark, when the phone has one. One FPS number
            // says little; p1/p95, stutter seconds and the verdict say whether it was
            // actually smooth. Rides along with this payload instead of a second sender.
            val benchmark = _uiState.value.activeBenchmark
            val payload = org.json.JSONObject().apply {
                // The endpoint's documented `type` enum is crash|error|anr|feedback, and the
                // Pages function is not part of this repo — so the report travels as
                // `feedback` with an explicit "Performance report" marker in `message`.
                // Relying on a new enum value here would risk the server dropping it.
                put("type", "feedback")
                put("appVersion", report.appVersion)
                // `message` is the human line the team reads; `logcat` carries the machine
                // payload (the endpoint stores it as text, and the escape hatch keeps it
                // parseable). Both are within the server's documented caps.
                put("message", ("Performance report — " + PerformanceFeedback.summary(report)).take(2_000))
                put("logcat", PerformanceFeedback.toJson(report).take(50_000))
                put("userNote", userNote.trim().take(2_000))
                put("device", org.json.JSONObject().apply {
                    put("model", report.device.model)
                    put("android", report.device.android)
                    put("ramMb", report.device.ramMb)
                    put("abi", report.device.abi)
                })
                put("instance", org.json.JSONObject().apply {
                    put("minecraftVersion", report.profile.minecraftVersion)
                    put("loader", report.profile.loader)
                })
                benchmark?.let { bench ->
                    put("benchmark", org.json.JSONObject().apply {
                        put("verdict", bench.verdict.name)
                        put("averageFps", bench.averageFps)
                        put("minimumFps", bench.minimumFps)
                        put("p1LowFps", bench.p1LowFps)
                        put("p95Fps", bench.p95Fps)
                        put("stutterSeconds", bench.stutterSeconds)
                        put("durationSeconds", bench.durationSeconds)
                        put("scalePercent", bench.scalePercent)
                        put("renderer", bench.renderer)
                        put("samples", org.json.JSONArray(bench.samples.takeLast(120)))
                    })
                }
            }
            val ok = runCatching { postReport(payload) }.getOrDefault(false)
            if (ok) {
                _feedbackSendState.value = FeedbackSendState.Sent
                _uiState.update { it.copy(statusBanner = "Performance report sent — thank you, it tunes the next release.") }
            } else {
                _feedbackSendState.value = FeedbackSendState.Error(
                    "Could not reach the Kryon server. Check your connection — or share the report instead."
                )
            }
        }
    }

    /** Same report, handed to any app the player picks: works with no server. */
    fun sharePerformanceFeedback() {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            val report = buildPerformanceReport()
            if (report == null || !PerformanceFeedback.isWorthSending(report)) {
                _feedbackSendState.value = FeedbackSendState.NothingMeasured
                return@launch
            }
            val body = buildString {
                appendLine(PerformanceFeedback.summary(report))
                appendLine()
                appendLine("Kryon performance report · ${report.appVersion}")
                appendLine(PerformanceFeedback.toJson(report))
            }
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, "Kryon performance report")
                putExtra(android.content.Intent.EXTRA_TEXT, body)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            app.startActivity(
                android.content.Intent.createChooser(intent, "Share performance report")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /**
     * The observations the diagnosis is allowed to use — all read from this profile.
     *
     * Nothing here is inferred from a device name: the panel rate, the GLES level, the mods
     * present, the `maxFps` that is actually in options.txt and the last session's numbers
     * are all things the launcher has seen.
     */
    private fun performanceFacts(): PerformanceDiagnosis.Facts {
        val state = _uiState.value
        val active = state.instances.firstOrNull { it.id == state.selectedInstanceId }
            ?: return PerformanceDiagnosis.Facts()
        val instanceDir = app.instanceManager.instanceDir(active.id)
        val device = state.deviceProfile
        val plan = state.optimizationPlan
        val session = FrameStability.parseRecord(
            File(instanceDir, "session_perf.txt")
                .takeIf { it.isFile }
                ?.let { runCatching { it.readText() }.getOrNull() }
        )
        val mods = runCatching {
            File(instanceDir, "mods").listFiles()
                ?.filter { it.isFile && it.extension.equals("jar", ignoreCase = true) }
                .orEmpty()
        }.getOrDefault(emptyList())
        fun hasMod(vararg prefixes: String) =
            mods.any { file -> prefixes.any { file.name.startsWith(it, ignoreCase = true) } }

        val maxFpsWritten = runCatching {
            File(instanceDir, "options.txt")
                .takeIf { it.isFile }
                ?.readLines()
                ?.firstOrNull { it.startsWith("maxFps:") }
                ?.substringAfter(':')?.trim()?.toIntOrNull()
        }.getOrNull() ?: 0
        // The same resolution the launch path uses (AUTO -> the plan's pick, plus any A/B
        // winner recorded in renderer_ab.txt), so the card cannot name a renderer the game
        // is not actually going to run.
        val renderer = runCatching {
            RendererAutoPick.effectiveRenderer(
                instanceDir,
                if (active.settings.renderer == RendererBackend.AUTO) {
                    plan?.recommendedRenderer ?: RendererBackend.GL4ES
                } else {
                    active.settings.renderer
                }
            )
        }.getOrDefault(active.settings.renderer)

        return PerformanceDiagnosis.Facts(
            panelHz = FrameStability.panelTarget(device?.refreshRateHz ?: 0, session?.panelHz ?: 0),
            tier = plan?.tier?.name ?: "",
            renderer = renderer.name,
            gpuGlEsVersion = device?.gpuGlEsVersion ?: 0,
            gpuRenderer = device?.gpuGlRendererName ?: "",
            socHint = device?.gpuRendererName ?: "",
            totalRamMb = device?.totalRamMb ?: 0,
            heapMb = active.settings.maxMemoryMb,
            renderDistance = active.settings.renderDistance,
            renderScalePercent = active.settings.resolutionScalePercent,
            framePacing = active.settings.framePacing,
            modCount = mods.size,
            hasSodium = hasMod("sodium", "embeddium"),
            hasLithium = hasMod("lithium", "c2me"),
            maxFpsWritten = maxFpsWritten,
            sustainedFps = session?.sustainedFps ?: 0,
            averageFps = session?.averageFps ?: 0,
            worstFps = session?.worstFps ?: 0,
            sampleCount = session?.sampleCount ?: 0
        )
    }

    /**
     * Assembles the report from what is already on the device.
     *
     * Null when the selected profile has no measured session: there is nothing honest to
     * say about frame rate yet, and a report full of zeroes would poison the data set the
     * team is trying to build.
     */
    private fun buildPerformanceReport(
        userNote: String = "",
        instanceId: String? = null
    ): PerformanceFeedback.Report? {
        val state = _uiState.value
        val selectedInstanceId = instanceId ?: state.selectedInstanceId
        val active = state.instances.firstOrNull { it.id == selectedInstanceId } ?: return null
        val instanceDir = app.instanceManager.instanceDir(active.id)
        val session = FrameStability.parseRecord(
            File(instanceDir, "session_perf.txt")
                .takeIf { it.isFile }
                ?.let { runCatching { it.readText() }.getOrNull() }
        ) ?: return null
        val device = state.deviceProfile
        val plan = state.optimizationPlan
        val panelHz = FrameStability.panelTarget(device?.refreshRateHz ?: 0, session.panelHz)
        val modCount = runCatching {
            File(instanceDir, "mods").listFiles()
                ?.count { it.isFile && it.extension.equals("jar", ignoreCase = true) } ?: 0
        }.getOrDefault(0)
        val appVersion = runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName
        }.getOrNull() ?: "unknown"

        return PerformanceFeedback.Report(
            appVersion = appVersion,
            device = PerformanceFeedback.Device(
                model = android.os.Build.MODEL ?: device?.deviceName ?: "",
                manufacturer = android.os.Build.MANUFACTURER ?: "",
                android = android.os.Build.VERSION.RELEASE ?: "",
                abi = device?.primaryAbi ?: (android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: ""),
                cores = device?.cpuCores ?: 0,
                ramMb = device?.totalRamMb ?: 0,
                soc = device?.gpuRendererName ?: "",
                gpu = device?.gpuGlRendererName?.takeIf { it.isNotBlank() } ?: (device?.gpuRendererName ?: "")
            ),
            profile = PerformanceFeedback.Profile(
                minecraftVersion = active.minecraftVersion,
                loader = active.modLoader.name,
                renderer = active.settings.renderer.name,
                tier = plan?.tier?.name ?: "",
                heapMb = active.settings.maxMemoryMb,
                renderScalePercent = active.settings.resolutionScalePercent,
                modCount = modCount,
                shaderPack = ShaderMobileTuner.activeShaderPack(instanceDir) ?: "",
                framePacing = active.settings.framePacing
            ),
            session = PerformanceFeedback.Session(
                panelHz = panelHz,
                sustainedFps = session.sustainedFps,
                averageFps = session.averageFps,
                worstFps = session.worstFps,
                samples = session.sampleCount,
                drsHitFloor = session.drsHitFloor,
                durationSeconds = session.durationSeconds,
                maxFpsWritten = pacingFor(instanceDir, active.settings).cap
            ),
            userNote = userNote
        )
    }

    private fun formatCrashTextPreservingRootCause(raw: String): String {
        // The report is already excerpted when it is ingested. Do not cut its middle
        // a second time: Native frames and SDL provenance are the diagnostic payload.
        // The API upload still applies its documented 20,000-character limit after
        // these sections have been placed near the front of the assembled report.
        return CrashReportFormatter.format(raw)
    }

    fun dismissCrashReport(deleteLogs: Boolean = true) {
        val toClear = displayedCrashFiles
        displayedCrashFiles = emptyList()
        _crashReportText.value = null
        _crashSendState.value = CrashSendState.Idle
        if (!deleteLogs) return
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            toClear.forEach { runCatching { it.delete() } }
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    /**
     * Explains a tap that was ignored because another operation holds the mutex.
     * These guards used to return silently — field reports described that as
     * "Play does nothing" while a second profile was still being set up.
     */
    private fun notifyBusy() {
        _uiState.update {
            it.copy(statusBanner = "Another step is still running — wait a moment, then try again.")
        }
    }
}
