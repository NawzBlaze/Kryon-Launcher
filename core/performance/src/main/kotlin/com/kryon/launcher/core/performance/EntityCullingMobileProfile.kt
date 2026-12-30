package com.kryon.launcher.core.performance

import java.io.File

/**
 * Mobile profile for EntityCulling (Fabric, `config/entityculling.json`).
 *
 * Schema verified against upstream source on 2026-12-30
 * (tr7zw/EntityCulling, versionless `Config` +
 * `EntityCullingVersionlessBase`): Gson pretty-printed JSON in
 * `config/entityculling.json`, loaded into a Config class whose field
 * initializers carry the defaults (so a file with missing keys keeps
 * them). Kryon owns exactly one key:
 *
 * - `tracingDistance` (int, stock default 128): how far the async
 *   occlusion trace reaches when deciding which entities/block-entities
 *   are visible. At a 3-chunk render distance (48 blocks) a 128-block
 *   trace pays full price for entities that are never drawn anyway;
 *   the trace volume grows with distance squared, so matching the
 *   trace to the view (48 on POTATO/LOW, 64 on BALANCED) cuts that
 *   background work several-fold without changing what is on screen.
 *
 * Everything else — whitelists, safeMode, tickCulling, the player's own
 * tweaks — survives the textual merge untouched, and a config that is
 * already at the wanted distance is left byte-identical. Seeding a
 * minimal file when none exists is safe here (unlike C2ME): Gson fills
 * every missing field from the Config constructor defaults, and the
 * seeded object carries no `configVersion`, so the field initializer's
 * current version stands and the upgrader leaves it alone.
 *
 * The write mirrors [SodiumMobileProfile]: jar-present gate, brace
 * validation, one rolling `.bak`, tmp+rename, hard no-op on failure.
 */
object EntityCullingMobileProfile {

    /** EntityCulling's own stock default (upstream Config field). */
    const val STOCK_TRACING_DISTANCE = 128

    /**
     * Whether an enabled EntityCulling jar sits in the instance's
     * `mods/` directory. A `.jar.disabled` file does not count.
     */
    fun isEnabledIn(instanceDir: File): Boolean {
        val mods = File(instanceDir, "mods")
        if (!mods.isDirectory) return false
        return mods.listFiles()?.any {
            it.isFile && it.name.endsWith(".jar", ignoreCase = true) &&
                it.name.contains("entityculling", ignoreCase = true)
        } ?: false
    }

    /**
     * Rewrite the EntityCulling config text with Kryon's trace distance.
     *
     * @return the new file text, or null when nothing needs to change
     *   (already at the wanted distance, or the merge failed validation).
     */
    fun merge(existing: String, tracingDistance: Int): String? {
        val braceIndex = existing.indexOf('{')
        if (braceIndex < 0) return null

        var body = existing.substring(braceIndex + 1)
        var changed = false
        val pattern = Regex("\"?tracingDistance\"?\\s*:\\s*([^,}\\s]+)")
        val match = pattern.find(body)
        val wanted = tracingDistance.toString()
        if (match == null) {
            val hasMembers = body.trimStart().firstOrNull()?.let { it != '}' } ?: false
            val insert = "\"tracingDistance\": $wanted" + if (hasMembers) ", " else ""
            body = insert + body.trimStart()
            changed = true
        } else if (match.groupValues[1] != wanted) {
            body = body.replaceRange(match.range, "\"tracingDistance\": $wanted")
            changed = true
        }
        if (!changed) return null
        val merged = existing.substring(0, braceIndex + 1) + body
        // A merge that unbalances the braces is a bug, not a config:
        // keep the mod's original text rather than corrupting it.
        if (!balanced(merged)) return null
        if (!merged.contains("\"tracingDistance\"")) return null
        return merged
    }

    /**
     * Apply the trace distance to an instance's EntityCulling config.
     *
     * @param tracingDistance Kryon's cap by tier (48 POTATO/LOW, 64
     *   BALANCED; the caller passes 0 on tiers that keep stock).
     * @return true when the file changed on disk.
     */
    fun apply(instanceDir: File, tracingDistance: Int): Boolean {
        if (tracingDistance <= 0) return false
        if (!isEnabledIn(instanceDir)) return false
        val file = File(instanceDir, "config/entityculling.json")
        if (!file.isFile) {
            // Gson fills every missing field from the Config defaults,
            // so a one-key seed is the mod's own default config with
            // Kryon's distance already in place.
            val seeded = "{\n    \"tracingDistance\": $tracingDistance\n}\n"
            return runCatching {
                file.parentFile?.mkdirs()
                file.writeText(seeded)
            }.isSuccess
        }
        val existing = runCatching { file.readText() }.getOrNull() ?: return false
        val merged = merge(existing, tracingDistance) ?: return false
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

    private fun balanced(text: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        text.forEach { c ->
            when {
                escaped -> escaped = false
                c == '\\' && inString -> escaped = true
                c == '"' -> inString = !inString
                !inString && c == '{' -> depth++
                !inString && c == '}' -> depth--
            }
            if (depth < 0) return false
        }
        return depth == 0 && !inString
    }
}
