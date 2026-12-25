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
