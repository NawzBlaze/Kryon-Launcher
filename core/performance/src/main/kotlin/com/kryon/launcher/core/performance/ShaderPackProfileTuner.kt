package com.kryon.launcher.core.performance

import java.io.File
import java.util.zip.ZipFile

/**
 * Picks the shader pack's OWN lowest profile instead of trying to out-think the
 * pack from the launcher.
 *
 * Research (2026-12) says the same thing everywhere: under a shader pack, the
 * pack's quality **profile** is worth more than any single option, and the
 * "Potato"/"Very Low" profiles are 1.5-1.75x faster than High mostly because
 * they drop the shadow pass and volumetrics — the colour grading, water and
 * lighting that make the pack look good stay. Fiddling with Minecraft's video
 * settings cannot buy that.
 *
 * A pack declares its profiles in `shaders/shaders.properties` as
 * `profile.<NAME>=<defines>`. Their order is the index Iris stores in the
 * pack's options file (`shaderpacks/<pack>.txt`, `option.PROFILE=<index>`), so
 * the launcher can select a profile without guessing.
 */
object ShaderPackProfileTuner {

    /** Mid-range GPU: keep shadows but short, drop volumetrics — the pack decides. */
    val MID_END = listOf("vlow", "vlowest", "verylow", "very_low", "low", "medium", "potato")

    /** Phone class where the shadow pass cannot be paid for at all. */
    val LOW_END = listOf("potato", "vlow", "vlowest", "verylow", "very_low", "low")

    data class Choice(val key: String, val index: Int)

    /** Profile keys in declaration order — the index Iris writes. */
    fun profileKeys(shadersProperties: String): List<String> =
        shadersProperties.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("profile.") }
            .map { line -> line.removePrefix("profile.").substringBefore('=').trim() }
            .filter { it.isNotEmpty() }
            .toList()

    fun choose(shadersProperties: String, preferred: List<String>): Choice? {
        val keys = profileKeys(shadersProperties)
        if (keys.isEmpty()) return null
        preferred.forEach { want ->
            val index = keys.indexOfFirst { normalise(it) == normalise(want) }
            if (index >= 0) return Choice(keys[index], index)
        }
        return null
    }

    /**
     * Reads the active pack (zip or folder) and writes the chosen profile into
     * its options file. Returns the profile key that was applied, or null when
     * the pack exposes no profiles (nothing is written in that case).
     */
    fun apply(instanceDir: File, packFileName: String, preferred: List<String>): String? {
        val pack = File(File(instanceDir, "shaderpacks"), packFileName)
        if (!pack.exists()) return null
        val properties = runCatching { readShadersProperties(pack) }.getOrNull() ?: return null
        val choice = choose(properties, preferred) ?: return null
        val key = profileOptionKey(properties) ?: "PROFILE"
        // Iris reads <pack>.txt next to the pack; older builds dropped the
        // archive suffix, so write both and let the loader pick.
        val names = buildSet {
            add("$packFileName.txt")
            add(packFileName.removeSuffix(".zip").removeSuffix(".ZIP") + ".txt")
        }
        names.forEach { name ->
            val target = File(File(instanceDir, "shaderpacks"), name)
            runCatching {
                val kept = if (target.isFile) {
                    target.readLines().filterNot {
                        it.trim().startsWith("option.${key}=", ignoreCase = true)
                    }
                } else {
                    emptyList()
                }
                target.writeText(
                    (kept + "option.$key=${choice.index}").joinToString("\n") + "\n"
                )
            }
        }
        return choice.key
    }

    /**
     * Option ids whose cost grows with their number, with the (mid, low) ceiling
     * the launcher is willing to leave in place. Both are OptiFine/Iris standard
     * shader options with the same meaning in every pack, so clamping them never
     * changes what a pack looks like — only how much shadow pass it pays for.
     */
    private val COSTLY_OPTION_CEILINGS = mapOf(
        "shadowdistance" to (96 to 64),
        "shadowmapresolution" to (2048 to 1024)
    )

    /**
     * Lowers shadow cost in the pack's already-written options.
     *
     * Deliberately one-directional: an option is only rewritten when the pack's
     * options file already holds a number above the ceiling, so a pack that
     * defaults to 32-block shadows keeps them — the launcher never raises a
     * value and never invents an option the pack does not already use.
     *
     * @return human-readable "key: old -> new" strings for each clamp applied.
     */
    fun capCostlyOptions(instanceDir: File, packFileName: String, lowEnd: Boolean): List<String> {
        val pack = File(File(instanceDir, "shaderpacks"), packFileName)
        if (!pack.exists()) return emptyList()
        val names = buildSet {
            add("$packFileName.txt")
            add(packFileName.removeSuffix(".zip").removeSuffix(".ZIP") + ".txt")
        }
        val applied = mutableListOf<String>()
        names.forEach { name ->
            val target = File(File(instanceDir, "shaderpacks"), name)
            if (!target.isFile) return@forEach
            runCatching {
                val fileClamps = mutableListOf<String>()
                val rewritten = target.readLines().map { line ->
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("option.", ignoreCase = true)) return@map line
                    val key = trimmed.removePrefix("option.").substringBefore('=').trim()
                    val ceiling = COSTLY_OPTION_CEILINGS[normalise(key)] ?: return@map line
                    val wanted = if (lowEnd) ceiling.second else ceiling.first
                    val current = trimmed.substringAfter('=').trim().toIntOrNull() ?: return@map line
                    if (current <= wanted) return@map line
                    fileClamps += "$key: $current -> $wanted"
                    "option.$key=$wanted"
                }
                if (fileClamps.isNotEmpty()) {
                    target.writeText(rewritten.joinToString("\n") + "\n")
                    applied += fileClamps
                }
            }
        }
        return applied.distinct()
    }

    private fun readShadersProperties(pack: File): String? {
        if (pack.isDirectory) {
            val inner = File(pack, "shaders/shaders.properties")
            return if (inner.isFile) inner.readText() else null
        }
        return runCatching {
            ZipFile(pack).use { zip ->
                val entry = zip.getEntry("shaders/shaders.properties") ?: return null
                zip.getInputStream(entry).bufferedReader().use { it.readText() }
            }
        }.getOrNull()
    }

    /** The option id a pack uses for its profile ("PROFILE", "profile", …). */
    private fun profileOptionKey(shadersProperties: String): String? =
        shadersProperties.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("screen.PROFILE") || it.startsWith("screen.profile") }
            ?.let { "PROFILE" }
            ?: "PROFILE"

    private fun normalise(raw: String): String =
        raw.lowercase().filter { it.isLetterOrDigit() }
}
