package com.kryon.launcher.core.performance

import java.io.File
import java.util.zip.ZipFile

/**
 * Discovers the user options a shaderpack actually declares — the same
 * discovery Iris itself performs.
 *
 * Iris does NOT read option definitions from `shaders.properties` (that file
 * only carries `profile.*`, `screen` and `uniform` directives). Options are
 * `#define` macros inside the shader sources:
 *
 * ```
 * #define shadowMapResolution 1024 // [256 512 1024 2048] Shadow map size
 * // #define BLOOM               // comment: default off
 * #define BLOOM                   // comment: default on
 * ```
 *
 * Writing a `.txt` override for a key the pack never defines is ignored at
 * best; writing a value outside the declared `[allowed]` set is rejected by
 * Iris (and the whole pack fails with "Iris encountered an issue trying to
 * load the shader" on strict versions). The previous tuner wrote ~35 guessed
 * keys into every pack — BSL happened to tolerate them, most other packs did
 * not. This scanner is the fix: only keys the pack declares, only values
 * from the pack's own allowed set.
 */
object ShaderOptionScanner {

    data class OptionDef(
        val name: String,
        /** Default value as written in the shader (null for boolean defines). */
        val defaultValue: String?,
        /** Values from the `// [...]` list; empty when the pack declares none. */
        val allowedValues: List<String>,
        val isBoolean: Boolean,
        /** For booleans: true when the define is uncommented (default on). */
        val defaultOn: Boolean
    )

    private val SHADER_EXTENSIONS = setOf("vsh", "fsh", "gsh", "comp", "glsl")

    /** Scan every shader source under [packDir] (extracted pack folder). */
    fun scanFolder(packDir: File): Map<String, OptionDef> {
        val out = linkedMapOf<String, OptionDef>()
        if (!packDir.isDirectory) return out
        packDir.walkTopDown().filter { it.isFile && it.extension.lowercase() in SHADER_EXTENSIONS }.forEach { file ->
            runCatching { file.readLines() }.getOrDefault(emptyList()).forEach { line ->
                parseDefineLine(line)?.let { out.putIfAbsent(it.name, it) }
            }
        }
        return out
    }

    /** Scan every shader source inside [packZip]. */
    fun scanZip(packZip: File): Map<String, OptionDef> {
        val out = linkedMapOf<String, OptionDef>()
        if (!packZip.isFile) return out
        runCatching {
            ZipFile(packZip).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val ext = entry.name.substringAfterLast('.', "").lowercase()
                    if (ext !in SHADER_EXTENSIONS) continue
                    runCatching {
                        zip.getInputStream(entry).bufferedReader().useLines { lines ->
                            lines.forEach { line -> parseDefineLine(line)?.let { out.putIfAbsent(it.name, it) } }
                        }
                    }
                }
            }
        }
        return out
    }

    /** Profile names declared in `shaders.properties` (`profile.<name> = ...`). */
    fun profilesInFolder(packDir: File): Set<String> {
        val file = File(packDir, "shaders/shaders.properties")
        if (!file.isFile) return emptySet()
        return runCatching { parseProfiles(file.readText()) }.getOrDefault(emptySet())
    }

    fun profilesInZip(packZip: File): Set<String> {
        if (!packZip.isFile) return emptySet()
        return runCatching {
            ZipFile(packZip).use { zip ->
                val entry = zip.getEntry("shaders/shaders.properties") ?: return emptySet()
                parseProfiles(zip.getInputStream(entry).bufferedReader().readText())
            }
        }.getOrDefault(emptySet())
    }

    fun parseProfiles(propertiesText: String): Set<String> {
        val names = linkedSetOf<String>()
        propertiesText.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("profile.", ignoreCase = true) && '=' in line) {
                val name = line.substringAfter("profile.", "").substringBefore('=').trim()
                if (name.isNotEmpty()) names += name
            }
        }
        return names
    }

    /**
     * Parse one `#define` option line, commented or not. Returns null for
     * lines that are not option declarations (ordinary defines without a
     * value/comment are still booleans — Iris treats any `#define NAME`
     * checked by #ifdef as an option — but only when the line looks like an
     * option: a bare name, no `(` function-like macro).
     */
    fun parseDefineLine(rawLine: String): OptionDef? {
        var line = rawLine.trim()
        val commented = line.startsWith("//")
        if (commented) line = line.removePrefix("//").trim()
        if (!line.startsWith("#define")) return null
        val rest = line.removePrefix("#define").trim()
        if (rest.isEmpty() || rest.startsWith("(")) return null
        val name = rest.substringBefore(' ').substringBefore('\t')
        // Function-like macros (#define MAX(x) ...) are not options.
        if ('(' in name) return null
        if (name.isEmpty() || !name.first().isLetter() && name.first() != '_') return null
        // Value token: the first whitespace-separated token after the name,
        // but a leading "//" means there is no value (boolean).
        val afterName = rest.substringAfter(name).trimStart()
        val valueToken = if (afterName.startsWith("//") || afterName.isEmpty()) null else afterName.substringBefore(' ').substringBefore('\t')
        val comment = afterName.substringAfter("//", "").trim()
        val allowed = parseAllowedValues(comment)
        return if (valueToken == null) {
            OptionDef(name = name, defaultValue = null, allowedValues = allowed, isBoolean = true, defaultOn = !commented)
        } else {
            OptionDef(name = name, defaultValue = valueToken, allowedValues = allowed, isBoolean = false, defaultOn = true)
        }
    }

    private fun parseAllowedValues(comment: String): List<String> {
        if (!comment.startsWith("[")) return emptyList()
        val close = comment.indexOf(']')
        if (close <= 1) return emptyList()
        return comment.substring(1, close).split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    /**
     * The most conservative valid value for a heavy feature: booleans off,
     * numeric options at their smallest declared value, string options
     * preferring OFF/LOW/FAST/MIN. Null when the pack declares no allowed
     * set for the option — then we must not guess a value at all.
     */
    fun cheapestValue(def: OptionDef): String? {
        if (def.isBoolean) return "false"
        if (def.allowedValues.isEmpty()) return null
        val preferred = listOf("OFF", "LOW", "FAST", "MIN", "MINIMAL", "0", "false")
        preferred.firstOrNull { it in def.allowedValues }?.let { return it }
        val numeric = def.allowedValues.filter { it.toDoubleOrNull() != null }
        if (numeric.isNotEmpty()) return numeric.minByOrNull { it.toDouble() }
        return def.allowedValues.firstOrNull()
    }
}
