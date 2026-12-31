package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.AtomicFileWriter
import java.io.File
import java.util.zip.ZipFile

/**
 * Reads a shader pack's own profiles and translates the selected profile into
 * the option overrides Iris actually consumes.
 *
 * Iris does not persist a profile by writing `option.PROFILE=<index>` beside the
 * pack. It reads `<pack>.txt` as properties, applies those values to the pack's
 * declared options, and then matches `profile.*` constraints against the
 * resulting values. Consequently a profile is applied here by writing its
 * option constraints (for example `SHADOWS=true` and `LIGHT_SHAFTS=false`), not
 * by inventing a profile key or an archive-suffix-less duplicate file.
 */
object ShaderPackProfileTuner {

    /** Mid-range GPU: keep shadows but short, drop volumetrics — the pack decides. */
    val MID_END = listOf("vlow", "vlowest", "verylow", "very_low", "low", "medium", "potato")

    /** Phone class where the shadow pass cannot be paid for at all. */
    val LOW_END = listOf("potato", "vlow", "vlowest", "verylow", "very_low", "low")

    data class Choice(val key: String, val index: Int)

    /** Profile keys in declaration order. The index is retained for callers that display it. */
    fun profileKeys(shadersProperties: String): List<String> =
        shadersProperties.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("profile.", ignoreCase = true) && '=' in it }
            .map { line ->
                line.substring("profile.".length, line.indexOf('=')).trim()
            }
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
     * Apply the selected profile's declared option constraints to the canonical
     * Iris file `<pack>.txt`. Returns the profile key, or null when no profile
     * can be represented safely.
     */
    fun apply(instanceDir: File, packFileName: String, preferred: List<String>): String? =
        writeMobileOptions(
            shaderpacksDir = File(instanceDir, "shaderpacks"),
            packFileName = packFileName,
            mobileOverrides = emptyMap(),
            preferred = preferred
        )

    /**
     * Merge mobile overrides and, for the active Iris pack, the selected
     * profile's constraints through the one canonical writer. Compatible
     * profile constraints are applied last; a profile that conflicts with a
     * device shadow cap is skipped in favour of the safe mobile baseline.
     */
    internal fun writeMobileOptions(
        shaderpacksDir: File,
        packFileName: String,
        mobileOverrides: Map<String, String>,
        preferred: List<String>?,
        capOverrides: Map<String, String> = emptyMap()
    ): String? {
        val pack = File(shaderpacksDir, packFileName)
        if (!pack.exists()) return null
        val properties = readShadersProperties(pack)
        val choice = properties?.let { choose(it, preferred.orEmpty()) }
        val options = when {
            pack.isDirectory -> ShaderOptionScanner.scanFolder(pack)
            pack.isFile && pack.name.endsWith(".zip", ignoreCase = true) -> ShaderOptionScanner.scanZip(pack)
            else -> emptyMap()
        }
        val profileOverrides = if (properties != null && choice != null) {
            resolveProfile(properties, choice, options)
        } else {
            emptyMap()
        }
        // A profile consisting only of !program.* has no option value that can
        // be persisted and matched by Iris. Do not claim to have selected it,
        // but still allow independently declared mobile overrides through.
        if (choice != null && profileOverrides.isEmpty() && mobileOverrides.isEmpty()) return null

        val profileConflict = profileOverrides.keys.any { profileKey ->
            capOverrides.keys.any { capKey ->
                optionGroup(profileKey) == optionGroup(capKey) &&
                    !isAtOrBelow(
                        profileOverrides.getValue(profileKey),
                        capOverrides.getValue(capKey)
                    )
            }
        }
        val appliedProfile = if (profileConflict) emptyMap() else profileOverrides
        val merged = linkedMapOf<String, String>()
        merged.putAll(mobileOverrides)
        appliedProfile.forEach { (key, value) ->
            // Do not leave two aliases for one option when the profile wins.
            merged.keys.filter { optionGroup(it) == optionGroup(key) }.forEach { existingKey ->
                merged.remove(existingKey)
            }
            merged[key] = value
        }
        if (merged.isEmpty()) return null

        val target = File(shaderpacksDir, "$packFileName.txt")
        ShaderPackOptionsWriter.write(
            target = target,
            overrides = merged,
            // Remove the old Kryon index key when migrating an existing file;
            // never write a new option.PROFILE key.
            removeKeys = if (choice != null) setOf("option.PROFILE") else emptySet(),
            knownOptionKeys = options.keys
        )
        return if (choice != null && appliedProfile.isEmpty()) null else choice?.key
    }

    /**
     * Option ids whose cost grows with their number, with the (mid, low) ceiling
     * the launcher is willing to leave in place.
     */
    private val COSTLY_OPTION_CEILINGS = mapOf(
        "shadowdistance" to (96 to 64),
        "shadowmapresolution" to (2048 to 1024)
    )

    /**
     * Lower shadow cost in an existing pack options file, one direction only.
     * Both current bare Iris keys and legacy `option.*` lines are understood;
     * the line's existing spelling is retained. No new option or duplicate
     * archive-suffix-less file is created.
     */
    fun capCostlyOptions(instanceDir: File, packFileName: String, lowEnd: Boolean): List<String> {
        val target = File(File(instanceDir, "shaderpacks"), "$packFileName.txt")
        if (!target.isFile) return emptyList()
        val applied = mutableListOf<String>()
        runCatching {
            val original = target.readText()
            val fileClamps = mutableListOf<String>()
            val rewritten = original.lines().map { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) return@map line
                val optionPrefixed = trimmed.startsWith("option.", ignoreCase = true)
                val rawKey = if (optionPrefixed) {
                    trimmed.substring("option.".length).substringBefore('=').substringBefore(':').trim()
                } else {
                    trimmed.substringBefore('=').substringBefore(':').trim()
                }
                val ceiling = COSTLY_OPTION_CEILINGS[normalise(rawKey)] ?: return@map line
                val separator = trimmed.indexOfFirst { it == '=' || it == ':' }
                if (separator <= 0) return@map line
                val current = trimmed.substring(separator + 1).trim().toDoubleOrNull() ?: return@map line
                val wanted = if (lowEnd) ceiling.second else ceiling.first
                if (current <= wanted) return@map line
                fileClamps += "$rawKey: $current -> $wanted"
                if (optionPrefixed) "option.$rawKey=$wanted" else "$rawKey=$wanted"
            }
            if (fileClamps.isNotEmpty()) {
                val content = rewritten.joinToString("\n", postfix = "\n")
                if (content != original) AtomicFileWriter.writeText(target, content)
                applied += fileClamps
            }
        }
        return applied.distinct()
    }

    /** Resolve a profile, including nested profiles, into actual Iris option keys. */
    private fun resolveProfile(
        shadersProperties: String,
        choice: Choice,
        options: Map<String, ShaderOptionScanner.OptionDef>
    ): Map<String, String> {
        val definitions = linkedMapOf<String, List<String>>()
        shadersProperties.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (!line.startsWith("profile.", ignoreCase = true) || '=' !in line) return@forEach
            val name = line.substring("profile.".length, line.indexOf('=')).trim()
            if (name.isNotEmpty()) {
                definitions[name] = line.substringAfter('=').trim()
                    .split(Regex("\\s+"))
                    .filter { it.isNotEmpty() }
            }
        }
        val resolved = linkedMapOf<String, String>()
        val complete = resolveProfileTokens(
            choice.key,
            definitions,
            options,
            resolved,
            visiting = mutableSetOf()
        )
        return if (complete) resolved else emptyMap()
    }

    private fun resolveProfileTokens(
        name: String,
        definitions: Map<String, List<String>>,
        options: Map<String, ShaderOptionScanner.OptionDef>,
        output: MutableMap<String, String>,
        visiting: MutableSet<String>
    ): Boolean {
        if (!visiting.add(name)) return false
        val tokens = definitions[name] ?: return false
        for (rawToken in tokens) {
            val token = rawToken.trim()
            when {
                // Program disables are profile metadata, not option-file keys.
                // Iris derives them when the option constraints match.
                token.startsWith("!program.") -> Unit
                token.startsWith("profile.") -> {
                    if (!resolveProfileTokens(
                            token.removePrefix("profile."),
                            definitions,
                            options,
                            output,
                            visiting
                        )
                    ) return false
                }
                token.startsWith("!") -> {
                    val optionName = token.substring(1)
                    val definition = options[optionName] ?: continue
                    if (definition.isBoolean) output[optionName] = "false"
                }
                '=' in token || ':' in token -> {
                    val separator = token.indexOfFirst { it == '=' || it == ':' }
                    val optionName = token.substring(0, separator).trim()
                    val value = token.substring(separator + 1).trim()
                    val definition = options[optionName] ?: continue
                    if (definition.isBoolean) {
                        if (value == "true" || value == "false") output[optionName] = value
                    } else if (value.isNotEmpty()) {
                        // Iris deliberately permits profile values outside the
                        // GUI's allowed list; the pack itself declares this value.
                        output[optionName] = value
                    }
                }
                else -> {
                    val definition = options[token] ?: continue
                    if (definition.isBoolean) output[token] = "true"
                }
            }
        }
        visiting.remove(name)
        return true
    }

    internal fun readShadersProperties(pack: File): String? {
        if (pack.isDirectory) {
            val inner = File(pack, "shaders/shaders.properties")
            return if (inner.isFile) inner.readText() else null
        }
        if (!pack.isFile || !pack.name.endsWith(".zip", ignoreCase = true)) return null
        return runCatching {
            ZipFile(pack).use { zip ->
                val entry = zip.getEntry("shaders/shaders.properties") ?: return null
                zip.getInputStream(entry).bufferedReader().use { it.readText() }
            }
        }.getOrNull()
    }

    private fun optionGroup(raw: String): String = when (normalise(raw)) {
        "shadowmapresolution", "shadowres", "shadowresolution" -> "shadowmapresolution"
        "shadowdistance", "shadowdist" -> "shadowdistance"
        else -> normalise(raw)
    }

    private fun isAtOrBelow(value: String, ceiling: String): Boolean {
        val numeric = value.toDoubleOrNull() ?: return false
        val numericCeiling = ceiling.toDoubleOrNull() ?: return false
        return numeric <= numericCeiling
    }

    private fun normalise(raw: String): String =
        raw.lowercase().filter { it.isLetterOrDigit() }
}
