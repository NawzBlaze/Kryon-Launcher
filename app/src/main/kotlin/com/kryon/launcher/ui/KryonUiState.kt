package com.kryon.launcher.ui

import com.kryon.launcher.core.installer.PreparedGameFiles
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ModVersion
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.core.model.SkinProfile
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.core.runtime.InstalledJre
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.core.runtime.RendererPackStatus

/** Immutable snapshot of everything the Compose UI renders, observed as a StateFlow. */
data class KryonUiState(
    val themePreset: ThemePreset = ThemePreset.CATPPUCCIN_MOCHA,
    val reducedAnimations: Boolean = false,
    val deviceProfile: DeviceProfile? = null,
    val optimizationPlan: OptimizationPlan? = null,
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

    companion object {
        val DEFAULT_MC_VERSIONS = listOf("26.3", "26.1", "1.21.4", "1.21.1", "1.20.4", "1.20.1", "1.19.4", "1.18.2", "1.16.5")
    }
}
