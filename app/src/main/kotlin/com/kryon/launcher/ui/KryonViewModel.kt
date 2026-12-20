package com.kryon.launcher.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kryon.launcher.GameActivity
import com.kryon.launcher.KryonApplication
import com.kryon.launcher.PendingLaunchConfig
import com.kryon.launcher.ServerHostService
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.instances.TrackedModRecord
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.InstanceSettings
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ServerEngine
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ModSearchQuery
import com.kryon.launcher.core.model.ModVersion
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.runtime.MinecraftRcon
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.model.SkinProfile
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.core.modplatform.ModInstallCoordinator
import com.kryon.launcher.core.performance.DeviceProfiler
import com.kryon.launcher.core.performance.PotatoBoostCatalog
import com.kryon.launcher.core.performance.PotatoMinecraftOptionsTuner
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.core.performance.ShaderMobileTuner
import com.kryon.launcher.core.runtime.InstalledJre
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.LocalServerManager
import com.kryon.launcher.core.runtime.RemoteCommand
import com.kryon.launcher.core.runtime.RemoteFriend
import com.kryon.launcher.core.runtime.RemoteStartProtocol
import com.kryon.launcher.core.runtime.RemoteStartSession
import com.kryon.launcher.core.runtime.RemoteStatus
import com.kryon.launcher.core.runtime.SnapshotServer
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.core.runtime.RendererPackStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val DEFAULT_MC_VERSIONS = listOf("26.3", "26.1", "1.21.4", "1.21.1", "1.20.4", "1.20.1", "1.19.4", "1.18.2", "1.16.5")

/** KRYONSYNC/1 cadence: one verified world backup every 10 minutes while hosting. */
private const val SNAPSHOT_INTERVAL_MS = 10 * 60 * 1000L

/** Lifecycle of the on-device local server (Batch 11 S1). */
enum class ServerPhase { IDLE, PREPARING, RUNNING, STOPPING, ERROR }

/** One row of the server world picker's profile step. */
data class ServerProfileEntry(val id: String, val name: String, val mcVersion: String)

/** One row of the server world picker's world step (a folder in saves/). */
data class ServerWorldEntry(val name: String, val lastPlayedMs: Long)

/** One row of a friend's backup manifest (KRYONSYNC/1, SERVER_ARCHITECTURE §3). */
data class SyncBackup(
    val name: String,
    val createdMs: Long,
    val sizeBytes: Long,
    val sha256: String
)

