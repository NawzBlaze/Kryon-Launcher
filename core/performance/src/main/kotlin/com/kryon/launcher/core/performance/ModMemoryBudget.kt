package com.kryon.launcher.core.performance

/**
 * Heap for a modded profile — a vanilla heap budget is not a modded one.
 *
 * A content mod (Cobblemon and friends ship hundreds of megabytes of models, textures and
 * data) allocates past a vanilla ceiling during world generation: the title screen fits, the
 * world does not, and the JVM aborts with `OutOfMemoryError`. The tier presets size the heap
 * for vanilla, which is correct — every megabyte a device cannot back is a low-memory-killer
 * risk. So this raises the plan heap only when mods are present, and only up to a ceiling the
 * device can back:
 *
 * - each mod is charged a small fixed amount (they are mostly classes and JSON),
 * - heavy content mods are charged more, recognised by a curated name list,
 * - the result never exceeds the device ceiling the caller passes in.
 *
 * The numbers are deliberately conservative estimates, not measurements — nothing
 * here has been profiled on a phone — and they are only ever used to move a heap
 * that is currently too small *up* toward the ceiling, never to shrink one.
 */
object ModMemoryBudget {

    /** Below this many mods, the vanilla heap is fine. */
    const val MOD_COUNT_THRESHOLD = 5

    /**
     * Floor for any modded profile, whatever the arithmetic says.
     *
     * A vanilla-tuned heap on a potato-tier phone is 768 MB. That boots the title
     * screen and then dies in world generation the moment a content mod is present:
     * the game's own chunk caches, model bakery and the mod's registries all scale
     * with the world, not with the jar count. 1.5 GB is the smallest heap that
     * reliably survives a modded world load on the devices this launcher targets;
     * the device ceiling still overrides it.
     */
    const val MIN_MODDED_MB = 1536

    /** Charged per installed mod: classes, mixins, registries and their JSON. */
    const val PER_MOD_MB = 8

    /**
     * Additional charge for content mods whose save data and world-gen registries are
     * far larger than their jar. Recognised by name because a jar's size on disk is
     * not the allocation it causes at world load.
     */
    const val HEAVY_MOD_MB = 192

    /** Names (lowercase substrings) of mods known to be heavy at world load. */
    private val HEAVY_MOD_TOKENS = listOf(
        "cobblemon",
        "create",
        "terralith",
        "biomesoplenty",
        "oh-the-biomes",
        "twilight",
        "aether",
        "immersiveengineering",
        "mekanism",
        "gregtech",
        "betterend",
        "betternether",
        "dungeons-and-taverns",
        "yung's",
        "distanthorizons"
    )

    /**
     * Heap this many mods need, before the device ceiling is applied.
     *
     * @param modFileNames installed jars (file names are enough — that is what the
     *   launcher has without opening every jar).
     */
    fun requiredHeapMb(modFileNames: List<String>): Int {
        // Disabled jars (.jar.disabled) never load, so they never allocate.
        // Callers pass every file in mods/; counting disabled content mods
        // here would hand heap to mods the player turned off — on a 2 GB
        // phone that phantom heap is the difference between a stable FPS
        // and an LMK kill.
        val active = modFileNames.filterNot {
            it.lowercase().endsWith(".disabled")
        }
        if (active.size < MOD_COUNT_THRESHOLD) return 0
        val heavy = active.count { name ->
            val lower = name.lowercase()
            HEAVY_MOD_TOKENS.any { it in lower }
        }
        // The per-mod arithmetic only matters for very large packs; the floor is what
        // actually protects an ordinary modded profile.
        return maxOf(MIN_MODDED_MB, active.size * PER_MOD_MB + heavy * HEAVY_MOD_MB)
    }

    /**
     * The heap to actually launch with.
     *
     * @param planHeapMb what the performance tier asked for.
     * @param modFileNames installed jars.
     * @param deviceCeilingMb the most this phone can back (see
     *   [PotatoOptimizer.safeDeviceHeapCeilingMb]).
     * @return never below [planHeapMb], never above [deviceCeilingMb]. When the mods
     *   want more than the device can back, the ceiling wins — a heap Android cannot
     *   back is a process kill, which is worse than a smaller heap.
     */
    fun heapFor(
        planHeapMb: Int,
        modFileNames: List<String>,
        deviceCeilingMb: Int
    ): Int {
        val wanted = requiredHeapMb(modFileNames)
        if (wanted <= planHeapMb) return planHeapMb
        return minOf(wanted, deviceCeilingMb).coerceAtLeast(planHeapMb)
    }

    /**
     * True when the device cannot back what the mods want — the caller should say so
     * rather than launch into an allocation it cannot satisfy.
     */
    fun exceedsDevice(planCeilingMb: Int, modFileNames: List<String>): Boolean =
        requiredHeapMb(modFileNames) > planCeilingMb
}
