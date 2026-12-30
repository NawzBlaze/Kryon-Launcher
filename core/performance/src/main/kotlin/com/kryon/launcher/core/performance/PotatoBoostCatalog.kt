package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader

data class PotatoBoostMod(
    val modrinthSlug: String,
    val displayName: String,
    val summary: String,
    val supportedLoaders: Set<ModLoader>,
    val minMcVersion: String = "1.16",
    val maxMcVersion: String? = null
)

object PotatoBoostCatalog {
    val recommendedMods: List<PotatoBoostMod> = listOf(
        PotatoBoostMod(
            modrinthSlug = "sodium",
            displayName = "Sodium",
            summary = "Rendering FPS optimization & lower frame stutter",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        PotatoBoostMod(
            modrinthSlug = "sodium-extra",
            displayName = "Sodium Extra",
            summary = "Extra particle/animation toggles for Sodium",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        PotatoBoostMod(
            modrinthSlug = "lithium",
            displayName = "Lithium",
            summary = "Optimizes game physics, tick loop, and AI",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        PotatoBoostMod(
            modrinthSlug = "ferrite-core",
            displayName = "FerriteCore",
            summary = "Cuts Minecraft RAM usage on 2-4 GB phones",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        PotatoBoostMod(
            modrinthSlug = "immediatelyfast",
            displayName = "ImmediatelyFast",
            summary = "Speeds up GUI, entities, and HUD rendering",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.18"
        ),
        PotatoBoostMod(
            modrinthSlug = "entityculling",
            displayName = "EntityCulling",
            summary = "Skips rendering occluded mobs and block entities",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        // RenderScale: renders the 3D view into a scaled internal target and
        // blits it to the full surface, so GUI/inventory stay native-sharp.
        // Kryon only writes its config when the profile's internal scaling
        // setting is on; at the mod's own default scale (1.0) it is inert,
        // which is what makes catalog auto-install safe for profiles that
        // never enable the setting. Schema verified upstream
        // (markuslool/SuperRenderScale, config/renderscale.json5).
        PotatoBoostMod(
            modrinthSlug = "renderscale",
            displayName = "Render Scale",
            summary = "Scales the 3D view only; menus and inventory stay sharp (activates via Kryon internal scaling)",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.20.1"
        ),
        // Dynamic FPS removed (field report: "starting stuck at ~17 FPS, only
        // settles later"): its unfocused/background cap (~20 FPS) can misfire
        // under our Compose-over-GLSurfaceView window setup, and a battery
        // saver must never decide the frame rate of an foreground game.
        PotatoBoostMod(
            modrinthSlug = "krypton",
            displayName = "Krypton",
            summary = "Optimizes Minecraft networking stack",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.17"
        ),
        PotatoBoostMod(
            modrinthSlug = "clumps",
            displayName = "Clumps",
            summary = "Merges XP orbs to reduce entity lag",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        PotatoBoostMod(
            modrinthSlug = "starlight",
            displayName = "Starlight",
            summary = "Fast lighting engine for MC 1.17-1.20.4",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.17",
            maxMcVersion = "1.20.4"
        ),
        PotatoBoostMod(
            modrinthSlug = "phosphor",
            displayName = "Phosphor",
            summary = "Lighting engine optimization for MC 1.16.x",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16",
            maxMcVersion = "1.16.5"
        ),
        PotatoBoostMod(
            modrinthSlug = "modernfix",
            displayName = "ModernFix",
            summary = "Reduces memory leaks and speeds up launch times",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.18"
        ),
        // Chunk-load trio (field report: "chunks load very late while walking").
        // c2me parallelises chunk management/worldgen, noisium speeds worldgen,
        // MoreCulling skips rendering you cannot see — all client-side, all
        // version-gated (no matching release = skipped, never a failure).
        PotatoBoostMod(
            modrinthSlug = "c2me",
            displayName = "C2ME (chunk loading)",
            summary = "Parallel chunk loading & worldgen — fixes late chunk pop-in",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        PotatoBoostMod(
            modrinthSlug = "noisium",
            displayName = "Noisium",
            summary = "Faster world generation while exploring",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.18"
        ),
        PotatoBoostMod(
            modrinthSlug = "moreculling",
            displayName = "MoreCulling",
            summary = "Skips hidden blocks/entities you cannot see",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.17"
        ),
        // Block entities (chests, furnaces, signs) re-render every frame in
        // vanilla; in a base or village they are a measurable slice of an entry
        // GPU's frame. EBE caches their rendering — identical visuals when the
        // block is closed/still, a fraction of the draw cost. Version-gated by
        // the installer like the rest of the catalog (no matching release =
        // skipped, never a failure).
        PotatoBoostMod(
            modrinthSlug = "enhanced-block-entities",
            displayName = "Enhanced Block Entities",
            summary = "Caches chest/furnace rendering instead of redrawing every frame",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        ),
        // MemoryLeakFix (MLFIX): vanilla leaks display-list/GUI/font objects on
        // every world load, inventory open and chunk unload. On a 1-1.5 GB heap
        // that growth is what turns minute 20 into a GC storm that reads as
        // "FPS fell off a cliff". Every field phone pack ships it; Kryon's
        // catalog was the hole. No dependencies, version-gated like the rest.
        PotatoBoostMod(
            modrinthSlug = "memoryleakfix",
            displayName = "MemoryLeakFix",
            summary = "Fixes Minecraft's memory leaks so the heap stops growing while you play",
            supportedLoaders = setOf(ModLoader.FABRIC),
            minMcVersion = "1.16"
        )
    )

    fun forLoaderAndVersion(loader: ModLoader, minecraftVersion: String = "1.21.1"): List<PotatoBoostMod> {
        val target = MinecraftVersion.parseOrNull(minecraftVersion) ?: return emptyList()
        if (!target.isSupported) return emptyList()
        return recommendedMods.filter { mod ->
            if (loader !in mod.supportedLoaders) return@filter false
            val min = MinecraftVersion.parseOrNull(mod.minMcVersion) ?: return@filter false
            val max = mod.maxMcVersion?.let { MinecraftVersion.parseOrNull(it) }
            target >= min && (max == null || target <= max)
        }
    }

    fun forLoader(loader: ModLoader): List<PotatoBoostMod> = forLoaderAndVersion(loader)

    /**
     * Is a jar for [slug] already sitting in [fileNames] (a mods-directory
     * listing)? The boost self-heal used to check only for Sodium, so every
     * mod added to this catalog after a profile's first boost (Enhanced Block
     * Entities in 1.3.18, MemoryLeakFix after it) silently never reached
     * existing profiles. Matching is by jar-name fragment because Modrinth
     * file names are not the slug: `ferritecore-7.0.1-fabric.jar`,
     * `enhancedblockentities-fabric-…jar`. A `.disabled` jar still counts as
     * present — disabling a boost mod is a choice the self-heal respects.
     * Pure and file-system free so the matching rules are unit-testable.
     */
    fun isPresentAsFile(slug: String, fileNames: Collection<String>): Boolean =
        isPresentInNames(slug, fileNames.map { it.lowercase() })

    private fun isPresentInNames(slug: String, names: List<String>): Boolean = when (slug) {
        // `sodium-extra-….jar` must not satisfy plain Sodium (and vice versa).
        "sodium" -> names.any {
            "sodium" in it && "sodiumextra" !in it && "sodium-extra" !in it
        }
        "sodium-extra" -> names.any { "sodiumextra" in it || "sodium-extra" in it }
        "ferrite-core" -> names.any { "ferrite" in it }
        "enhanced-block-entities" ->
            names.any { "enhancedblockentities" in it || "enhanced-block-entities" in it }
        "memoryleakfix" ->
            names.any { "memoryleakfix" in it || "memory-leak-fix" in it }
        "renderscale" -> names.any { "renderscale" in it }
        else -> names.any { slug in it }
    }
}
