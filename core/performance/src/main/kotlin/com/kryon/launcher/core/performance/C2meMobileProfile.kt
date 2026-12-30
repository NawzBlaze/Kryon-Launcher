package com.kryon.launcher.core.performance

import java.io.File

/**
 * Mobile cap for C2ME's global executor (Fabric, `config/c2me.toml`).
 *
 * Schema verified against upstream source on 2026-12-30
 * (RelativityMC/C2ME-fabric, `c2me-base` ModuleEntryPoint + ConfigSystem):
 * one NightConfig TOML file, root key `globalExecutorParallelism`
 * ("Configures the parallelism of global executor"), plus a root
 * `version` key the mod itself checks (mismatch = config reset).
 *
 * Why Kryon writes it at all, given upstream already scales the default:
 * the stock default is an *expression* — roughly
 * `min(cpus/1.3 - 1 (client), (heapGb - 1.0)/0.6)` — so on 2-3 GB phones
 * it already lands at 1-2 workers, but on a 4-6 GB entry phone with a
 * 3-4.5 GB heap it evaluates to 3-5 workers on a chip with only TWO big
 * cores. Those workers then compete with the render thread and the
 * integrated-server tick for the same two cores. Kryon's cap (2) is
 * therefore applied only where the stock default can overshoot:
 * entry-level SoCs with >= 4 GB RAM (the caller owns that gate). On
 * smaller phones Kryon writes nothing — forcing 2 there could *raise*
 * the worker count above upstream's own 1, the opposite of the intent.
 *
 * Merge-only, deliberately: a seeded file would need the install's
 * exact `version` value or C2ME resets the whole config on first load.
 * If the file does not exist yet, the mod writes its defaults on first
 * run and Kryon merges into them from the next launch on. The write
 * touches only the root section (before the first `[table]` header),
 * where TOML requires root keys to live; everything else — comments,
 * tables, the player's own keys — survives byte-identical.
 */
object C2meMobileProfile {

    /** Root TOML key, verified upstream (see class doc). */
    const val KEY = "globalExecutorParallelism"

    /**
     * Whether an enabled C2ME jar sits in the instance's `mods/`
     * directory. The catalog installs C2ME as `c2me-fabric-….jar`;
     * a `.jar.disabled` file does not count.
     */
    fun isEnabledIn(instanceDir: File): Boolean {
        val mods = File(instanceDir, "mods")
        if (!mods.isDirectory) return false
        return mods.listFiles()?.any {
            it.isFile && it.name.endsWith(".jar", ignoreCase = true) &&
                it.name.contains("c2me", ignoreCase = true)
        } ?: false
    }

    /**
     * Rewrite the TOML text with Kryon's worker cap.
     *
     * @return the new file text, or null when nothing needs to change
     *   (already at the wanted value, or no safe root section to write).
     */
    fun merge(existing: String, workerThreads: Int): String? {
        // Root keys live before the first table header; a key written
        // after `[section]` would silently belong to that section.
        val tableIndex = existing.indexOf('[')
        val head = if (tableIndex >= 0) existing.substring(0, tableIndex) else existing
        val tail = if (tableIndex >= 0) existing.substring(tableIndex) else ""

        val pattern = Regex("(?m)^[ \\t]*$KEY[ \\t]*=[ \\t]*([0-9]+).*$")
        val match = pattern.find(head)
        val line = "$KEY = $workerThreads"
        val newHead = when {
            match == null -> {
                // Append at the end of the root section. The head must end
                // on its own line or the key would glue onto the last one.
                val sep = when {
                    head.isEmpty() -> ""
                    head.endsWith("\n") -> ""
                    else -> "\n"
                }
                head + sep + line + "\n"
            }
            match.groupValues[1].toIntOrNull() == workerThreads -> return null
            else -> head.replaceRange(match.range, line)
        }
        val merged = newHead + tail
        // Validation: exactly the wanted root line must be present, and
        // the tail (tables, comments, player keys) must be untouched.
        if (!Regex("(?m)^[ \\t]*$KEY[ \\t]*=[ \\t]*$workerThreads[ \\t]*$").containsMatchIn(newHead)) {
            return null
        }
        if (tail.isNotEmpty() && !merged.endsWith(tail)) return null
        return merged
    }

    /**
     * Apply the worker cap to an instance's `config/c2me.toml`.
     *
     * @param workerThreads Kryon's cap (2 on entry phones with >= 4 GB
     *   RAM; the caller gates). <= 0 leaves the file untouched.
     * @return true when the file changed on disk.
     */
    fun apply(instanceDir: File, workerThreads: Int): Boolean {
        if (workerThreads <= 0) return false
        if (!isEnabledIn(instanceDir)) return false
        val file = File(instanceDir, "config/c2me.toml")
        // Merge-only (see class doc): no seeded file, because a wrong
        // `version` value makes C2ME reset the whole config — including
        // this key — on first load.
        if (!file.isFile) return false
        val existing = runCatching { file.readText() }.getOrNull() ?: return false
        val merged = merge(existing, workerThreads) ?: return false
        return runCatching {
            file.copyTo(File(file.parentFile, file.name + ".bak"), overwrite = true)
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(merged)
            if (!tmp.renameTo(file)) {
                file.writeText(merged)
                tmp.delete()
            }
        }.isSuccess
    }
}
