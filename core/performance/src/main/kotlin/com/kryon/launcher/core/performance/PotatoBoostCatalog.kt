package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.ModLoader

data class PotatoBoostMod(
    val modrinthSlug: String,
    val displayName: String,
    val summary: String,
    val supportedLoaders: Set<ModLoader>
)

object PotatoBoostCatalog {
    val recommendedMods: List<PotatoBoostMod> = listOf(
        PotatoBoostMod(
            modrinthSlug = "sodium",
            displayName = "Sodium",
            summary = "Massive rendering FPS boost & lower frame stutter",
            supportedLoaders = setOf(ModLoader.FABRIC, ModLoader.NEOFORGE, ModLoader.QUILT)
        ),
        PotatoBoostMod(
            modrinthSlug = "lithium",
            displayName = "Lithium",
            summary = "Optimizes game physics, tick loop, and AI without changing vanilla behavior",
            supportedLoaders = setOf(ModLoader.FABRIC, ModLoader.NEOFORGE, ModLoader.QUILT)
        ),
        PotatoBoostMod(
            modrinthSlug = "ferrite-core",
            displayName = "FerriteCore",
            summary = "Cuts Minecraft RAM usage dramatically—critical for 2–4 GB potato phones",
            supportedLoaders = setOf(ModLoader.FABRIC, ModLoader.NEOFORGE, ModLoader.FORGE, ModLoader.QUILT)
        ),
        PotatoBoostMod(
            modrinthSlug = "immediatelyfast",
            displayName = "ImmediatelyFast",
            summary = "Speeds up immediate-mode GUI, entities, and HUD rendering",
            supportedLoaders = setOf(ModLoader.FABRIC, ModLoader.NEOFORGE, ModLoader.FORGE)
        ),
        PotatoBoostMod(
            modrinthSlug = "entityculling",
            displayName = "EntityCulling",
            summary = "Skips rendering hidden mobs/tile entities behind walls",
            supportedLoaders = setOf(ModLoader.FABRIC, ModLoader.NEOFORGE, ModLoader.FORGE, ModLoader.QUILT)
        ),
        PotatoBoostMod(
            modrinthSlug = "modernfix",
            displayName = "ModernFix",
            summary = "Reduces memory leaks and speeds up modpack launch times",
            supportedLoaders = setOf(ModLoader.FABRIC, ModLoader.NEOFORGE, ModLoader.FORGE)
        )
    )

    fun forLoader(loader: ModLoader): List<PotatoBoostMod> {
        return recommendedMods.filter { loader in it.supportedLoaders }
    }
}
