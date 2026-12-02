package com.kryon.launcher.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kryon.launcher.GameActivity
import com.kryon.launcher.KryonApplication
import com.kryon.launcher.PendingLaunchConfig
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.InstanceSettings
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ModSearchQuery
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.model.SkinProfile
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.core.performance.DeviceProfiler
import com.kryon.launcher.core.performance.PotatoBoostCatalog
import com.kryon.launcher.core.performance.PotatoMinecraftOptionsTuner
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.core.runtime.InstalledJre
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.core.runtime.RendererPackStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream

data class KryonUiState(
    val themePreset: ThemePreset = ThemePreset.CATPPUCCIN_MOCHA,
    val reducedAnimations: Boolean = false,
    val deviceProfile: DeviceProfile? = null,
    val optimizationPlan: OptimizationPlan? = null,
    val installedJres: List<InstalledJre> = emptyList(),
    val rendererStatuses: List<RendererPackStatus> = emptyList(),
    val lwjglJarCount: Int = 0,
    val isEngineReady: Boolean = false,
    val isDownloadingRuntime: Boolean = false,
    val availableMcVersions: List<String> = DEFAULT_MC_VERSIONS,
    val instances: List<MinecraftInstance> = emptyList(),
    val selectedInstanceId: String? = null,
    val instanceMods: List<InstalledResource> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val skins: List<SkinProfile> = emptyList(),
    val searchResults: List<ModProject> = emptyList(),
    val installedSlugs: Set<String> = emptySet(),
    val searchResourceKind: ResourceKind = ResourceKind.MOD,
    val searchQuery: String = "",
    val isSearchingMods: Boolean = false,
    val isInstallingItem: Boolean = false,
    val isBusyAuthOrSkin: Boolean = false,
    val statusBanner: String? = null,
    val preparedGameFiles: PreparedGameFiles? = null,
    val launchPreviewSpec: LaunchSpec? = null,
    val readyLibJliPath: String? = null
) {
    val activeInstance: MinecraftInstance?
        get() = instances.find { it.id == selectedInstanceId } ?: instances.firstOrNull()

    val activeAccount: Account?
        get() = accounts.find { it.isSelected } ?: accounts.firstOrNull()

    val activeSkin: SkinProfile?
        get() = skins.find { it.isActive } ?: skins.firstOrNull()

    companion object {
        val DEFAULT_MC_VERSIONS = listOf("1.21.4", "1.21.1", "1.20.4", "1.20.1", "1.19.4", "1.18.2", "1.16.5")
    }
}

class KryonViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KryonApplication
    private val prefs = application.getSharedPreferences("kryon_prefs", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(KryonUiState())
    val uiState: StateFlow<KryonUiState> = _uiState.asStateFlow()

    // Separate StateFlow so 200ms download ticks don't recompose the whole Play screen
    private val _installProgress = MutableStateFlow<InstallProgress?>(null)
    val installProgress: StateFlow<InstallProgress?> = _installProgress.asStateFlow()

    private val _crashReportText = MutableStateFlow<String?>(null)
    val crashReportText: StateFlow<String?> = _crashReportText.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            bootstrap()
        }
    }

    private suspend fun bootstrap() {
        val device = DeviceProfiler.inspect(app)
        val plan = PotatoOptimizer.buildPlan(device)
        val savedThemeName = prefs.getString("theme_preset", null)
        val initialTheme = savedThemeName?.let { name ->
            ThemePreset.entries.find { it.name == name }
        } ?: if (plan.tier == PerformanceTier.POTATO) {
            ThemePreset.AMOLED_POTATO
        } else {
            ThemePreset.CATPPUCCIN_MOCHA
        }

        val reducedAnim = prefs.getBoolean("reduced_anim", plan.enableReducedLauncherAnimations)

        var instances = app.instanceManager.listInstances()
        if (instances.isEmpty()) {
            val starter = app.instanceManager.createInstance(
                name = "Survival ${plan.suggestedMcVersion}",
                minecraftVersion = plan.suggestedMcVersion,
                modLoader = ModLoader.FABRIC,
                settings = InstanceSettings(
                    maxMemoryMb = plan.recommendedMaxMemoryMb,
                    renderer = plan.recommendedRenderer,
                    resolutionScalePercent = plan.resolutionScalePercent,
                    targetFpsCap = plan.targetFpsCap
                )
            )
            PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                app.instanceManager.instanceDir(starter.id),
                plan.tier,
                starter.minecraftVersion
            )
            instances = listOf(starter)
        }

        var accounts = app.accountRepository.loadAccounts()
        if (accounts.isEmpty()) {
            app.accountRepository.addOfflineAccount("Player")
            accounts = app.accountRepository.loadAccounts()
        }

        val skins = app.skinRepository.loadSkins()
        val selectedId = instances.firstOrNull()?.id
        val mods = selectedId?.let { app.instanceManager.listResources(it, ResourceKind.MOD) }.orEmpty()

        val jres = app.runtimePackManager.listInstalledJres()
        val renderers = app.rendererPackManager.listRendererStatuses()
        val lwjglCount = app.rendererPackManager.findLwjglOverrideJars().size
        val engineReady = app.rendererPackManager.isEngineReady()

        _uiState.update {
            it.copy(
                themePreset = initialTheme,
                reducedAnimations = reducedAnim,
                deviceProfile = device,
                optimizationPlan = plan,
                installedJres = jres,
                rendererStatuses = renderers,
                lwjglJarCount = lwjglCount,
                isEngineReady = engineReady,
                instances = instances,
                selectedInstanceId = selectedId,
                instanceMods = mods,
                accounts = accounts,
                skins = skins
            )
        }

        // Fetch release list in background for Version Picker
        app.mojangInstaller.fetchVersionManifest().onSuccess { manifest ->
            val releases = manifest.versions
                .filter { it.type == "release" }
                .map { it.id }
                .take(25)
            if (releases.isNotEmpty()) {
                _uiState.update { it.copy(availableMcVersions = releases) }
            }
        }
    }

    fun selectTheme(preset: ThemePreset) {
        prefs.edit().putString("theme_preset", preset.name).apply()
        _uiState.update { it.copy(themePreset = preset) }
    }

    fun setReducedAnimations(enabled: Boolean) {
        prefs.edit().putBoolean("reduced_anim", enabled).apply()
        _uiState.update { it.copy(reducedAnimations = enabled) }
    }

    fun selectInstance(instanceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val mods = app.instanceManager.listResources(instanceId, ResourceKind.MOD)
            _uiState.update { it.copy(selectedInstanceId = instanceId, instanceMods = mods) }
        }
    }

    fun createInstance(name: String, mcVersion: String, loader: ModLoader) {
        viewModelScope.launch(Dispatchers.IO) {
            val plan = _uiState.value.optimizationPlan
            val created = app.instanceManager.createInstance(
                name = name,
                minecraftVersion = mcVersion,
                modLoader = loader,
                settings = InstanceSettings(
                    maxMemoryMb = plan?.recommendedMaxMemoryMb ?: 1024,
                    renderer = plan?.recommendedRenderer ?: RendererBackend.AUTO,
                    resolutionScalePercent = plan?.resolutionScalePercent ?: 75,
                    targetFpsCap = plan?.targetFpsCap ?: 60
                )
            )
            PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                app.instanceManager.instanceDir(created.id),
                plan?.tier ?: PerformanceTier.POTATO,
                created.minecraftVersion
            )
            val updated = app.instanceManager.listInstances()
            _uiState.update {
                it.copy(
                    instances = updated,
                    selectedInstanceId = created.id,
                    instanceMods = emptyList(),
                    statusBanner = "Created '${created.name}' (${created.minecraftVersion})"
                )
            }
        }
    }

    fun deleteInstance(instanceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            app.instanceManager.deleteInstance(instanceId)
            val remaining = app.instanceManager.listInstances()
            val nextId = remaining.firstOrNull()?.id
            val nextMods = nextId?.let { id -> app.instanceManager.listResources(id, ResourceKind.MOD) }.orEmpty()
            _uiState.update {
                it.copy(
                    instances = remaining,
                    selectedInstanceId = nextId,
                    instanceMods = nextMods,
                    statusBanner = "Profile deleted."
                )
            }
        }
    }

    fun applyPerformancePreset(tier: PerformanceTier) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _uiState.value.activeInstance
            val device = _uiState.value.deviceProfile
            val basePlan = device?.let { PotatoOptimizer.buildPlan(it, preferShaders = tier == PerformanceTier.HIGH) }

            val targetScale = when (tier) {
                PerformanceTier.POTATO -> 50
                PerformanceTier.LOW -> 75
                PerformanceTier.BALANCED -> 100
                PerformanceTier.HIGH -> 100
            }
            val targetFps = when (tier) {
                PerformanceTier.POTATO -> 30
                PerformanceTier.LOW -> 60
                PerformanceTier.BALANCED -> 60
                PerformanceTier.HIGH -> 120
            }
            val targetRenderer = when (tier) {
                PerformanceTier.POTATO -> RendererBackend.GL4ES
                else -> RendererBackend.MOBILE_GLUES
            }
            val reducedAnim = tier == PerformanceTier.POTATO || tier == PerformanceTier.LOW
            setReducedAnimations(reducedAnim)

            if (current != null) {
                val updated = current.copy(
                    settings = current.settings.copy(
                        renderer = targetRenderer,
                        resolutionScalePercent = targetScale,
                        targetFpsCap = targetFps
                    )
                )
                app.instanceManager.saveInstance(updated)
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    app.instanceManager.instanceDir(updated.id),
                    tier,
                    updated.minecraftVersion
                )
            }

            _uiState.update { state ->
                state.copy(
                    instances = app.instanceManager.listInstances(),
                    optimizationPlan = basePlan?.copy(
                        tier = tier,
                        recommendedRenderer = targetRenderer,
                        resolutionScalePercent = targetScale,
                        targetFpsCap = targetFps,
                        enableReducedLauncherAnimations = reducedAnim
                    ) ?: state.optimizationPlan,
                    statusBanner = "${tier.displayName} active ($targetScale% scale • $targetFps FPS cap)"
                )
            }
        }
    }

    fun updateInstanceRenderer(renderer: RendererBackend, scalePercent: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _uiState.value.activeInstance ?: return@launch
            val updated = current.copy(
                settings = current.settings.copy(
                    renderer = renderer,
                    resolutionScalePercent = scalePercent.coerceIn(50, 100)
                )
            )
            app.instanceManager.saveInstance(updated)
            _uiState.update {
                it.copy(
                    instances = app.instanceManager.listInstances(),
                    statusBanner = "Saved ${renderer.displayName} @ ${updated.settings.resolutionScalePercent}% scale"
                )
            }
        }
    }

    fun toggleInstalledMod(fileName: String) {
        val instance = _uiState.value.activeInstance ?: return
        viewModelScope.launch(Dispatchers.IO) {
            app.instanceManager.toggleResource(instance.id, ResourceKind.MOD, fileName)
            val updatedMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
            _uiState.update { it.copy(instanceMods = updatedMods) }
        }
    }

    fun playActiveInstance() {
        if (_installProgress.value != null) return
        val state = _uiState.value
        val instance = state.activeInstance ?: return
        val account = state.activeAccount ?: return
        val plan = state.optimizationPlan ?: return

        viewModelScope.launch(Dispatchers.IO) {
            _installProgress.value = InstallProgress("Preparing ${instance.name}...", 0, 1)

            val vanillaResult = app.mojangInstaller.installVanilla(instance.minecraftVersion) { prog ->
                _installProgress.value = prog
            }

            if (vanillaResult.isFailure) {
                _installProgress.value = null
                _uiState.update {
                    it.copy(statusBanner = "Game install failed: ${vanillaResult.exceptionOrNull()?.message}")
                }
                return@launch
            }

            var preparedFiles = vanillaResult.getOrThrow()

            if (instance.modLoader == ModLoader.FABRIC) {
                val fabricRes = app.fabricInstaller.installFabric(preparedFiles) { prog ->
                    _installProgress.value = prog
                }
                if (fabricRes.isFailure) {
                    _installProgress.value = null
                    _uiState.update {
                        it.copy(statusBanner = "Fabric setup failed: ${fabricRes.exceptionOrNull()?.message}")
                    }
                    return@launch
                }
                preparedFiles = fabricRes.getOrThrow()
            }

            val authlibPath = if (account.useAuthlibInjector) {
                _installProgress.value = InstallProgress("Checking authlib-injector...", 0, 1)
                app.authlibInjectorInstaller.ensureInstalled().fold(
                    onSuccess = { it.absolutePath },
                    onFailure = { err ->
                        _installProgress.value = null
                        _uiState.update { it.copy(statusBanner = "Authlib failed: ${err.message}") }
                        return@launch
                    }
                )
            } else {
                File(app.filesDir, "runtimes/authlib-injector.jar").absolutePath
            }

            val spec = buildSpecForInstance(instance, account, plan, authlibPath, preparedFiles)
            val matchingJre = app.runtimePackManager.findBestJre(preparedFiles.requiredJavaMajor)

            _installProgress.value = null
            _uiState.update {
                it.copy(
                    installedJres = app.runtimePackManager.listInstalledJres(),
                    rendererStatuses = app.rendererPackManager.listRendererStatuses(),
                    lwjglJarCount = app.rendererPackManager.findLwjglOverrideJars().size,
                    isEngineReady = app.rendererPackManager.isEngineReady(),
                    preparedGameFiles = preparedFiles,
                    launchPreviewSpec = spec,
                    readyLibJliPath = matchingJre?.libJliPath
                )
            }
        }
    }

    private fun buildSpecForInstance(
        instance: MinecraftInstance,
        account: Account,
        plan: OptimizationPlan,
        authlibPath: String,
        preparedFiles: PreparedGameFiles?
    ): LaunchSpec {
        val dir = app.instanceManager.instanceDir(instance.id)
        val effectiveRenderer = if (instance.settings.renderer == RendererBackend.AUTO) {
            plan.recommendedRenderer
        } else {
            instance.settings.renderer
        }
        val reqJava = preparedFiles?.requiredJavaMajor ?: 21
        val matchingJre = app.runtimePackManager.findBestJre(reqJava)
        val rendererLib = app.rendererPackManager.findRendererLib(effectiveRenderer)
        val lwjglJars = app.rendererPackManager.findLwjglOverrideJars()
        val ldLibraryPath = app.rendererPackManager.buildNativeLibraryPath(
            nativeLibDir = app.applicationInfo.nativeLibraryDir,
            backend = effectiveRenderer,
            jreRootDir = matchingJre?.rootDir
        )
        val javaHome = matchingJre?.rootDir?.let { root ->
            val jreSub = File(root, "jre")
            if (jreSub.exists()) jreSub.absolutePath else root.absolutePath
        }
        return LaunchArgsBuilder.build(
            instance = instance,
            instanceDir = dir,
            account = account,
            plan = plan,
            authlibInjectorJarPath = authlibPath,
            preparedGameFiles = preparedFiles,
            lwjglOverrideJars = lwjglJars,
            rendererLibPath = rendererLib?.absolutePath,
            ldLibraryPath = ldLibraryPath,
            javaHomeDir = javaHome,
            nativeEngineDir = app.rendererPackManager.nativeEngineDir.absolutePath,
            cacheDirPath = app.cacheDir.absolutePath
        )
    }

    fun installCompleteRuntime(requiredMajor: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isDownloadingRuntime = true, statusBanner = "Setting up Java & Graphics Engine...") }

            var jrePath = app.runtimePackManager.findBestJre(requiredMajor)?.libJliPath
            if (jrePath == null) {
                val preset = app.runtimePackManager.presetForDevice(requiredMajor)
                val jreRes = app.runtimePackManager.downloadAndInstallJre(preset) { status ->
                    _uiState.update { it.copy(statusBanner = status) }
                }
                if (jreRes.isFailure) {
                    _uiState.update {
                        it.copy(
                            isDownloadingRuntime = false,
                            statusBanner = "Java download failed: ${jreRes.exceptionOrNull()?.message}"
                        )
                    }
                    return@launch
                }
                jrePath = jreRes.getOrThrow().libJliPath
            }

            if (!app.rendererPackManager.isEngineReady()) {
                val engineRes = app.rendererPackManager.downloadCompleteEnginePack { status ->
                    _uiState.update { it.copy(statusBanner = status) }
                }
                if (engineRes.isFailure) {
                    _uiState.update {
                        it.copy(
                            isDownloadingRuntime = false,
                            installedJres = app.runtimePackManager.listInstalledJres(),
                            readyLibJliPath = jrePath,
                            statusBanner = "Graphics engine failed: ${engineRes.exceptionOrNull()?.message}"
                        )
                    }
                    return@launch
                }
            }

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

                state.copy(
                    isDownloadingRuntime = false,
                    installedJres = app.runtimePackManager.listInstalledJres(),
                    rendererStatuses = app.rendererPackManager.listRendererStatuses(),
                    lwjglJarCount = app.rendererPackManager.findLwjglOverrideJars().size,
                    isEngineReady = app.rendererPackManager.isEngineReady(),
                    readyLibJliPath = jrePath,
                    launchPreviewSpec = refreshedSpec,
                    statusBanner = "Engine ready! Tap Start Game."
                )
            }
        }
    }

    fun launchGameSurface(context: Context, spec: LaunchSpec, libJliPath: String?) {
        val state = _uiState.value
        val active = state.activeInstance
        val jreRoot = if (!libJliPath.isNullOrBlank()) {
            state.installedJres.find { it.libJliPath == libJliPath }?.rootDir?.absolutePath
                ?: File(libJliPath).parentFile?.parentFile?.parentFile?.absolutePath.orEmpty()
        } else ""

        val totalRamMb = state.deviceProfile?.totalRamMb ?: 4096
        val lowRamFreeLauncher = totalRamMb <= 3400 && !libJliPath.isNullOrBlank()

        val config = PendingLaunchConfig(
            instanceName = active?.name ?: "Kryon",
            rendererId = spec.activeRenderer.id,
            rendererLibPath = spec.environment["KRYON_EGL_LIBRARY"].orEmpty(),
            scalePercent = active?.settings?.resolutionScalePercent ?: 75,
            workingDir = spec.workingDir.absolutePath,
            jreRoot = jreRoot,
            libJliPath = libJliPath.orEmpty(),
            nativeEngineDir = app.rendererPackManager.nativeEngineDir.absolutePath,
            ldLibraryPath = spec.environment["LD_LIBRARY_PATH"].orEmpty(),
            relaunchLauncherOnExit = lowRamFreeLauncher,
            launchArgs = spec.jvmArgs + spec.gameArgs,
            environment = spec.environment
        )
        val configFile = File(app.filesDir, "pending_launch.json")
        configFile.writeText(Json.encodeToString(config))

        val intent = Intent(context, GameActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(GameActivity.EXTRA_CONFIG_PATH, configFile.absolutePath)
        }
        dismissLaunchPreview()
        context.startActivity(intent)

        // Free ~100 MB on <= 3 GB RAM potato phones while Minecraft runs
        if (lowRamFreeLauncher) {
            (context as? Activity)?.finishAffinity()
        }
    }

    fun openTouchControlsEditor(context: Context) {
        val active = _uiState.value.activeInstance
        val config = PendingLaunchConfig(
            instanceName = active?.name ?: "Touch Layout",
            rendererId = "gl4es",
            scalePercent = active?.settings?.resolutionScalePercent ?: 75
        )
        val configFile = File(app.filesDir, "pending_launch.json")
        configFile.writeText(Json.encodeToString(config))
        context.startActivity(
            Intent(context, GameActivity::class.java).apply {
                putExtra(GameActivity.EXTRA_CONFIG_PATH, configFile.absolutePath)
            }
        )
    }

    fun installRecommendedJre(requiredMajor: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isDownloadingRuntime = true, statusBanner = "Downloading Java $requiredMajor...") }
            val preset = app.runtimePackManager.presetForDevice(requiredMajor)
            val result = app.runtimePackManager.downloadAndInstallJre(preset) { status ->
                _uiState.update { it.copy(statusBanner = status) }
            }
            _uiState.update { state ->
                result.fold(
                    onSuccess = { jre ->
                        state.copy(
                            isDownloadingRuntime = false,
                            installedJres = app.runtimePackManager.listInstalledJres(),
                            readyLibJliPath = jre.libJliPath,
                            statusBanner = "Installed Java ${jre.majorVersion}!"
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isDownloadingRuntime = false,
                            statusBanner = "Java install failed: ${err.message}"
                        )
                    }
                )
            }
        }
    }

    fun importLocalJre(majorVersion: Int, fileName: String, stream: InputStream) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isDownloadingRuntime = true, statusBanner = "Importing Java archive...") }
            val res = app.runtimePackManager.importLocalArchive(majorVersion, fileName, stream)
            _uiState.update { state ->
                res.fold(
                    onSuccess = { jre ->
                        state.copy(
                            isDownloadingRuntime = false,
                            installedJres = app.runtimePackManager.listInstalledJres(),
                            readyLibJliPath = jre.libJliPath,
                            statusBanner = "Imported Java ${jre.majorVersion}"
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            isDownloadingRuntime = false,
                            statusBanner = "Java import failed: ${err.message}"
                        )
                    }
                )
            }
        }
    }

    fun importRendererZip(backend: RendererBackend, stream: InputStream) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = app.rendererPackManager.importRendererZip(backend, stream)
            _uiState.update { state ->
                res.fold(
                    onSuccess = { lib ->
                        state.copy(
                            rendererStatuses = app.rendererPackManager.listRendererStatuses(),
                            isEngineReady = app.rendererPackManager.isEngineReady(),
                            statusBanner = "Imported ${backend.displayName} (${lib.name})"
                        )
                    },
                    onFailure = { err ->
                        state.copy(statusBanner = "Renderer import failed: ${err.message}")
                    }
                )
            }
        }
    }

    fun importLwjglZip(stream: InputStream) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = app.rendererPackManager.importLwjglZip(stream)
            _uiState.update { state ->
                res.fold(
                    onSuccess = { count ->
                        state.copy(
                            lwjglJarCount = count,
                            isEngineReady = app.rendererPackManager.isEngineReady(),
                            statusBanner = "Imported $count LWJGL JAR(s)."
                        )
                    },
                    onFailure = { err ->
                        state.copy(statusBanner = "LWJGL import failed: ${err.message}")
                    }
                )
            }
        }
    }

    fun dismissLaunchPreview() {
        _uiState.update { it.copy(launchPreviewSpec = null) }
    }

    fun addOfflineAccount(username: String) {
        app.accountRepository.addOfflineAccount(username)
        _uiState.update {
            it.copy(
                accounts = app.accountRepository.loadAccounts(),
                statusBanner = "Offline profile '$username' ready."
            )
        }
    }

    fun signInElyBy(login: String, password: String) {
        viewModelScope.launch(Dispatchers.IO) {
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
        }
    }

    fun selectAccount(accountId: String) {
        val updated = app.accountRepository.selectAccount(accountId)
        _uiState.update { it.copy(accounts = updated) }
    }

    fun removeAccount(accountId: String) {
        val updated = app.accountRepository.removeAccount(accountId)
        _uiState.update { it.copy(accounts = updated) }
    }

    fun fetchOnlineSkin(username: String, model: SkinModel = SkinModel.CLASSIC) {
        viewModelScope.launch(Dispatchers.IO) {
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

    fun fetchElyBySkin(username: String) {
        viewModelScope.launch(Dispatchers.IO) {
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
                            statusBanner = "Skin fetch failed: ${err.message}"
                        )
                    }
                )
            }
        }
    }

    fun importLocalSkin(name: String, pngBytes: ByteArray, model: SkinModel) {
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

    fun setActiveSkin(skinId: String) {
        _uiState.update { it.copy(skins = app.skinRepository.setActiveSkin(skinId)) }
    }

    fun deleteSkin(skinId: String) {
        _uiState.update { it.copy(skins = app.skinRepository.deleteSkin(skinId)) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectSearchResourceKind(kind: ResourceKind) {
        _uiState.update { it.copy(searchResourceKind = kind) }
        searchModrinth()
    }

    fun searchModrinth() {
        val state = _uiState.value
        val active = state.activeInstance
        viewModelScope.launch(Dispatchers.IO) {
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
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isInstallingItem = true, statusBanner = "Installing ${project.title}...") }
            val versionsRes = app.modrinthClient.getCompatibleVersions(
                projectIdOrSlug = project.projectId,
                minecraftVersion = instance.minecraftVersion,
                modLoader = instance.modLoader,
                resourceKind = project.resourceKind
            )

            val resultMsg = versionsRes.fold(
                onSuccess = { versions ->
                    val latest = versions.firstOrNull()
                        ?: return@fold "No compatible version for ${instance.minecraftVersion} (${instance.modLoader.displayName})."
                    val artifact = latest.files.firstOrNull { it.primary } ?: latest.files.firstOrNull()
                        ?: return@fold "No downloadable file for ${project.title}."
                    val destDir = app.instanceManager.resourceDir(instance.id, project.resourceKind)
                    app.modrinthClient.downloadArtifact(artifact, destDir).fold(
                        onSuccess = {
                            _uiState.update { it.copy(installedSlugs = it.installedSlugs + project.slug) }
                            "Installed ${project.title}!"
                        },
                        onFailure = { err -> "Download failed: ${err.message}" }
                    )
                },
                onFailure = { err -> "Lookup failed: ${err.message}" }
            )

            val updatedMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD)
            _uiState.update {
                it.copy(
                    isInstallingItem = false,
                    instanceMods = updatedMods,
                    statusBanner = resultMsg
                )
            }
        }
    }

    fun installPotatoBoostPack() {
        val instance = _uiState.value.activeInstance ?: return
        val recommended = PotatoBoostCatalog.forLoaderAndVersion(instance.modLoader, instance.minecraftVersion)
        if (recommended.isEmpty()) {
            _uiState.update { it.copy(statusBanner = "Switch profile loader to Fabric for Potato Boost mods.") }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isInstallingItem = true, statusBanner = "Installing Potato Boost FPS pack...") }
            var installedCount = 0
            val destDir = app.instanceManager.resourceDir(instance.id, ResourceKind.MOD)

            for (mod in recommended) {
                val versions = app.modrinthClient.getCompatibleVersions(
                    projectIdOrSlug = mod.modrinthSlug,
                    minecraftVersion = instance.minecraftVersion,
                    modLoader = instance.modLoader,
                    resourceKind = ResourceKind.MOD
                ).getOrNull().orEmpty()
                val artifact = versions.firstOrNull()?.files?.let { files ->
                    files.firstOrNull { it.primary } ?: files.firstOrNull()
                }
                if (artifact != null && app.modrinthClient.downloadArtifact(artifact, destDir).isSuccess) {
                    installedCount++
                }
            }

            val updatedInstance = instance.copy(
                settings = instance.settings.copy(potatoBoostApplied = true)
            )
            app.instanceManager.saveInstance(updatedInstance)
            PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                app.instanceManager.instanceDir(updatedInstance.id),
                _uiState.value.optimizationPlan?.tier ?: PerformanceTier.POTATO,
                updatedInstance.minecraftVersion
            )

            _uiState.update {
                it.copy(
                    isInstallingItem = false,
                    instances = app.instanceManager.listInstances(),
                    instanceMods = app.instanceManager.listResources(instance.id, ResourceKind.MOD),
                    statusBanner = "Potato Boost installed $installedCount/${recommended.size} FPS mods!"
                )
            }
        }
    }

    fun checkLastGameCrash() {
        viewModelScope.launch(Dispatchers.IO) {
            val crashFile = File(app.filesDir, "last_game_crash.txt")
            val activeDir = _uiState.value.activeInstance?.let { app.instanceManager.instanceDir(it.id) }
            val hsErr = activeDir?.let { File(it, "hs_err.log") }

            val report = buildString {
                if (crashFile.exists()) {
                    appendLine("=== Android Crash ===")
                    appendLine(crashFile.readText().take(2500))
                    crashFile.delete()
                }
                if (hsErr != null && hsErr.exists()) {
                    appendLine("=== JVM hs_err.log ===")
                    appendLine(hsErr.readText().take(2500))
                    hsErr.delete()
                }
            }.trim()

            if (report.isNotEmpty()) {
                _crashReportText.value = report
            }
        }
    }

    fun dismissCrashReport() {
        _crashReportText.value = null
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }
}
