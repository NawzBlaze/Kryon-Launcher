package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.AuthType
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.GpuVendor
import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.core.runtime.InstalledJre
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.theme.KryonTheme

/**
 * Compose previews for the five NEXUS screens.
 *
 * These are real `@Preview` composables, so Android Studio renders the actual screens - not a
 * mock-up. This build environment has no emulator and no Android SDK, so the images in
 * `docs/design/nexus/` are PIL renders of the same layout, not captures of these previews. The
 * distinction is spelled out in the PR and in `docs/design/NEXUS.md`.
 *
 * Coverage: all five screens at 360x800 in the default dark theme; Play at 320x640 (the narrowest
 * phone still in use, and the Vivo Y51A class); Play and Controls at 1.5x font scale; Play in the
 * light theme; Play on the POTATO tier (no artwork detail pass).
 */
private fun previewState(
    tier: PerformanceTier = PerformanceTier.BALANCED,
    reducedAnimations: Boolean = false
): KryonUiState {
    val instances = listOf(
        MinecraftInstance(
            id = "survival-1",
            name = "Survival 1.21",
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            loaderVersion = "0.15.11",
            settings = com.kryon.launcher.core.model.InstanceSettings(
                maxMemoryMb = if (tier == PerformanceTier.POTATO) 768 else 2048,
                renderer = if (tier == PerformanceTier.POTATO) RendererBackend.GL4ES else RendererBackend.MOBILE_GLUES,
                resolutionScalePercent = if (tier == PerformanceTier.POTATO) 50 else 100,
                targetFpsCap = if (tier == PerformanceTier.POTATO) 30 else 60
            )
        ),
        MinecraftInstance(
            id = "vanilla-2",
            name = "Vanilla 1.20",
            minecraftVersion = "1.20.4",
            modLoader = ModLoader.VANILLA,
            settings = com.kryon.launcher.core.model.InstanceSettings(maxMemoryMb = 1536)
        ),
        MinecraftInstance(
            id = "old-3",
            name = "Old World",
            minecraftVersion = "1.16.5",
            modLoader = ModLoader.VANILLA,
            settings = com.kryon.launcher.core.model.InstanceSettings(maxMemoryMb = 1024)
        )
    )
    return KryonUiState(
        themePreset = ThemePreset.CATPPUCCIN_MOCHA,
        reducedAnimations = reducedAnimations,
        deviceProfile = DeviceProfile(
            deviceName = "vivo 2015",
            totalRamMb = if (tier == PerformanceTier.POTATO) 2048 else 6144,
            availableRamMb = if (tier == PerformanceTier.POTATO) 900 else 3100,
            cpuCores = if (tier == PerformanceTier.POTATO) 4 else 8,
            primaryAbi = "arm64-v8a",
            androidApiLevel = 30,
            gpuVendor = GpuVendor.ADRENO,
            gpuRendererName = "Adreno 610",
            glesVersion = "3.2",
            glesMajor = 3
        ),
        optimizationPlan = OptimizationPlan(
            tier = tier,
            suggestedMcVersion = "1.21.1",
            recommendedMaxMemoryMb = if (tier == PerformanceTier.POTATO) 768 else 2048,
            recommendedRenderer = RendererBackend.MOBILE_GLUES,
            resolutionScalePercent = if (tier == PerformanceTier.POTATO) 50 else 100,
            targetFpsCap = if (tier == PerformanceTier.POTATO) 30 else 60,
            enableReducedLauncherAnimations = tier == PerformanceTier.POTATO,
            jvmArgs = emptyList(),
            tips = emptyList()
        ),
        installedJres = listOf(
            InstalledJre(
                majorVersion = 21,
                fullVersion = "21.0.4",
                osArch = "aarch64",
                rootDir = java.io.File("/tmp/jre21"),
                libJliPath = "/tmp/jre21/lib/jli/libjli.so"
            ),
            InstalledJre(
                majorVersion = 17,
                fullVersion = "17.0.12",
                osArch = "aarch64",
                rootDir = java.io.File("/tmp/jre17"),
                libJliPath = "/tmp/jre17/lib/jli/libjli.so"
            )
        ),
        isEngineReady = true,
        instances = instances,
        selectedInstanceId = instances.first().id,
        instanceMods = listOf(
            InstalledResource(fileName = "sodium.jar", title = "Sodium", kind = ResourceKind.MOD),
            InstalledResource(fileName = "lithium.jar", title = "Lithium", kind = ResourceKind.MOD),
            InstalledResource(fileName = "iris.jar", title = "Iris Shaders", kind = ResourceKind.MOD, enabled = false)
        ),
        accounts = listOf(
            Account(
                id = "acc-1",
                username = "Steve",
                uuid = "00000000-0000-0000-0000-000000000000",
                authType = AuthType.OFFLINE,
                isSelected = true
            )
        )
    )
}

