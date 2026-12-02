package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.ModLoader

data class PotatoBoostMod(
    val modrinthSlug: String,
    val displayName: String,
    val summary: String,
    val supportedLoaders: Set<ModLoader>,
    val minMinorVersion: Int = 16,
    val maxMinorVersion: Int = 99
)

object PotatoBoostCatalog {
    val recommendedMods: List<PotatoBoostMod> = listOf(
        PotatoBoostMod(
            modrinthSlug = "sodium",
            displayName = "Sodium",
            summary = "Massive rendering FPS boost & lower frame stutter",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "sodium-extra",
            displayName = "Sodium Extra",
            summary = "Disables laggy animations & extra particles",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "lithium",
            displayName = "Lithium",
            summary = "Optimizes game physics, tick loop, and AI",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "ferrite-core",
            displayName = "FerriteCore",
            summary = "Cuts Minecraft RAM usage dramatically on 2–4 GB phones",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "immediatelyfast",
            displayName = "ImmediatelyFast",
            summary = "Speeds up GUI, entities, and HUD rendering",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 18
        ),
        PotatoBoostMod(
            modrinthSlug = "entityculling",
            displayName = "EntityCulling",
            summary = "Skips rendering hidden mobs/tile entities behind walls",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "dynamic-fps",
            displayName = "Dynamic FPS",
            summary = "Drops background FPS to save battery & heat",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "krypton",
            displayName = "Krypton",
            summary = "Optimizes Minecraft networking stack",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 17
        ),
        PotatoBoostMod(
            modrinthSlug = "clumps",
            displayName = "Clumps",
            summary = "Merges XP orbs to stop entity lag spikes",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "starlight",
            displayName = "Starlight",
            summary = "Fast lighting engine for MC 1.17–1.20.4",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 17,
            maxMinorVersion = 20
        ),
        PotatoBoostMod(
            modrinthSlug = "phosphor",
            displayName = "Phosphor",
            summary = "Lighting engine optimization for MC 1.16.x",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 16,
            maxMinorVersion = 16
        ),
        PotatoBoostMod(
            modrinthSlug = "modernfix",
            displayName = "ModernFix",
            summary = "Reduces memory leaks and speeds up launch times",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMinorVersion = 18
        )
    )

    fun forLoaderAndVersion(loader: ModLoader, minecraftVersion: String = "1.21.1"): List<PotatoBoostMod> {
        val minor = minecraftVersion.split(".").getOrNull(1)?.toIntOrNull() ?: 21
        return recommendedMods.filter { mod ->
            loader in mod.supportedLoaders && minor in mod.minMinorVersion..mod.maxMinorVersion
        }
    }

    fun forLoader(loader: ModLoader): List<PotatoBoostMod> = forLoaderAndVersion(loader)
}
