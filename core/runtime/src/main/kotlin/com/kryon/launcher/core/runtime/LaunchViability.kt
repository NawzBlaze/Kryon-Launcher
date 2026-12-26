package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.MinecraftVersion

/**
 * A memory reality check, run before the launcher hands the phone a job it cannot do.
 *
 * Field report (v1.0.18): a 2.8 GB, 32-bit phone launched Minecraft 26.4.1 on
 * `-Xms495M -Xmx495M`. The JVM exited with code 1 straight after `JLI_Launch` —
 * no Java exception, no crash file of its own, just "Minecraft JVM Exit (1)" —
 * because 26.x needs roughly 1.4 GB of heap to reach its title screen and the
 * process was allowed 495 MB. The launcher knew all three numbers (version, heap,
 * free RAM) and launched anyway, so the player got an opaque native death instead
 * of the one sentence that explains it.
 *
 * This object produces that sentence, and the numbers behind it, without needing
 * a device: it is pure Kotlin and unit-tested.
 */
object LaunchViability {

    /**
     * A launch is refused when the achievable heap is below this fraction of what
     * the version needs. 0.65 is deliberately forgiving: phones routinely have a
     * few hundred MB more free a second later (a background app dying), and a
     * launcher that blocks a launch the device could just barely survive is worse
     * than one that warns.
     */
    const val BLOCK_RATIO = 0.65

    /**
     * Versions worth suggesting as a lighter alternative, newest first.
     *
     * 1.12.2 and older are deliberately absent: they need LWJGL 2 ARM natives the
     * Kryon engine pack does not ship, so suggesting one would trade an honest
     * "not enough memory" for a guaranteed "unsupported version".
     */
    private val LIGHTER_CANDIDATES = listOf(
        "1.21.4", "1.21.1", "1.20.4", "1.19.4", "1.18.2", "1.16.5"
    )

    data class Verdict(
        /** True when the launcher should refuse to start the game at all. */
        val blocked: Boolean,
        /** Heap the game would actually get, after the 32-bit ceiling and free-RAM clamp. */
        val effectiveHeapMb: Int,
        /** Heap the Minecraft version needs to reach its title screen. */
        val requiredHeapMb: Int,
        /** One plain sentence for the banner and the crash-free failure dialog. */
        val message: String,
        /** Newest version this device can realistically run, or null. */
        val lighterVersion: String?
    ) {
        /** True when it will run, but with less headroom than the version wants. */
        val tight: Boolean get() = !blocked && effectiveHeapMb < requiredHeapMb
    }

    fun evaluate(
        minecraftVersion: String,
        plannedHeapMb: Int,
        is64Bit: Boolean,
        availableRamMb: Int,
        totalRamMb: Int
    ): Verdict {
        val required = MinecraftVersion.parseOrNull(minecraftVersion)?.recommendedHeapFloorMb
            ?: MinecraftVersion.parse("1.21.4").recommendedHeapFloorMb

        // Same arithmetic the launch path uses: a 32-bit process cannot address more
        // than ~700 MB of heap here, and the live budget keeps room for the OS, the
        // surfaces and the renderer's own native memory.
        val abiCeiling = if (is64Bit) 4096 else 700
        val liveBudget = ((availableRamMb * 0.80f).toInt() - 192).coerceAtLeast(384)
        val effective = minOf(plannedHeapMb, abiCeiling, liveBudget).coerceAtLeast(384)

        val ratio = effective.toFloat() / required.toFloat()
        val blocked = ratio < BLOCK_RATIO
        val lighter = if (blocked) lightestThatFits(effective) else null

        if (!blocked) {
            return Verdict(
                blocked = false,
                effectiveHeapMb = effective,
                requiredHeapMb = required,
                message = if (effective < required) {
                    "Minecraft $minecraftVersion prefers about $required MB of memory; " +
                        "this launch gets $effective MB. It will start, but keep other apps closed."
                } else {
                    "Memory check passed: $effective MB available for Minecraft $minecraftVersion."
                },
                lighterVersion = null
            )
        }

        val why = buildString {
            append("Minecraft $minecraftVersion needs about $required MB of memory for the game ")
            append("itself, but this launch can only be given $effective MB ")
            append("($totalRamMb MB total, $availableRamMb MB free")
            if (!is64Bit) append("; this phone runs 32-bit apps, which cannot address more than 700 MB")
            append("). The game exits before its title screen.")
            if (lighter != null) {
                append(" Start $lighter instead, or close other apps and press Play again.")
            } else {
                append(" Close other apps and press Play again.")
            }
        }
        return Verdict(
            blocked = true,
            effectiveHeapMb = effective,
            requiredHeapMb = required,
            message = why,
            lighterVersion = lighter
        )
    }

    /**
     * Newest candidate whose memory requirement fits comfortably in [heapMb].
     * Null when even the oldest supported version does not fit.
     */
    fun lightestThatFits(heapMb: Int): String? = LIGHTER_CANDIDATES.firstOrNull { candidate ->
        val floor = MinecraftVersion.parseOrNull(candidate)?.recommendedHeapFloorMb ?: return@firstOrNull false
        floor <= heapMb
    }
}