data class KryonUiState(
    val themePreset: ThemePreset = ThemePreset.CATPPUCCIN_MOCHA,
    val reducedAnimations: Boolean = false,
    val deviceProfile: DeviceProfile? = null,
    val optimizationPlan: OptimizationPlan? = null,
    val performanceTier: PerformanceTier = PerformanceTier.BALANCED,
    /** Shader install gated behind a tier warning: set when a weak tier tries to install shaders. */
    val pendingShaderInstall: ModProject? = null,
    val serverPhase: ServerPhase = ServerPhase.IDLE,
    val serverMessage: String = "",
    val serverAddress: String? = null,
    val serverLog: List<String> = emptyList(),
    /** `host:port/token` share string for KRYONSYNC/1; null = endpoint down. */
    val serverSyncPath: String? = null,
    /** Friend-side backup browser: null until a check completes. */
    val syncBackups: List<SyncBackup>? = null,
    val syncTarget: String? = null,
    val syncWorldName: String? = null,
    val syncStatus: String? = null,
    val syncBusy: Boolean = false,
    /** S3 remote start (SERVER_ARCHITECTURE §4): user opt-in + gate link state. */
    val remoteStartEnabled: Boolean = false,
    val remoteGateState: String = "off",
    /** Friend devices seen on the gate — owner's per-friend allow/deny rows. */
    val remoteFriends: List<RemoteFriend> = emptyList(),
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
    val preparedGameFiles: PreparedGameFiles? = null,
    val launchPreviewSpec: LaunchSpec? = null,
    val readyLibJliPath: String? = null,
    /** Why the last play/prepare attempt stopped, shown as a plain-language next step. */
    val launchBlockedReason: String? = null,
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

class KryonViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KryonApplication
    private val prefs = application.getSharedPreferences("kryon_prefs", Context.MODE_PRIVATE)
    private val operationMutex = Mutex()
    /** Local server (Batch 11): the second OS process + stop-intent flag. */
    // Fully qualified: this file imports android.os.Process (killMyProcess).
    private var serverLogOffset: Long = 0L
    private var serverStopping = false
    private var snapshotServer: SnapshotServer? = null
    private var snapshotJob: Job? = null
    private val snapshotMutex = Mutex()
    /** Completed by the log thread when `save-all flush` finishes (appendServerLog). */
    @Volatile
    private var saveFlushLatch: CompletableDeferred<Unit>? = null
    private val modCoordinator = ModInstallCoordinator(app.modrinthClient)

    private val _uiState = MutableStateFlow(KryonUiState())
    val uiState: StateFlow<KryonUiState> = _uiState.asStateFlow()

    // Separate StateFlow so 200ms download ticks don't recompose the whole Play screen
    private val _installProgress = MutableStateFlow<InstallProgress?>(null)
    val installProgress: StateFlow<InstallProgress?> = _installProgress.asStateFlow()

    @Volatile
    private var launchDispatchInProgress = false

    private val _crashReportText = MutableStateFlow<String?>(null)
    val crashReportText: StateFlow<String?> = _crashReportText.asStateFlow()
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
        // S3 remote start: register the gate responder BEFORE anything can
        // publish to <inviteToken>/cmd, then restore the user's opt-in.
        app.remoteGateListener = { state -> _uiState.update { it.copy(remoteGateState = state) } }
        app.remoteStartHandler = { command -> handleRemoteCommand(command) }
        val remoteEnabled = prefs.getBoolean("remote_start_enabled", false)
        _uiState.update {
            it.copy(
                remoteStartEnabled = remoteEnabled,
                remoteGateState = if (remoteEnabled) "connecting" else "off"
            )
        }
        if (remoteEnabled) startRemoteGateService()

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
    }

    override fun onCleared() {
        // Gate keeps running (foreground service) but answers "Launcher not
        // open" until a fresh ViewModel re-registers.
        app.remoteGateListener = null
        app.remoteStartHandler = null
        super.onCleared()
    }

    private suspend fun bootstrap() {
        // KR-02: Remove any stale launch config left behind by a crashed/killed launcher session.
        runCatching { File(app.filesDir, "pending_launch.json").delete() }
        runCatching { File(app.filesDir, "pending_launch.json.tmp").delete() }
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
        } ?: if (basePlan.tier == PerformanceTier.POTATO) {
            ThemePreset.AMOLED_POTATO
        } else {
            ThemePreset.CATPPUCCIN_MOCHA
        }

        val reducedAnim = prefs.getBoolean("reduced_anim", basePlan.enableReducedLauncherAnimations)

        val instances = app.instanceManager.listInstances()
        val onboardingCompleted = prefs.getBoolean("onboarding_completed", false)

        // Phase 4 first-run onboarding: if the user has never completed setup AND has no
        // instances, show the onboarding wizard instead of auto-creating a default instance.
        // The old code silently created a "Survival <version>" instance (later just
        // "Minecraft <version>") with no user input â€” the user never got to name their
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
                        targetFpsCap = basePlan.targetFpsCap
                    )
                )
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    app.instanceManager.instanceDir(starter.id),
                    basePlan.tier,
                    starter.minecraftVersion,
                    deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb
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

            app.mojangInstaller.fetchVersionManifest().onSuccess { manifest ->
                val allReleases = manifest.versions
                    .filter { it.type == "release" && MinecraftVersion.parseOrNull(it.id)?.isSupported == true }
                    .map { it.id }
                // The manifest is newest-first, so a bare take(30) silently dropped every
                // older version (1.16.5 … 1.19.x) from the pickers the moment it loaded.
                // Keep the curated compatibility set alongside the newest releases.
                val releases = (allReleases.take(30) + DEFAULT_MC_VERSIONS.filter { it in allReleases }).distinct()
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
                // The manifest is newest-first, so a bare take(30) silently dropped every
                // older version (1.16.5 … 1.19.x) from the pickers the moment it loaded.
                // Keep the curated compatibility set alongside the newest releases.
                val curatedReleases: List<String> =
                    DEFAULT_MC_VERSIONS.filter { it in allReleases }
                val releases: List<String> =
                    (allReleases.take(30) + curatedReleases).distinct()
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
                        targetFpsCap = plan.targetFpsCap
                    )
                )
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    app.instanceManager.instanceDir(created.id),
                    tier,
                    created.minecraftVersion,
                    deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb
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
                        preparedGameFiles = null,
                        launchPreviewSpec = null,
                        launchBlockedReason = null
                    )
                }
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
                        targetFpsCap = plan?.targetFpsCap ?: 260
                    )
                )
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    app.instanceManager.instanceDir(created.id),
                    plan?.tier ?: PerformanceTier.POTATO,
                    created.minecraftVersion,
                    deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb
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

                if (current != null) {
                    // Render distance travels WITH the preset — the options.txt
                    // tuner already picks these values (field report: a V2031-class
                    // phone holds ~26 FPS unstable at RD5+), but applyInstanceOptions
                    // rewrites renderDistance from settings on every launch, so a
                    // settings value of the old default (6) silently undid the tune
                    // and the profile ran at 6 chunks on Potato/Balanced.
                    val tierRenderDistance = when (tier) {
                        PerformanceTier.POTATO, PerformanceTier.LOW, PerformanceTier.BALANCED -> 4
                        PerformanceTier.HIGH -> if (device.totalRamMb < 6000) 8 else 12
                    }
                    val updated = current.copy(
                        settings = current.settings.copy(
                            maxMemoryMb = newPlan.recommendedMaxMemoryMb,
                            renderer = newPlan.recommendedRenderer,
                            resolutionScalePercent = newPlan.resolutionScalePercent,
                            targetFpsCap = newPlan.targetFpsCap,
                            renderDistance = tierRenderDistance
                        )
                    )
                    app.instanceManager.saveInstance(updated)
                    PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                        app.instanceManager.instanceDir(updated.id),
                        tier,
                        updated.minecraftVersion,
                        deviceTotalRamMb = device.totalRamMb
                    )
                }

                _uiState.update { state ->
                    state.copy(
                        instances = app.instanceManager.listInstances(),
                        optimizationPlan = newPlan,
                        performanceTier = tier,
                        statusBanner = "${tier.displayName}: ${newPlan.recommendedMaxMemoryMb} MB heap, ${newPlan.recommendedRenderer.displayName}, ${newPlan.resolutionScalePercent}% scale"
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

    // --- Local server (Batch 11 S1) -----------------------------------------

    /**
     * Prepare (jar + props + optional world copy) and start the local server as
     * a second OS process. Deliberately does NOT take [operationMutex]: a slow
     * server download must not block Play for minutes. Guards against double
     * start via [serverPhase].
     */
    /**
     * True while this app's `:game` process is alive. GameActivity runs in a
     * separate process, so in-process statics don't cross — we ask
     * ActivityManager for our own processes (no permission needed for own
     * apps). A lingering cached process only over-triggers the harmless
     * server-heap step-down; never the reverse.
     */
    private fun isGameProcessAlive(): Boolean = try {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val processes = am?.runningAppProcesses
        val gameProcessName = "${app.packageName}:game"
        processes?.any { it.processName == gameProcessName } == true
    } catch (t: Throwable) {
        false
    }

    /**
     * Client tier override while hosting on this device
     * (SERVER_ARCHITECTURE §2.1): POTATO on ≤3 GB so the server gets the
     * cores, LOW otherwise so bigger phones keep most quality. Null = not
     * hosting; the user's selected tier applies.
     */
    private fun hostingClientTier(): PerformanceTier? {
        if (_uiState.value.serverPhase != ServerPhase.RUNNING) return null
        val totalRam = _uiState.value.deviceProfile?.totalRamMb ?: return PerformanceTier.POTATO
        return if (totalRam <= 3000) PerformanceTier.POTATO else PerformanceTier.LOW
    }

    fun serverStart(copyWorld: Boolean) {
        val phase = _uiState.value.serverPhase
        if (phase == ServerPhase.PREPARING || phase == ServerPhase.RUNNING || phase == ServerPhase.STOPPING) return
        val instance = _uiState.value.activeInstance ?: return
        val device = _uiState.value.deviceProfile ?: DeviceProfile()
        val tier = _uiState.value.performanceTier

        _uiState.update {
            it.copy(
                serverPhase = ServerPhase.PREPARING,
                serverMessage = "Preparing…",
                serverLog = emptyList(),
                serverSyncPath = null
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val mcVersion = instance.minecraftVersion
                val requiredJava = MinecraftVersion.parseOrNull(mcVersion)?.requiredJavaMajor ?: 21
                val jre = app.runtimePackManager.findBestJre(requiredJava)
                    ?: error("Java $requiredJava is not installed — press Play once on this instance to fetch it.")
                // The server JVM runs in-process (VMLauncher.launchJVM) inside
                // the dedicated :server process — Android10+ blocks exec() of
                // app-private binaries (the old ProcessBuilder died with EACCES).
                val libJliPath = jre.libJliPath
                if (!File(libJliPath).isFile) error("Java runtime is missing libjli.so in ${jre.rootDir}.")

                val instanceDir = app.instanceManager.instanceDir(instance.id)
                val serverDir = File(instanceDir, "server")

                // Engine pick: PAPER resolves through the Fill v3 API and is
                // what the plugin system needs; VANILLA keeps the Mojang jar.
                // Any Paper failure (no stable build for this MC version, API
                // unreachable) falls back to Vanilla with a log line — the
                // server must always start ("100% working" gate).
                val engine = instance.settings.serverEngine
                var effectiveEngine = engine
                val jar = if (engine == ServerEngine.PAPER) {
                    runCatching {
                        app.localServerManager.ensurePaperJar(mcVersion, serverDir) { message ->
                            postServerMessage(message)
                        }
                    }.getOrElse { err ->
                        postServerMessage(
                            "Paper unavailable for $mcVersion (${err.message}) — starting Vanilla instead."
                        )
                        effectiveEngine = ServerEngine.VANILLA
                        app.localServerManager.ensureServerJar(mcVersion, serverDir) { message ->
                            postServerMessage(message)
                        }
                    }
                } else {
                    app.localServerManager.ensureServerJar(mcVersion, serverDir) { message ->
                        postServerMessage(message)
                    }
                }
                // Plugins follow the ACTUAL engine (a Paper fallback runs
                // Vanilla, so the toggles are inert and leftover jars removed).
                val plugins = app.localServerManager.ensureServerPlugins(
                    serverDir = serverDir,
                    crossplay = effectiveEngine == ServerEngine.PAPER && instance.settings.serverCrossplay,
                    versionBridge = effectiveEngine == ServerEngine.PAPER && instance.settings.serverVersionBridge
                ) { message -> postServerMessage(message) }
                if (plugins.isNotEmpty()) {
                    postServerMessage("Plugins ready: ${plugins.joinToString(", ")}.")
                }

                val maxPlayers = if (tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW) 4 else 8
                // Owner-chosen server name (InstanceSettings.serverMotd) — what
                // friends see in Multiplayer; falls back to "Kryon • <profile>".
                val motd = instance.settings.serverMotd.trim().ifBlank { "Kryon • ${instance.name}" }
                val rconPassword = app.localServerManager.newRconPassword()
                File(serverDir, "server.properties").writeText(
                    app.localServerManager.serverProperties(tier, maxPlayers, motd, rconPassword)
                )
                app.localServerManager.writeRconPassword(serverDir, rconPassword)
                if (!File(serverDir, "eula.txt").isFile) {
                    app.localServerManager.writeEula(serverDir)
                }

                if (copyWorld) {
                    // World picker result: a chosen profile+world is synced in
                    // once (marker keeps the LIVE server world across restarts);
                    // no selection keeps the legacy latest-world copy. The
                    // pending (synchronous) choice wins over the persisted one.
                    val pendingChoice = pendingServerWorld
                    pendingServerWorld = null
                    val (chosenProfileId, chosenWorldName) = pendingChoice
                        ?: (instance.settings.serverWorldInstanceId to instance.settings.serverWorldName)
                    postServerMessage("Preparing the world…")
                    if (chosenProfileId != null) {
                        val ownerDir = app.instanceManager.instanceDir(chosenProfileId)
                        val copied = app.localServerManager.syncChosenWorld(ownerDir, chosenWorldName, serverDir)
                        postServerMessage(
                            when {
                                chosenWorldName == null -> "Starting a fresh world."
                                copied != null -> "World '$copied' is ready in the server."
                                else -> "Couldn't find world '$chosenWorldName' anymore — starting a fresh one."
                            }
                        )
                    } else {
                        val copied = app.localServerManager.copyLatestWorld(instanceDir, serverDir)
                        postServerMessage(
                            if (copied != null) "World '$copied' copied into the server."
                            else "No singleplayer world found — starting a fresh one."
                        )
                    }
                }

                val heapBase = app.localServerManager.serverHeapMb(device.totalRamMb, mcVersion)
                val coRun = isGameProcessAlive()
                val heapMb = if (coRun) app.localServerManager.coRunHeapMb(heapBase) else heapBase
                val weak = tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW
                val jvmArgs = app.localServerManager.serverJvmArgs(heapMb, weak, device.cpuCores) + listOf(
                    // ProcessBuilder used to supply cwd + env implicitly; the
                    // in-process JLI path needs them on the command line.
                    "-Duser.home=${serverDir.absolutePath}",
                    "-Djava.io.tmpdir=${app.cacheDir.absolutePath}",
                    "-Dfile.encoding=UTF-8"
                )
                check(jar.isFile) { "Server jar missing after download." }
                postServerMessage(
                    if (coRun) {
                        "Game is running on this device — server heap re-planned to $heapMb MB, CPU capped for smooth play-while-host."
                    } else {
                        "Starting server ($heapMb MB heap)…"
                    }
                )

                // Fresh cross-process session state for the :server process.
                app.localServerManager.prepareServerLog(serverDir)
                File(serverDir, ServerHostService.STATUS_FILE).delete()
                serverStopping = false
                serverLogOffset = 0L
                val engineDir = app.rendererPackManager.nativeEngineDir.absolutePath
                val linkPath = app.rendererPackManager.buildNativeLibraryPath(
                    nativeLibDir = app.applicationInfo.nativeLibraryDir,
                    backend = RendererBackend.MOBILE_GLUES,
                    jreRootDir = jre.rootDir,
                    lwjglVersion = "",
                    jnaVersion = null
                )
                app.startForegroundService(
                    Intent(app, ServerHostService::class.java).apply {
                        action = ServerHostService.ACTION_START
                        putExtra(ServerHostService.EXTRA_SERVER_DIR, serverDir.absolutePath)
                        putExtra(ServerHostService.EXTRA_JRE_ROOT, jre.rootDir.absolutePath)
                        putExtra(ServerHostService.EXTRA_LIB_JLI, libJliPath)
                        putExtra(ServerHostService.EXTRA_ENGINE_DIR, engineDir)
                        putExtra(ServerHostService.EXTRA_LINK_PATH, linkPath)
                        putExtra(ServerHostService.EXTRA_TMP_DIR, app.cacheDir.absolutePath)
                        putExtra(ServerHostService.EXTRA_LOG_PATH, File(serverDir, "server.log").absolutePath)
                        putStringArrayListExtra(ServerHostService.EXTRA_JVM_ARGS, ArrayList(jvmArgs))
                    }
                )
                // NOT running yet: the phase stays PREPARING until the server
                // has printed "Done (" AND the join port answers a TCP probe.
                // The old code showed the address immediately after starting the
                // service, so friends dialled 192.168.x.x:25565 while the JVM
                // was still generating spawn — connection refused ("connect hi
                // nahi hua"). monitorServerSession flips it to RUNNING.
                _uiState.update {
                    it.copy(
                        serverPhase = ServerPhase.PREPARING,
                        serverMessage = "Starting server — first run can take a few minutes…",
                        serverAddress = null
                    )
                }

                // No Process to waitFor — the JVM lives in :server. Tail
                // server.log, watch .kryon_status, gate readiness, then settle.
                monitorServerSession(serverDir, instance.name, mcVersion)
            } catch (t: Throwable) {
                serverStopping = false
                stopSnapshotEndpoint()
                _uiState.update {
                    it.copy(
                        serverPhase = ServerPhase.ERROR,
                        serverMessage = friendlyServerError(t.message ?: "Server failed to start."),
                        serverSyncPath = null
                    )
                }
            }
        }
    }

    /** Start KRYONSYNC/1 + the periodic snapshot loop for this server session. */
    private fun startSnapshotEndpoint(serverDir: File, worldName: String, mcVersion: String) {
        stopSnapshotEndpoint()
        val server = SnapshotServer(app.localServerManager, serverDir, app.inviteToken)
        val port = server.start()
        snapshotServer = server
        if (port != null && port > 0) {
            val host = app.localServerManager.lanAddress()
            if (host != null) {
                _uiState.update { it.copy(serverSyncPath = "$host:$port/${app.inviteToken}") }
                appendServerLog("Backup sync ready on $host:$port — the restore link is included when you tap Share.")
            } else {
                appendServerLog("Backup sync up on port $port, but no LAN address detected.")
            }
        } else {
            appendServerLog("Backup sync port unavailable — game server unaffected.")
        }
        // IO dispatcher: the periodic run zips the world — never on main.
        snapshotJob = viewModelScope.launch(Dispatchers.IO) {
            while (_uiState.value.serverPhase == ServerPhase.RUNNING) {
                delay(SNAPSHOT_INTERVAL_MS)
                if (_uiState.value.serverPhase != ServerPhase.RUNNING) break
                performSnapshot(serverDir, worldName, mcVersion, flushFirst = true, tag = "Periodic")
            }
        }
    }

    private fun stopSnapshotEndpoint() {
        snapshotJob?.cancel()
        snapshotJob = null
        snapshotServer?.stop()
        snapshotServer = null
    }

    /**
     * One guarded snapshot run: optional `save-all flush` (wait for the
     * console's "Saved the game", 6 s cap + 500 ms settle), then
     * zip+hash+rotate. Mutex'd so periodic / manual / final runs can never
     * overlap or interleave with each other's flushes.
     */
    private suspend fun performSnapshot(
        serverDir: File,
        worldName: String,
        mcVersion: String,
        flushFirst: Boolean,
        tag: String
    ) {
        snapshotMutex.withLock {
            try {
                if (flushFirst && _uiState.value.serverPhase == ServerPhase.RUNNING) {
                    val password = app.localServerManager.readRconPassword(serverDir)
                    if (password != null) {
                        val latch = CompletableDeferred<Unit>()
                        saveFlushLatch = latch
                        // Loopback RCON — the server console has no stdin in :server.
                        MinecraftRcon.exec(
                            "127.0.0.1", MinecraftRcon.PORT, password, "save-all flush", timeoutMs = 5_000
                        )
                        withTimeoutOrNull(6_000) { latch.await() }
                        saveFlushLatch = null
                        delay(500)
                    }
                }
                val entry = app.localServerManager.createSnapshot(serverDir, worldName, mcVersion)
                if (entry != null) {
                    appendServerLog("$tag backup: ${entry.name} (${entry.sizeBytes / 1024} KB)")
                } else {
                    appendServerLog("$tag backup skipped — no world yet.")
                }
            } catch (t: Throwable) {
                appendServerLog("$tag backup failed: ${t.message}")
            }
        }
    }

    /** RUNNING-dialog "Snapshot world now" button. */
    fun serverSnapshotNow() {
        if (_uiState.value.serverPhase != ServerPhase.RUNNING) return
        if (_uiState.value.syncBusy) return
        val instance = _uiState.value.activeInstance ?: return
        _uiState.update { it.copy(syncBusy = true) }
        val serverDir = File(app.instanceManager.instanceDir(instance.id), "server")
        val worldName = instance.name
        val mcVersion = instance.minecraftVersion
        viewModelScope.launch(Dispatchers.IO) {
            performSnapshot(serverDir, worldName, mcVersion, flushFirst = true, tag = "Manual")
            _uiState.update { it.copy(syncBusy = false) }
        }
    }

    /** Friend side: fetch the owner's backup manifest (`host:port/token`). */
    fun syncCheckBackups(target: String) {
        if (_uiState.value.syncBusy) return
        _uiState.update {
            it.copy(syncBusy = true, syncStatus = "Connecting…", syncBackups = null, syncWorldName = null)
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (host, port, token) = app.localServerManager.parseSyncTarget(target)
                val manifest = app.localServerManager.fetchSyncManifest(host, port, token)
                _uiState.update {
                    it.copy(
                        syncBusy = false,
                        syncTarget = target.trim(),
                        syncBackups = manifest.snapshots.map { s ->
                            SyncBackup(s.name, s.createdMs, s.sizeBytes, s.sha256)
                        },
                        syncWorldName = manifest.worldName,
                        syncStatus = if (manifest.snapshots.isEmpty()) {
                            "That server has no backups yet."
                        } else {
                            "${manifest.snapshots.size} backup(s) of " +
                                "'${manifest.worldName.ifBlank { "their world" }}' — tap one to restore."
                        }
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(syncBusy = false, syncStatus = "Couldn't fetch backups: ${t.message}")
                }
            }
        }
    }

    /** Friend side: download + verify + restore one backup into this profile's saves/. */
    fun syncRestoreBackup(name: String) {
        val instance = _uiState.value.activeInstance ?: return
        val target = _uiState.value.syncTarget
            ?: return _uiState.update { it.copy(syncStatus = "Tap 'Check for backups' first.") }
        val backup = _uiState.value.syncBackups?.firstOrNull { it.name == name }
            ?: return _uiState.update { it.copy(syncStatus = "List is stale — tap 'Check for backups' again.") }
        if (_uiState.value.syncBusy) return
        _uiState.update { it.copy(syncBusy = true, syncStatus = "Downloading ${backup.name}…") }
        val worldName = _uiState.value.syncWorldName ?: instance.name
        val tmp = File(app.cacheDir, "sync-${backup.name}")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val (host, port, token) = app.localServerManager.parseSyncTarget(target)
                app.localServerManager.downloadSyncSnapshot(
                    host, port, token, backup.name, backup.sha256, tmp
                )
                val savesDir = File(app.instanceManager.instanceDir(instance.id), "saves")
                val dir = app.localServerManager.restoreSnapshotZip(tmp, savesDir, worldName)
                _uiState.update {
                    it.copy(
                        syncBusy = false,
                        syncStatus = "Restored to '${dir.name}' — it's in this profile's world list now."
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(syncBusy = false, syncStatus = "Restore failed: ${t.message}")
                }
            } finally {
                tmp.delete()
            }
        }
    }

    // ------------------------- S3 remote start --------------------------

    /** Server-dialog toggle: user opt-in for the MQTT gate (foreground service). */
    fun toggleRemoteStart(enabled: Boolean) {
        prefs.edit().putBoolean("remote_start_enabled", enabled).apply()
        _uiState.update {
            it.copy(
                remoteStartEnabled = enabled,
                remoteGateState = if (enabled) "connecting" else "off"
            )
        }
        if (enabled) {
            // Best-effort: OEM battery managers otherwise freeze the gate while
            // the phone idles — exactly when friends want to start the server.
            val pm = app.getSystemService(android.os.PowerManager::class.java)
            val alreadyUnrestricted = pm?.isIgnoringBatteryOptimizations(app.packageName) == true
            if (!alreadyUnrestricted) {
                runCatching {
                    val intent = Intent(
                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        android.net.Uri.parse("package:${app.packageName}")
                    )
                    app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            startRemoteGateService()
        } else {
            runCatching { app.stopService(Intent(app, com.kryon.launcher.RemoteStartService::class.java)) }
            app.remoteStartGate.stop()
        }
    }

    private fun startRemoteGateService() {
        runCatching {
            app.startForegroundService(Intent(app, com.kryon.launcher.RemoteStartService::class.java))
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    remoteStartEnabled = false,
                    remoteGateState = "off",
                    statusBanner = "Remote start unavailable: ${err.message}"
                )
            }
            prefs.edit().putBoolean("remote_start_enabled", false).apply()
        }
    }

    /**
     * Gate responder — runs on the gate's thread, must stay quick. `start`
     * boots the currently selected profile (owner keeps the profile they
     * want hosted selected; documented in SERVER_ARCHITECTURE §4).
     */
    /** Owner's deny-list of friend devices (persisted; empty = everyone with the token may start). */
    private val remoteDeniedFids: MutableSet<String> by lazy {
        prefs.getStringSet("remote_denied_fids", emptySet()).orEmpty().toMutableSet()
    }

    /** fid → display name, learned from the first command each friend sends. */
    private val remoteFriendNames: MutableMap<String, String> by lazy {
        prefs.getStringSet("remote_friend_names", emptySet()).orEmpty().associate { entry ->
            val idx = entry.indexOf('|')
            if (idx > 0) entry.substring(0, idx) to entry.substring(idx + 1) else entry to ""
        }.toMutableMap()
    }

    /**
     * Record a friend device (fid + name from the command) and refresh the
     * owner's allow-list rows. Returns false when this device is denied
     * start/stop — status stays readable for everyone holding the token.
     * Blank fid = pre-restriction friend: the token remains the auth (compat).
     */
    private fun registerRemoteFriend(command: RemoteCommand): Boolean {
        val fid = command.fid.trim().take(32)
        if (fid.isEmpty()) return true
        val name = command.name.trim().take(28)
        if (name.isNotEmpty() || fid !in remoteFriendNames) {
            remoteFriendNames[fid] = if (name.isNotEmpty()) name else remoteFriendNames[fid].orEmpty()
            prefs.edit()
                .putStringSet(
                    "remote_friend_names",
                    remoteFriendNames.map { (id, display) -> "$id|$display" }.toSet()
                )
                .apply()
        }
        val allowed = fid !in remoteDeniedFids
        _uiState.update { state ->
            state.copy(
                remoteFriends = remoteFriendNames
                    .map { (id, display) ->
                        RemoteFriend(id, display.ifBlank { id.take(8) }, id !in remoteDeniedFids)
                    }
                    .sortedBy { it.name.lowercase() }
            )
        }
        return allowed
    }

    /** Owner toggles one friend's start permission from the Server dialog. */
    fun setRemoteFriendAllowed(fid: String, allowed: Boolean) {
        val id = fid.trim().take(32)
        if (id.isEmpty()) return
        if (allowed) remoteDeniedFids.remove(id) else remoteDeniedFids.add(id)
        prefs.edit().putStringSet("remote_denied_fids", remoteDeniedFids.toSet()).apply()
        _uiState.update { state ->
            state.copy(
                remoteFriends = state.remoteFriends.map {
                    if (it.fid == id) it.copy(allowed = allowed) else it
                }
            )
        }
    }

    /** Friend side: stable per-device id so the owner can allow/deny THIS phone. */
    private fun remoteFriendId(): String {
        prefs.getString("remote_friend_id", null)?.let { return it }
        val generated = java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit().putString("remote_friend_id", generated).apply()
        return generated
    }

    private fun remoteFriendName(): String =
        ("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}").trim().take(28)

    private fun handleRemoteCommand(command: RemoteCommand): RemoteStatus {
        val allowedForControl = registerRemoteFriend(command)
        val phase = _uiState.value.serverPhase
        return when (command.op) {
            RemoteStartProtocol.OP_STATUS -> remoteStatusFor(command.reqId)
            RemoteStartProtocol.OP_START, RemoteStartProtocol.OP_STOP -> {
                if (!allowedForControl) {
                    RemoteStatus(
                        reqId = command.reqId,
                        state = "denied",
                        msg = "Owner blocked this device from controlling the server."
                    )
                } else when (command.op) {
                    RemoteStartProtocol.OP_START -> handleRemoteStart(command, phase)
                    else -> handleRemoteStop(command, phase)
                }
            }
            else -> RemoteStatus(command.reqId, state = "error", msg = "Unknown op.")
        }
    }

    private fun handleRemoteStart(command: RemoteCommand, phase: ServerPhase): RemoteStatus =
        when (phase) {
                ServerPhase.RUNNING, ServerPhase.PREPARING -> remoteStatusFor(command.reqId)
                ServerPhase.STOPPING -> RemoteStatus(
                    reqId = command.reqId,
                    state = "stopping",
                    msg = "Waiting for the current session to stop."
                )
                else -> {
                    if (_uiState.value.activeInstance == null) {
                        RemoteStatus(command.reqId, state = "error", msg = "No profile selected on the owner's launcher.")
                    } else {
                        serverStart(copyWorld = true)
                        RemoteStatus(command.reqId, state = "starting", msg = "Starting…")
                    }
                }
            }

    private fun handleRemoteStop(command: RemoteCommand, phase: ServerPhase): RemoteStatus {
        if (phase == ServerPhase.RUNNING) serverStop()
        return RemoteStatus(
            reqId = command.reqId,
            state = if (phase == ServerPhase.RUNNING) "stopping" else "stopped"
        )
    }

    private fun remoteStatusFor(reqId: String): RemoteStatus {
        val phase = _uiState.value.serverPhase
        val state = when (phase) {
            ServerPhase.RUNNING -> "running"
            ServerPhase.PREPARING -> "starting"
            ServerPhase.STOPPING -> "stopping"
            ServerPhase.ERROR -> "error"
            ServerPhase.IDLE -> "stopped"
        }
        return RemoteStatus(
            reqId = reqId,
            state = state,
            addr = _uiState.value.serverAddress.orEmpty(),
            msg = _uiState.value.serverMessage
        )
    }

    /**
     * Friend side: ask the owner's gate to start/refresh. One MQTT session,
     * then poll status until the server is up (or fail with the owner's
     * error text). The join address arrives in the status reply — friends
     * never need the owner's IP up front.
     */
    fun remoteOwnerRequest(target: String, op: String) {
        if (_uiState.value.syncBusy) return
        val parsed = runCatching { app.localServerManager.parseSyncTarget(target) }
        if (parsed.isFailure) {
            _uiState.update {
                it.copy(syncStatus = parsed.exceptionOrNull()?.message ?: "Paste the owner's backup address first.")
            }
            return
        }
        val token = parsed.getOrThrow().third
        _uiState.update {
            it.copy(
                syncBusy = true,
                syncStatus = if (op == RemoteStartProtocol.OP_START) "Asking the owner's launcher…" else "Checking…"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val session = RemoteStartSession(
                token = token,
                friendId = remoteFriendId(),
                friendName = remoteFriendName()
            )
            try {
                if (!session.connect()) {
                    error("Couldn't reach the remote brokers — check the internet connection.")
                }
                val ack = session.send(op)
                    ?: error("The owner's launcher didn't answer. Is their Remote start toggle on?")
                val finalStatus = if (op == RemoteStartProtocol.OP_START &&
                    ack.state !in setOf("error", "running", "denied")
                ) {
                    _uiState.update { it.copy(syncStatus = "Owner is starting the server…") }
                    val deadline = System.currentTimeMillis() + 45_000
                    var last = ack
                    while (System.currentTimeMillis() < deadline) {
                        delay(2_500)
                        session.send(RemoteStartProtocol.OP_STATUS)?.let { last = it }
                        if (last.state == "running" || last.state == "error") break
                    }
                    when (last.state) {
                        "running" -> "Server is UP at ${last.addr.ifBlank { "?" }} — join via Multiplayer → Direct Connection."
                        "error" -> "Owner's server failed: ${last.msg.ifBlank { "see their console log" }}"
                        "denied" -> "Owner blocked this device from starting their server."
                        else -> "Start request sent, but the server didn't come up in time."
                    }
                } else {
                    when (ack.state) {
                        "running" -> "Owner's server is UP at ${ack.addr.ifBlank { "?" }} — join via Multiplayer → Direct Connection."
                        "error" -> "Owner said: ${ack.msg.ifBlank { "error" }}"
                        "denied" -> "Owner blocked this device from starting their server."
                        "stopped" -> "Owner's server is stopped."
                        else -> "Owner's server: ${ack.state}."
                    }
                }
                _uiState.update { it.copy(syncStatus = finalStatus) }
            } catch (t: Throwable) {
                _uiState.update { it.copy(syncStatus = "Remote start failed: ${t.message}") }
            } finally {
                session.close()
                _uiState.update { it.copy(syncBusy = false) }
            }
        }
    }

    /**
     * Field errors in plain words — raw JNI/exception text ("No implementation
     * found for void com.movtery…") scares users and hides the actual next step.
     * The full technical message always stays in the server log.
     */
    private fun friendlyServerError(raw: String): String = when {
        raw.contains("No implementation found") || raw.contains("UnsatisfiedLinkError") ->
            "The server engine failed to load. Force-close Kryon and start again — " +
                "if it keeps happening, reinstall the launcher (your worlds are safe)."
        raw.contains("libjli") || raw.contains("Java runtime is missing") ||
            raw.contains("Java executable missing") ->
            "Java is missing for this version — tap Play once on this profile to download it."
        raw.contains("chdir") ->
            "Couldn't open the server folder — tap Start server again."
        raw.contains("server.jar") || raw.contains("server jar") ->
            "The server download didn't finish — tap Start server again."
        raw.contains("Close Minecraft first") || raw.contains("world open") ->
            "Minecraft is using this world — close the game first, then start the server."
        raw.contains("No profile selected") ->
            "Pick a profile first, then open its Server dialog."
        raw.length > 160 -> raw.take(160) + "… (full detail in the log)"
        else -> raw
    }

    /** Read the :server process status file (starting → exited:<c> / failed:<m>). */
    private fun readServerStatus(serverDir: File): String = runCatching {
        File(serverDir, ServerHostService.STATUS_FILE).takeIf { it.isFile }?.readText()?.trim().orEmpty()
    }.getOrDefault("")

    private fun isServerProcessAlive(): Boolean = try {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.runningAppProcesses?.any { it.processName == "${app.packageName}:server" } == true
    } catch (t: Throwable) {
        false
    }

    /**
     * Replaces the old `process.waitFor()`: the server JVM runs in-process
     * inside the `:server` Android process, so liveness crosses back through
     * files — tail `server.log` (LoggerBridge) for UI lines and the save-all
     * latch, watch `.kryon_status` for the exit, and treat a vanished
     * `:server` process with no status as a crash (native abort / low-memory
     * kill). Settles the phase exactly like the old waitFor path did.
     */
    private suspend fun monitorServerSession(serverDir: File, worldName: String, mcVersion: String) {
        val logFile = File(serverDir, "server.log")
        val spawnAtMs = System.currentTimeMillis()

        var sawDone = false
        var readyProbeTries = 0

        /** Returns true when a newly tailed line carried the "Done (" readiness banner. */
        fun tailLog(): Boolean {
            var done = false
            runCatching {
                if (!logFile.isFile) return false
                val size = logFile.length()
                if (size < serverLogOffset) serverLogOffset = 0 // truncated
                if (size <= serverLogOffset) return false
                logFile.inputStream().use { ins ->
                    if (serverLogOffset > 0) ins.skip(serverLogOffset)
                    val bytes = ins.readBytes()
                    var lastNewline = -1
                    for (i in bytes.indices) if (bytes[i] == 10.toByte()) lastNewline = i
                    if (lastNewline >= 0) {
                        // Only whole lines: a partial line waits for the next tick.
                        String(bytes, 0, lastNewline + 1, Charsets.UTF_8)
                            .lineSequence()
                            .filter { it.isNotBlank() }
                            .forEach { line ->
                                if (line.contains("Done (")) done = true
                                appendServerLog(line)
                            }
                        serverLogOffset += lastNewline + 1
                    } else if (bytes.size > 65_536) {
                        serverLogOffset += bytes.size // no newline in a huge chunk — drop it
                    }
                }
            }
            return done
        }

        fun settle(finalPhase: ServerPhase, message: String, clearAddress: Boolean) {
            // Final backup: a graceful `stop` already flushed the world, so no
            // save-all is needed. Close the sync endpoint only AFTER the backup
            // exists — friends can fetch until the very last moment.
            runCatching {
                val entry = app.localServerManager.createSnapshot(serverDir, worldName, mcVersion)
                if (entry != null) appendServerLog("Final backup: ${entry.name}")
            }.onFailure { appendServerLog("Final backup failed: ${it.message}") }
            stopSnapshotEndpoint()
            _uiState.update {
                it.copy(
                    serverPhase = finalPhase,
                    serverMessage = message,
                    serverAddress = if (clearAddress) null else it.serverAddress,
                    serverSyncPath = null
                )
            }
        }

        while (_uiState.value.serverPhase == ServerPhase.RUNNING ||
            _uiState.value.serverPhase == ServerPhase.PREPARING ||
            _uiState.value.serverPhase == ServerPhase.STOPPING
        ) {
            if (tailLog()) sawDone = true
            val status = readServerStatus(serverDir)
            val timedOut = System.currentTimeMillis() - spawnAtMs
            when {
                status.startsWith("exited:") || status.startsWith("failed:") -> {
                    tailLog() // last lines flushed right before exit
                    val wasStopping = serverStopping
                    serverStopping = false
                    val exitCode = status.removePrefix("exited:").toIntOrNull() ?: -1
                    val message = when {
                        status.startsWith("failed:") ->
                            "Server failed: ${friendlyServerError(status.removePrefix("failed:"))} See the log below."
                        wasStopping -> "Server stopped — world saved."
                        exitCode == 0 -> "Server exited. See the log below."
                        else -> "Server exited (code $exitCode). See the log below."
                    }
                    settle(
                        if (wasStopping) ServerPhase.IDLE else ServerPhase.ERROR,
                        message,
                        clearAddress = wasStopping
                    )
                    return
                }
                status == ServerHostService.STATUS_STARTING && !isServerProcessAlive() && timedOut > 5_000 -> {
                    // Native abort or low-memory kill: the JVM died without writing status.
                    val wasStopping = serverStopping
                    serverStopping = false
                    settle(
                        if (wasStopping) ServerPhase.IDLE else ServerPhase.ERROR,
                        if (wasStopping) "Server stopped — world saved."
                        else "Server process died unexpectedly. See the log below.",
                        clearAddress = wasStopping
                    )
                    return
                }
                status.isEmpty() && !isServerProcessAlive() && timedOut > 15_000 -> {
                    serverStopping = false
                    settle(
                        ServerPhase.ERROR,
                        "Server process never started. See the log below.",
                        clearAddress = false
                    )
                    return
                }
            }
            // Readiness gate: PREPARING → RUNNING only when the server has
            // printed "Done (" AND the join port accepts a TCP connection.
            // (The old code published the address before the socket existed.)
            if (_uiState.value.serverPhase == ServerPhase.PREPARING) {
                val listening = sawDone &&
                    app.localServerManager.isPortListening("127.0.0.1", LocalServerManager.SERVER_PORT)
                when {
                    listening -> {
                        val lan = app.localServerManager.lanAddress()
                        val address = "${lan ?: "127.0.0.1"}:${LocalServerManager.SERVER_PORT}"
                        _uiState.update {
                            it.copy(
                                serverPhase = ServerPhase.RUNNING,
                                serverMessage = "Ready to join",
                                serverAddress = address
                            )
                        }
                        appendServerLog("Server ready — friends join at $address on the same WiFi.")
                        // Self-probe the published address: a miss means the
                        // string is wrong for this network (hotspot/VPN), and
                        // the owner needs that BEFORE a friend tries.
                        if (lan != null &&
                            !app.localServerManager.isPortListening(lan, LocalServerManager.SERVER_PORT)
                        ) {
                            appendServerLog(
                                "Heads-up: $address isn't reachable from this device — check the joining device is on the same WiFi (not a hotspot or VPN)."
                            )
                        }
                        startSnapshotEndpoint(serverDir, worldName, mcVersion)
                    }
                    sawDone -> {
                        readyProbeTries++
                        if (readyProbeTries > 20) {
                            settle(
                                ServerPhase.ERROR,
                                "The server said it was ready but the join port never opened — see the log below.",
                                clearAddress = false
                            )
                            return
                        }
                    }
                    System.currentTimeMillis() - spawnAtMs > 300_000 -> {
                        settle(
                            ServerPhase.ERROR,
                            "Server didn't start within 5 minutes — see the log below.",
                            clearAddress = false
                        )
                        return
                    }
                }
            }
            delay(400)
        }
    }

    /** Persist the owner-chosen server name (MOTD); applied at next server start. */
    fun updateInstanceServerMotd(motd: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val cleaned = motd.replace(Regex("[\\r\\n]+"), " ").trim().take(48)
                val updated = current.copy(settings = current.settings.copy(serverMotd = cleaned))
                app.instanceManager.saveInstance(updated)
                // activeInstance is derived from `instances` — refreshing the
                // list re-derives it with the new settings.
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Server name saved — applies at next start."
                    )
                }
            }
        }
    }

    /** Worlds (saves/) of a profile for the server world picker — background IO. */
    suspend fun listInstanceWorlds(instanceId: String): List<ServerWorldEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                File(app.instanceManager.instanceDir(instanceId), "saves")
                    .listFiles()
                    ?.filter { it.isDirectory && File(it, "level.dat").isFile }
                    ?.map { ServerWorldEntry(it.name, it.lastModified()) }
                    ?.sortedByDescending { it.lastPlayedMs }
                    ?: emptyList()
            }.getOrDefault(emptyList())
        }

    /**
     * One-shot world choice set synchronously by the picker, read by
     * serverStart before the async persist lands — otherwise the start would
     * race the save and host the previous selection.
     */
    @Volatile
    private var pendingServerWorld: Pair<String?, String?>? = null

    /** Persist the world picker choice (profile + world, or profile-only = fresh). */
    fun updateInstanceServerWorld(instanceId: String?, worldName: String?) {
        pendingServerWorld = instanceId to worldName
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(
                    settings = current.settings.copy(
                        serverWorldInstanceId = instanceId,
                        serverWorldName = worldName
                    )
                )
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = when {
                            instanceId == null -> "Server will use this profile's latest world."
                            worldName == null -> "Server set to start a fresh world."
                            else -> "Server world set to '$worldName'."
                        }
                    )
                }
            }
        }
    }

    /**
     * Persist the server engine (Vanilla/Paper); applied at the next server
     * start — the jar resolver downloads the matching build once.
     */
    fun updateInstanceServerEngine(engine: ServerEngine) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(settings = current.settings.copy(serverEngine = engine))
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = "Server type saved — applies at next start."
                    )
                }
            }
        }
    }

    /** Persist the crossplay toggle (Geyser + Floodgate); applied at the next start. */
    fun updateInstanceServerCrossplay(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(settings = current.settings.copy(serverCrossplay = enabled))
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (enabled) {
                            "Crossplay on — Geyser + Floodgate install at next start."
                        } else {
                            "Crossplay off — plugins removed at next start."
                        }
                    )
                }
            }
        }
    }

    /** Persist the version-bridge toggle (ViaVersion + ViaBackwards); applied at the next start. */
    fun updateInstanceServerVersionBridge(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val updated = current.copy(settings = current.settings.copy(serverVersionBridge = enabled))
                app.instanceManager.saveInstance(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (enabled) {
                            "Version bridge on — ViaVersion + ViaBackwards install at next start."
                        } else {
                            "Version bridge off — plugins removed at next start."
                        }
                    )
                }
            }
        }
    }

    fun serverStop() {
        val phase = _uiState.value.serverPhase
        // PREPARING is cancellable: the JVM may still be generating spawn, so
        // RCON can't reach it — skip the graceful wait and hard-stop instead.
        if (phase != ServerPhase.RUNNING && phase != ServerPhase.PREPARING) return
        val cancelling = phase == ServerPhase.PREPARING
        serverStopping = true
        _uiState.update {
            it.copy(
                serverPhase = ServerPhase.STOPPING,
                serverMessage = if (cancelling) "Cancelling — stopping the server…" else "Stopping — saving the world…"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val instance = _uiState.value.activeInstance ?: return@launch
            val serverDir = File(app.instanceManager.instanceDir(instance.id), "server")
            // Graceful stop over loopback RCON — no stdin exists in :server.
            val password = app.localServerManager.readRconPassword(serverDir)
            val graceful = password != null &&
                MinecraftRcon.exec("127.0.0.1", MinecraftRcon.PORT, password, "stop", timeoutMs = 5_000)
            if (!graceful && cancelling) {
                appendServerLog("Cancelling — stopping the server process.")
                runCatching {
                    app.startService(
                        Intent(app, ServerHostService::class.java).setAction(ServerHostService.ACTION_KILL)
                    )
                }.onFailure { appendServerLog("Cancel failed: ${it.message}") }
                return@launch
            }
            if (!graceful) appendServerLog("Graceful stop failed — waiting, then forcing the server down.")
            // monitorServerSession settles the phase once the JVM exits; give it
            // ~12 s before hard-killing the :server process.
            repeat(30) {
                delay(400)
                if (_uiState.value.serverPhase != ServerPhase.STOPPING) return@launch
                val status = readServerStatus(serverDir)
                if (status.startsWith("exited:") || status.startsWith("failed:")) return@launch
            }
            appendServerLog("Server did not exit — killing the server process.")
            runCatching {
                app.startService(
                    Intent(app, ServerHostService::class.java).setAction(ServerHostService.ACTION_KILL)
                )
            }.onFailure { appendServerLog("Hard stop failed: ${it.message}") }
        }
    }

    private fun postServerMessage(message: String) {
        _uiState.update { it.copy(serverMessage = message) }
    }

    private fun appendServerLog(line: String) {
        // `save-all flush` announces itself on stdout (SERVER_ARCHITECTURE §3.1);
        // the snapshot coroutine waits on this latch before zipping the world.
        if (line.contains("Saved the game")) {
            saveFlushLatch?.complete(Unit)
        }
        _uiState.update {
            it.copy(serverLog = (it.serverLog + line.take(400)).takeLast(200))
        }
    }

    fun updateInstanceRenderer(renderer: RendererBackend, scalePercent: Int, maxMemoryMb: Int? = null) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val device = _uiState.value.deviceProfile
                val ceiling = device?.let { PotatoOptimizer.safeDeviceHeapCeilingMb(it) } ?: 4096
                val safeMem = (maxMemoryMb ?: current.settings.maxMemoryMb).coerceIn(384, ceiling)

                val updated = current.copy(
                    settings = current.settings.copy(
                        maxMemoryMb = safeMem,
                        renderer = renderer,
                        resolutionScalePercent = scalePercent.coerceIn(35, 100)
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
                        statusBanner = "Saved ${renderer.displayName} @ ${updated.settings.resolutionScalePercent}% â€¢ ${safeMem} MB heap"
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

    fun updateInstanceGuiScale(guiScale: Int) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val clamped = guiScale.coerceIn(0, 4)
                val updated = current.copy(settings = current.settings.copy(guiScale = clamped))
                app.instanceManager.saveInstance(updated)
                applyInstanceOptions(updated)
                _uiState.update {
                    it.copy(
                        instances = app.instanceManager.listInstances(),
                        statusBanner = if (clamped == 0) {
                            "Inventory scale: Auto (Minecraft decides)"
                        } else {
                            "Inventory scale: GUI $clamped"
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
    private fun applyInstanceOptions(instance: MinecraftInstance) {
        val settings = instance.settings
        val scale = settings.guiScale
        val instanceDir = app.instanceManager.instanceDir(instance.id)
        // Active shaders make each render-distance chunk roughly 4x more expensive
        // (shadow pass + shader lighting). Clamp the launcher-managed view/sim
        // distance to 4 while a shader pack is on — disabling shaders later restores
        // the configured value because it is re-written from settings every launch.
        val renderDistance = if (ShaderMobileTuner.hasActiveShaderPack(instanceDir)) {
            minOf(settings.renderDistance.coerceIn(2, 16), 4)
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
            if (scale in 1..4) put("guiScale", scale.toString())
            put("renderDistance", renderDistance.toString())
            // Simulation distance drives server-side ticking cost; never exceed the view.
            put("simulationDistance", minOf(renderDistance, 8).toString())
            // The instance's FPS cap must reach options.txt on every launch — without this
            // the profile's maxFps only applied on the first-ever tune and later preset
            // changes silently did nothing to the in-game cap. 60/120 are the pre-uncap
            // legacy values: bump them to 260 so old instances stop re-imposing the old
            // launcher ceiling on every launch (260 = engine ceiling, not a real cap).
            val fpsCap = when (settings.targetFpsCap) {
                60, 120 -> 260
                else -> settings.targetFpsCap.coerceIn(30, 260)
            }
            if (fpsCap > 0) put("maxFps", fpsCap.toString())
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

    fun updateInstanceRenderDistance(distance: Int) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                val current = _uiState.value.activeInstance ?: return@withLock
                val clamped = distance.coerceIn(2, 16)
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
        val account = state.activeAccount!!
        val plan = state.optimizationPlan!!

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

        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            operationMutex.withLock {
                _uiState.update { it.copy(isBusyOperation = true) }
                try {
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
                                    statusBanner = "Login session expired for '${activeAccount.username}'. Sign in again in Settings â†’ Accounts, then press Play.",
                                    launchBlockedReason = "Session expired. Re-authenticate the account, then press Play."
                                )
                            }
                            return@withLock
                        }
                        // Reload in case validateSession refreshed the Microsoft token on disk.
                        activeAccount = app.accountRepository.loadAccounts()
                            .find { it.id == activeAccount.id }
                            ?: activeAccount
                        _uiState.update { it.copy(accounts = app.accountRepository.loadAccounts()) }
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
                    // Play-while-host (SERVER_ARCHITECTURE §2.1): while the local
                    // server runs, the client launches under the hosting tier
                    // override instead of the profile's selected tier.
                    val launchTier = hostingClientTier() ?: plan.tier
                    val activePlan = planForInstance(state.deviceProfile ?: DeviceProfile(), launchTier, activeInstance)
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
                } finally {
                    _installProgress.value = null
                    _uiState.update { it.copy(isBusyOperation = false) }
                }
            }
        }
    }

    /**
     * P0-C 7.1: one-shot FPS Boost install (Sodium, Lithium, FerriteCore,
     * ModernFix…). Respects the opt-out toggle and the applied flag; returns
     * true when the profile ends up fully boosted. Shared by the Fabric path
     * and the vanilla→Fabric conversion path.
     */
    private suspend fun applyFpsBoostMods(target: MinecraftInstance, plan: OptimizationPlan): Boolean {
        if (target.settings.potatoBoostApplied || !target.settings.potatoBoostAutoInstall) {
            return target.settings.potatoBoostApplied
        }
        val recommended = PotatoBoostCatalog.forLoaderAndVersion(target.modLoader, target.minecraftVersion)
        if (recommended.isEmpty()) return false
        _installProgress.value = InstallProgress("Installing FPS Boost mods (Sodium, Lithium)...", 0, recommended.size)
        val destDir = app.instanceManager.resourceDir(target.id, ResourceKind.MOD)
        val existing = buildExistingMap(target.id)
        val outcome = modCoordinator.installBatch(
            targets = recommended.map { it.modrinthSlug to it.displayName },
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
            deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb
        )
        return outcome.failed.isEmpty()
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
        return plan.copy(
            recommendedRenderer = settings.renderer.takeUnless { it == RendererBackend.AUTO } ?: plan.recommendedRenderer,
            resolutionScalePercent = settings.resolutionScalePercent.coerceIn(35, 100),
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
        val requestedRenderer = when {
            hasGl3Mod -> RendererBackend.MOBILE_GLUES
            instance.settings.renderer == RendererBackend.AUTO -> plan.recommendedRenderer
            else -> instance.settings.renderer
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
            !hasGl3Mod &&
            pendingFlip.substringBefore('|') == instance.id &&
            pendingFlip.substringAfter('|', "") == requestedRenderer.id
        ) {
            prefs.edit()
                .remove("renderer_fallback_pending")
                .putString("renderer_fallback_done", instance.id)
                .apply()
            if (requestedRenderer == RendererBackend.MOBILE_GLUES) RendererBackend.GL4ES else RendererBackend.MOBILE_GLUES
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
        val effectiveInstance = if (effectiveRenderer != instance.settings.renderer) {
            instance.copy(settings = instance.settings.copy(renderer = effectiveRenderer))
        } else instance
        val parsedMc = MinecraftVersion.parseOrNull(instance.minecraftVersion)
        val reqJava = preparedFiles?.requiredJavaMajor ?: parsedMc?.requiredJavaMajor ?: 21
        val lwjglVer = parsedMc?.lwjglComponentVersion ?: "3.3.3"
        val matchingJre = app.runtimePackManager.findBestJre(reqJava)
        val rendererLib = app.rendererPackManager.findRendererLib(effectiveRenderer)
        val lwjglJars = app.rendererPackManager.findLwjglOverrideJars(lwjglVer, includeLwjglx = false)
        val lwjglNatives = app.rendererPackManager.lwjglNativesDir(lwjglVer).takeIf { it.isDirectory }?.absolutePath
        val jnaDir = app.rendererPackManager.findJnaNativesDir(preparedFiles?.jnaVersion)?.absolutePath
        val processLibraryPath = app.rendererPackManager.buildProcessLibraryPath(
            nativeLibDir = app.applicationInfo.nativeLibraryDir,
            backend = effectiveRenderer,
            lwjglVersion = lwjglVer,
            jnaVersion = preparedFiles?.jnaVersion
        )
        val runtimeLibraryPath = app.rendererPackManager.buildNativeLibraryPath(
            nativeLibDir = app.applicationInfo.nativeLibraryDir,
            backend = effectiveRenderer,
            jreRootDir = matchingJre?.rootDir,
            lwjglVersion = lwjglVer,
            jnaVersion = preparedFiles?.jnaVersion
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
        ShaderMobileTuner.tuneForExtremePerformance(
            dir,
            cpuCores,
            instance.minecraftVersion,
            _uiState.value.deviceProfile?.totalRamMb
        )
        val shadersActive = ShaderMobileTuner.hasActiveShaderPack(dir)
        // FSR1 sharp-upscales whenever we render below native (render-scale
        // slider, tier presets, shader profile caps) — a raw upscale is the
        // blur the quality gate forbids. MobileGlues-only; GL4ES launches
        // ignore this key.
        val fsr1Setting = if (
            shadersActive || effectiveInstance.settings.resolutionScalePercent < 100
        ) 1 else 0
        runCatching {
            val enableTimerQuery = gpuVendorName == "ADRENO" || gpuVendorName == "XCLIPSE"
            File(mobileGluesDir, "config.json").writeText(
                """{"enableAngle":false,"ignoreError":1,"enableExtTimerQuery":$enableTimerQuery,"enableExtComputeShader":true,"enableExtDirectStateAccess":true,"maxGlslCacheSize":256,"angleDepthClearFixMode":0,"bufferCoherentAsFlush":1,"fsr1Setting":$fsr1Setting,"hideMGEnvLevel":0}"""
            )
        }

        val baseSpec = LaunchArgsBuilder.build(
            instance = effectiveInstance,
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
            is64BitProcess = Process.is64Bit()
        )
        return baseSpec.copy(
            runtimeLibraryPath = runtimeLibraryPath,
            environment = baseSpec.environment + mapOf(
                "KRYON_GPU_VENDOR" to gpuVendorName,
                "KRYON_FSR1" to fsr1Setting.toString()
            )
        )
    }

    /**
     * Generates a lightweight local resource pack for offline accounts so the user's selected
     * skin actually appears in-game on all supported Minecraft versions (1.13â€“26.x).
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
            val packEntry = "\"file/KryonSkinPack\""

            val skinFile = activeSkin?.localFilePath?.let(::File)?.takeIf { it.isFile }
            if (account.authType != AuthType.OFFLINE || skinFile == null) {
                if (packDir.exists()) packDir.deleteRecursively()
                if (optionsFile.isFile) {
                    val lines = optionsFile.readLines().map { line ->
                        if (line.startsWith("resourcePacks:[")) {
                            line.replace(",$packEntry", "").replace("$packEntry,", "").replace(packEntry, "")
                        } else line
                    }
                    AtomicFileWriter.writeText(optionsFile, lines.joinToString("\n") + "\n")
                }
                return
            }

            val packFormat = when {
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "26.1") -> 64
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.21.4") -> 46
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.21.2") -> 42
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.21") -> 34
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.20.5") -> 32
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.20.3") -> 22
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.20.2") -> 18
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.20") -> 15
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.19.4") -> 13
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.19.3") -> 12
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.19") -> 9
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.18") -> 8
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.17") -> 7
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.16.2") -> 6
                MinecraftVersion.isAtLeast(instance.minecraftVersion, "1.15") -> 5
                else -> 4
            }

            packDir.mkdirs()
            File(packDir, "pack.mcmeta").writeText(
                """{"pack":{"pack_format":$packFormat,"supported_formats":[4,99],"description":"Kryon Active Skin"}}"""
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
            val packEntry = "\"file/$packFileName\""
            instanceDir.mkdirs()
            val lines = if (optionsFile.isFile) optionsFile.readLines().toMutableList() else mutableListOf()
            val rpIdx = lines.indexOfFirst { it.startsWith("resourcePacks:") }
            if (rpIdx >= 0) {
                val cur = lines[rpIdx]
                if (packEntry !in cur && cur.endsWith("]")) {
                    val inner = cur.removePrefix("resourcePacks:[").removeSuffix("]").trim()
                    val updatedInner = if (inner.isEmpty()) packEntry else "$inner,$packEntry"
                    lines[rpIdx] = "resourcePacks:[$updatedInner]"
                }
            } else {
                lines.add("resourcePacks:[\"vanilla\",$packEntry]")
            }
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
                        // Mirror the launch-time hosting override in the refreshed
                        // preview spec so preview and launch never disagree.
                        val hostingTier = hostingClientTier()
                        val plan = state.optimizationPlan?.let { p ->
                            hostingTier?.let { p.copy(tier = it) } ?: p
                        }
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
                                hostingClientTier()?.let { hosted ->
                                    append("Play-while-hosting: client tier auto-tuned to $hosted. ")
                                }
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
                val deviceRamMb = _uiState.value.deviceProfile?.totalRamMb ?: 4096
                // Shader render-scale caps: ≤4.2 GB devices are GPU-bound in the
                // shader pass (field report: 5-7 FPS), so they render at 40% and let
                // FSR1 upscale; the mid step (4.2-6 GB) renders at 50% for peak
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

                val config = PendingLaunchConfig(
                    instanceId = active.id,
                    instanceName = active.name,
                    minecraftVersion = active.minecraftVersion,
                    javaMajor = matchedJre.majorVersion,
                    rendererId = spec.activeRenderer.id,
                    rendererLibPath = spec.environment["KRYON_EGL_LIBRARY"].orEmpty(),
                    scalePercent = effectiveScalePercent,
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
                    hasVoiceMod = hasVoiceMod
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
            _uiState.update {
                it.copy(
                    accounts = app.accountRepository.loadAccounts(),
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
            _uiState.update { state ->
                authResult.fold(
                    onSuccess = { acc ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            isWaitingForMicrosoftLogin = false,
                            microsoftDeviceCode = null,
                            microsoftVerificationUrl = null,
                            accounts = app.accountRepository.loadAccounts(),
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
            _uiState.update { state ->
                result.fold(
                    onSuccess = { acc ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            accounts = app.accountRepository.loadAccounts(),
                            statusBanner = "Signed into Ely.by as ${acc.username}"
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            statusBanner = "Ely.by sign-in failed: ${err.message}"
                        )
                    }
                )
            }
            maybeAutoFetchActiveAccountSkin()
        }
    }

    fun selectAccount(accountId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(accounts = app.accountRepository.selectAccount(accountId)) }
            maybeAutoFetchActiveAccountSkin()
        }
    }

    fun removeAccount(accountId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(accounts = app.accountRepository.removeAccount(accountId)) }
        }
    }

    fun fetchOnlineSkin(username: String, model: SkinModel = SkinModel.CLASSIC) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(isBusyAuthOrSkin = true) }
            val res = app.skinRepository.fetchOnlineSkin(username, model)
            _uiState.update { state ->
                res.fold(
                    onSuccess = { profile ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            skins = app.skinRepository.loadSkins(),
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
            _uiState.update { state ->
                res.fold(
                    onSuccess = { profile ->
                        state.copy(
                            isBusyAuthOrSkin = false,
                            skins = app.skinRepository.loadSkins(),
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
            _uiState.update { state ->
                res.fold(
                    onSuccess = { profile ->
                        state.copy(
                            skins = app.skinRepository.loadSkins(),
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
            _uiState.update { it.copy(skins = app.skinRepository.setActiveSkin(skinId)) }
        }
    }

    fun deleteSkin(skinId: String) {
        viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(skins = app.skinRepository.deleteSkin(skinId)) }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectSearchResourceKind(kind: ResourceKind) {
        _uiState.update { it.copy(searchResourceKind = kind) }
        searchModrinth()
    }

    /** Latest Modrinth search; a new query cancels the old one so stale results never win. */
    private var modrinthSearchJob: Job? = null

    fun searchModrinth() {
        val state = _uiState.value
        val active = state.activeInstance
        modrinthSearchJob?.cancel()
        modrinthSearchJob = viewModelScope.launch(Dispatchers.IO + ioExceptionHandler) {
            _uiState.update { it.copy(isSearchingMods = true) }
            val res = app.modrinthClient.search(
                ModSearchQuery(
                    query = state.searchQuery,
                    resourceKind = state.searchResourceKind,
                    minecraftVersion = active?.minecraftVersion,
                    modLoader = active?.modLoader
                )
            )
            _uiState.update { s ->
                res.fold(
                    onSuccess = { items -> s.copy(isSearchingMods = false, searchResults = items) },
                    onFailure = { err ->
                        s.copy(isSearchingMods = false, statusBanner = "Modrinth error: ${err.message}")
                    }
                )
            }
        }
    }

    fun installModrinthProject(project: ModProject) {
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
                                kind = project.resourceKind
                            )
                        )
                    }

                    var setupNote = ""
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
                        val shaderFileName = outcome.installed.first().fileName
                        val configDir = File(app.instanceManager.instanceDir(instance.id), "config").apply { mkdirs() }
                        File(configDir, "iris.properties").writeText("shaderPack=$shaderFileName\nenableShaders=true\n")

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
                            if (deps > 0) "Installed ${project.title} (+$deps dependency)$setupNote."
                            else "Installed ${project.title}$setupNote!"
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
                        deviceTotalRamMb = _uiState.value.deviceProfile?.totalRamMb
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
                        dest.writeText(scrubbed)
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
            if (!gameProcessAlive && activeSession.isFile && activeSession.length() > 0L) {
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
                    val logTail = runCatching {
                        if (latestLog.isFile) latestLog.readLines().takeLast(100).joinToString("\n") else ""
                    }.getOrDefault("")
                    val hsErr = crashDir.listFiles()
                        ?.filter { it.isFile && it.name.startsWith("hs_err_${instanceId}_") }
                        ?.maxByOrNull { it.lastModified() }
                    val recovered = buildString {
                        appendLine("=== Minecraft game process stopped unexpectedly ===")
                        appendLine("The dedicated game process ended before it cleared its launch checkpoint.")
                        appendLine("This can be caused by a native crash, Android process termination, or a forced stop; the checkpoint alone does not identify the cause.")
                        append(checkpoint)
                        if (logTail.isNotBlank()) {
                            appendLine()
                            appendLine("=== Latest Minecraft log (last 100 lines) ===")
                            appendLine(logTail)
                        }
                        if (hsErr?.isFile == true) {
                            appendLine()
                            appendLine("=== JVM fatal-error log (tail) ===")
                            appendLine(runCatching { hsErr.readText().takeLast(6000) }.getOrDefault(""))
                        }
                    }
                    val dest = File(crashDir, "recovered_game_${System.currentTimeMillis()}.txt")
                    dest.writeText(LaunchArgsBuilder.redactCrashReport(recovered))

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
                    activeSession.delete()
                }
            } else if (!activeSession.isFile) {
                // Checkpoint cleared = the last session reached its first frame, so the
                // renderer choice proved itself: allow a future one-shot flip again.
                prefs.edit().remove("renderer_fallback_done").apply()
            }

            val legacyCrash = File(app.filesDir, "last_game_crash.txt")
            if (legacyCrash.isFile && legacyCrash.length() > 0L) {
                val dest = File(crashDir, "crash_legacy_${System.currentTimeMillis()}.txt")
                runCatching {
                    legacyCrash.copyTo(dest, overwrite = true)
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
            _crashReportText.value = formatted
        }
    }

    private fun formatCrashTextPreservingRootCause(raw: String): String {
        val maxChars = 6000
        if (raw.length <= maxChars) return raw.trim()
        val head = raw.take(1800)
        val tail = raw.takeLast(3800)
        return "$head\n\n... [middle ${raw.length - 5600} chars omitted] ...\n\n$tail"
    }

    fun dismissCrashReport(deleteLogs: Boolean = true) {
        val toClear = displayedCrashFiles
        displayedCrashFiles = emptyList()
        _crashReportText.value = null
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
