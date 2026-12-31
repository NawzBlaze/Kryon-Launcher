package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.AtomicFileWriter
import java.io.File

/**
 * The single file writer for Kryon's Iris shader-pack option overrides.
 *
 * Iris reads `shaderpacks/<pack>.txt` as a properties file and passes its keys
 * straight to the pack's option set. In particular, the keys are `BLOOM`,
 * `shadowMapResolution`, etc.; `option.BLOOM` and `option.PROFILE=<index>` are
 * not a portable Iris profile-selection format. This writer keeps that format
 * in one place and records which keys it owns so a later launch can refresh its
 * values without deleting unrelated player settings.
 */
internal object ShaderPackOptionsWriter {

    const val MARKER = "# Kryon Mobile Extreme-FPS Shader Profile"
    private const val MANAGED_PREFIX = "# Kryon managed options:"

    /**
     * Merge [overrides] into [target], replacing only keys previously owned by
     * Kryon (plus [removeKeys] for a one-time legacy cleanup). Unknown lines and
     * unrelated player options are retained. The returned value says whether the
     * file changed; writing the same content again is a no-op.
     */
    fun write(
        target: File,
        overrides: Map<String, String>,
        removeKeys: Set<String> = emptySet(),
        knownOptionKeys: Set<String> = emptySet()
    ): Boolean {
        if (overrides.isEmpty()) return false
        val existing = if (target.isFile) {
            runCatching { target.readText() }.getOrNull() ?: return false
        } else {
            ""
        }

        val previouslyManaged = managedKeys(existing)
        // Files written by the old tuner have the marker but no managed-key
        // list. Migrate their declared assignments once; custom player lines
        // and unrelated `option.*` keys are not guessed at.
        val legacy = hasMarker(existing) && previouslyManaged == null
        val legacyKeys = if (legacy) {
            assignmentKeys(existing).filter { key ->
                key == "profile" || key.equals("option.PROFILE", ignoreCase = true) ||
                    (knownOptionKeys.isEmpty() &&
                        (!key.startsWith("option.", ignoreCase = true) ||
                            key.equals("option.PROFILE", ignoreCase = true))) ||
                    key in knownOptionKeys
            }.toSet()
        } else {
            emptySet()
        }
        val remove = previouslyManaged.orEmpty() + legacyKeys + removeKeys + overrides.keys

        val kept = existing.lines().filterNot { line ->
            val trimmed = line.trim()
            trimmed == MARKER || trimmed.startsWith(MANAGED_PREFIX) ||
                assignmentKey(line)?.let { it in remove } == true
        }.toMutableList()
        trimBlankEdges(kept)

        val sorted = overrides.toSortedMap()
        val content = buildList {
            add(MARKER)
            add("$MANAGED_PREFIX ${sorted.keys.joinToString(",")}")
            addAll(kept)
            sorted.forEach { (key, value) -> add("$key=$value") }
        }.joinToString("\n", postfix = "\n")

        if (content == existing) return false
        AtomicFileWriter.writeText(target, content)
        return true
    }

    /**
     * Remove Kryon-owned entries from files in [shaderpacksDir]. New files have
     * an explicit managed-key list; legacy marker-only files use the conservative
     * legacy cleanup above. Player files without Kryon's marker are untouched.
     *
     * @return the number of files changed (including files retained because they
     * still contain player settings).
     */
    fun revert(shaderpacksDir: File): Int {
        val files = shaderpacksDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".txt", ignoreCase = true) }
            .orEmpty()
        var changed = 0
        files.forEach { file ->
            val existing = runCatching { file.readText() }.getOrNull() ?: return@forEach
            if (!hasMarker(existing)) return@forEach
            val managed = managedKeys(existing)
            val remove = managed ?: assignmentKeys(existing).filter { key ->
                !key.startsWith("option.", ignoreCase = true) ||
                    key.equals("option.PROFILE", ignoreCase = true)
            }.toSet()
            val kept = existing.lines().filterNot { line ->
                val trimmed = line.trim()
                trimmed == MARKER || trimmed.startsWith(MANAGED_PREFIX) ||
                    assignmentKey(line)?.let { it in remove } == true
            }.toMutableList()
            trimBlankEdges(kept)

            if (kept.none { it.isNotBlank() }) {
                if (file.delete()) changed++
            } else {
                val content = kept.joinToString("\n", postfix = "\n")
                if (content != existing) {
                    AtomicFileWriter.writeText(file, content)
                    changed++
                }
            }
        }
        return changed
    }

    private fun hasMarker(text: String): Boolean =
        text.lines().any { it.trim() == MARKER }

    /** Null means that this is a legacy marker-only file. */
    private fun managedKeys(text: String): Set<String>? {
        val line = text.lines().firstOrNull { it.trim().startsWith(MANAGED_PREFIX) } ?: return null
        return line.trim().removePrefix(MANAGED_PREFIX).trim()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun assignmentKeys(text: String): Set<String> =
        text.lines().mapNotNull { assignmentKey(it) }.toSet()

    /** Parse the simple properties assignments used by Iris option files. */
    private fun assignmentKey(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("!")) return null
        val separator = trimmed.indexOfFirst { it == '=' || it == ':' || it.isWhitespace() }
        if (separator <= 0) return null
        return trimmed.substring(0, separator).trim().takeIf { it.isNotEmpty() }
    }

    private fun trimBlankEdges(lines: MutableList<String>) {
        while (lines.firstOrNull()?.isBlank() == true) lines.removeAt(0)
        while (lines.lastOrNull()?.isBlank() == true) lines.removeAt(lines.lastIndex)
    }
}