@Composable
private fun PreviewFrame(content: @Composable () -> Unit) {
    KryonTheme(ThemePreset.CATPPUCCIN_MOCHA) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            content()
        }
    }
}

private val noopString: (String) -> Unit = {}
private val noopInstanceCreate: (String, String, ModLoader) -> Unit = { _, _, _ -> }

// ── Play ────────────────────────────────────────────────────────────────────────────────────────

@Preview(name = "Play 360x800", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun PlayPreview() {
    PreviewFrame {
        PlayStageScreen(
            state = previewState(),
            installProgress = null,
            onSelectInstance = noopString,
            onCreateInstance = noopInstanceCreate,
            onDeleteInstance = noopString,
            onApplyPreset = {},
            onOpenDiscover = {},
            onOpenInstances = {},
            onPlayInstance = {},
            onLaunchGameSurface = { _, _ -> },
            onInstallJre = {},
            onDismissLaunchPreview = {}
        )
    }
}

@Preview(name = "Play 320x640 low-end", widthDp = 320, heightDp = 640, showBackground = true)
@Composable
private fun PlayNarrowLowEndPreview() {
    PreviewFrame {
        PlayStageScreen(
            state = previewState(tier = PerformanceTier.POTATO, reducedAnimations = true),
            installProgress = null,
            onSelectInstance = noopString,
            onCreateInstance = noopInstanceCreate,
            onDeleteInstance = noopString,
            onApplyPreset = {},
            onOpenDiscover = {},
            onOpenInstances = {},
            onPlayInstance = {},
            onLaunchGameSurface = { _, _ -> },
            onInstallJre = {},
            onDismissLaunchPreview = {}
        )
    }
}

@Preview(
    name = "Play 1.5x font scale",
    widthDp = 360,
    heightDp = 900,
    fontScale = 1.5f,
    showBackground = true
)
@Composable
private fun PlayLargeFontPreview() {
    PreviewFrame {
        PlayStageScreen(
            state = previewState(),
            installProgress = null,
            onSelectInstance = noopString,
            onCreateInstance = noopInstanceCreate,
            onDeleteInstance = noopString,
            onApplyPreset = {},
            onOpenDiscover = {},
            onOpenInstances = {},
            onPlayInstance = {},
            onLaunchGameSurface = { _, _ -> },
            onInstallJre = {},
            onDismissLaunchPreview = {}
        )
    }
}

@Preview(name = "Play light theme", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun PlayLightPreview() {
    KryonTheme(ThemePreset.CATPPUCCIN_LATTE) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            PlayStageScreen(
                state = previewState().copy(themePreset = ThemePreset.CATPPUCCIN_LATTE),
                installProgress = null,
                onSelectInstance = noopString,
                onCreateInstance = noopInstanceCreate,
                onDeleteInstance = noopString,
                onApplyPreset = {},
                onOpenDiscover = {},
                onOpenInstances = {},
                onPlayInstance = {},
                onLaunchGameSurface = { _, _ -> },
                onInstallJre = {},
                onDismissLaunchPreview = {}
            )
        }
    }
}

// ── Instances ──────────────────────────────────────────────────────────────────────────────────

@Preview(name = "Instances 360x800", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun InstancesPreview() {
    PreviewFrame {
        InstancesLibraryScreen(
            state = previewState(),
            installProgress = null,
            onSelectInstance = noopString,
            onCreateInstance = noopInstanceCreate,
            onDeleteInstance = noopString,
            onUpdateRenderer = { _, _, _ -> },
            onPlayInstance = {},
            onOpenControls = {}
        )
    }
}

// ── Mods ───────────────────────────────────────────────────────────────────────────────────────

@Preview(name = "Mods 360x800", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun ModsPreview() {
    PreviewFrame {
        ModsScreen(
            state = previewState().copy(
                searchResults = emptyList(),
                isSearchingMods = false
            ),
            onQueryChange = noopString,
            onSelectKind = {},
            onSearch = {},
            onInstallProject = {}
        )
    }
}

// ── Controls ───────────────────────────────────────────────────────────────────────────────────

@Preview(name = "Controls 360x800", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun ControlsPreview() {
    PreviewFrame {
        ControlsScreen(
            state = previewState(),
            onSelectTheme = {},
            onToggleReducedAnimations = {},
            onAddOfflineAccount = noopString,
            onSignInElyBy = { _, _ -> },
            onSelectAccount = noopString,
            onRemoveAccount = noopString,
            onUpdateRenderer = { _, _, _ -> },
            onOpenControlsEditor = {},
            onInstallRecommendedJre = {},
            onImportLocalJreUri = {},
            onImportRendererZipUri = { _, _ -> },
            onImportLwjglZipUri = {}
        )
    }
}

@Preview(
    name = "Controls 1.5x font scale",
    widthDp = 360,
    heightDp = 900,
    fontScale = 1.5f,
    showBackground = true
)
@Composable
private fun ControlsLargeFontPreview() {
    PreviewFrame {
        ControlsScreen(
            state = previewState(),
            onSelectTheme = {},
            onToggleReducedAnimations = {},
            onAddOfflineAccount = noopString,
            onSignInElyBy = { _, _ -> },
            onSelectAccount = noopString,
            onRemoveAccount = noopString,
            onUpdateRenderer = { _, _, _ -> },
            onOpenControlsEditor = {},
            onInstallRecommendedJre = {},
            onImportLocalJreUri = {},
            onImportRendererZipUri = { _, _ -> },
            onImportLwjglZipUri = {}
        )
    }
}

// ── Skins ──────────────────────────────────────────────────────────────────────────────────────

@Preview(name = "Skins 360x800", widthDp = 360, heightDp = 800, showBackground = true)
@Composable
private fun SkinsPreview() {
    PreviewFrame {
        SkinsScreen(
            state = previewState(),
            onFetchOnlineSkin = { _, _ -> },
            onFetchElyBySkin = noopString,
            onImportLocalSkin = { _, _, _ -> },
            onSelectSkin = noopString,
            onDeleteSkin = noopString
        )
    }

    // ── States added with the gap fixes ──────────────────────────────────────────────────────────

    @Preview(
        name = "Instances three covers",
        widthDp = 360,
        heightDp = 800,
        showBackground = true
    )
    @Composable
    private fun InstancesWithDeletableCovers() {
        // With more than one instance every cover accepts a long press, and the accessibility
        // label says so - a screen reader has no long press and would otherwise never learn the
        // gesture exists. With exactly one instance the gesture is withheld, since deleting it
        // would leave the launcher with nothing to launch.
        PreviewFrame {
            InstancesLibraryScreen(
                state = previewState(),
                installProgress = null,
                onSelectInstance = noopString,
                onCreateInstance = noopInstanceCreate,
                onDeleteInstance = noopString,
                onUpdateRenderer = { _, _, _ -> },
                onPlayInstance = {},
                onOpenControls = {}
            )
        }
    }

    @Preview(name = "Play with mods", widthDp = 360, heightDp = 800, showBackground = true)
    @Composable
    private fun PlayWithMods() {
        // The mod rows are toggleable; this is the state where they are visible.
        PreviewFrame {
            PlayStageScreen(
                state = previewState(),
                installProgress = null,
                onSelectInstance = noopString,
                onCreateInstance = noopInstanceCreate,
                onDeleteInstance = noopString,
                onApplyPreset = {},
                onOpenDiscover = {},
                onOpenInstances = {},
                onPlayInstance = {},
                onLaunchGameSurface = { _, _ -> },
                onInstallJre = {},
                onDismissLaunchPreview = {},
                onToggleMod = {}
            )
        }
    }

    @Preview(name = "Skins dark stage", widthDp = 360, heightDp = 800, showBackground = true)
    @Composable
    private fun SkinsStage() {
        PreviewFrame {
            SkinsScreen(
                state = previewState(),
                onFetchOnlineSkin = { _, _ -> },
                onFetchElyBySkin = {},
                onImportLocalSkin = { _, _, _ -> },
                onSelectSkin = noopString,
                onDeleteSkin = noopString
            )
        }
    }
}
