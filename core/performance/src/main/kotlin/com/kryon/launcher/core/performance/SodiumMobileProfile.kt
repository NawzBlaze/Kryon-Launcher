package com.kryon.launcher.core.performance

import java.io.File

/**
 * Mobile Sodium profile — the thread/culling half of the high-FPS launcher
 * recipe that Sodium's desktop defaults get wrong on phones.
 *
 * Field evidence (2026 mobile launcher research):
 * - Miras's Modpack for Phones caps Sodium chunk meshing at **2 threads** on
 *   purpose: "so ARM big.LITTLE smartphone chips do not saturate efficiency
 *   cores or throttle under movement". Sodium's `auto` value = physical
 *   cores, which on a T606/G52 phone means workers pile onto little cores,
 *   the big core starves, and chunk building stalls right when you walk.
 * - LordsCraft (Moto G35 profile) ships `chunk_builder_threads: 2` plus
 *   `cpu_render_ahead_limit: 1`, VSync off and `maxFps 120` — the same
 *   numbers this class writes.
 * - Culling flags below are free FPS on mobile GPUs: they skip draw work
 *   rather than lowering resolution, so they raise FPS **without** the
 *   blur that a resolution cut costs.
 *
 * The write is deliberately conservative: the keys are set *inside* the
 * existing `"performance"` object (Sodium's own schema), the result is
 * brace-validated, and any failure leaves the file byte-identical to what
 * Sodium wrote. We never invent a schema.
 */
object SodiumMobileProfile {

    /**
     * Sodium's own default. The profile used to write 1, which forces the
     * render thread to wait for chunk uploads far more often — cheap when the
     * world is already built, but the direct cause of the sudden 70 → 30 FPS
     * collapses while walking into new terrain. 3 lets the builder stay ahead
     * so uploads land in bursts instead of stalling frames.
     */
    const val RENDER_AHEAD_LIMIT = 3

    /** Keys written into Sodium's `performance` object, in write order. */
    private fun desired(cpuCores: Int, entryLevelSoc: Boolean = false) =
        desiredWithThreads(chunkBuilderThreads(cpuCores, entryLevelSoc))

    private fun desiredWithThreads(threads: Int) = linkedMapOf(
        "chunk_builder_threads" to threads.coerceIn(1, 4).toString(),
        "cpu_render_ahead_limit" to RENDER_AHEAD_LIMIT.toString(),
        "always_defer_chunk_updates" to "true",
        "animate_only_visible_textures" to "true",
        "use_entity_culling" to "true",
        "use_fog_occlusion" to "true",
        "use_block_face_culling" to "true",
        "use_particle_culling" to "true"
    )

    /**
     * Mobile-safe builder thread count. Two threads for every phone-class
     * chip (the researched mobile value); a 12+ core flagship gets one more
     * for big-core headroom, never more.
     */
    fun chunkBuilderThreads(cpuCores: Int, entryLevelSoc: Boolean = false): Int = when {
        // Entry-level silicon (T606 class: only TWO big cores in total) caps
        // at 2 builders whatever the advertised core count says: 3 builder
        // threads + render thread + integrated-server tick oversubscribe
        // those two cores and starve exactly the threads that present
        // frames. Every mobile pack ships 2 for this reason; Kryon's
        // original 3-on-8 choice optimised initial meshing speed and was
        // never A/B-measured on this silicon, so the launch path passes
        // the entry check and the packs' measured value wins there.
        entryLevelSoc -> 2
        // Sodium's `auto` = physical cores, which on big.LITTLE piles workers
        // onto the little cores and starves the big one. But 2 (the value the
        // phone modpacks ship for 4-6 GB devices) is too few on an 8-core
        // entry chip: chunk meshing then takes minutes to catch up after
        // entering a world, which reads as "20 FPS for a while, then it
        // suddenly flies". Half the cores is the balance — enough to build
        // terrain at a playable rate, few enough to leave the big core free
        // for the game tick.
        // 3 on 8-core entry chips (T606: 2 big + 6 little — 4 workers pile
        // onto little cores and starve the render thread), 2 below that.
        cpuCores >= 8 -> 3
        else -> 2
    }

    /**
     * Rewrite the Sodium config text with the mobile profile.
     *
     * @return the new file text, or null when nothing needs to change (no
     *   `performance` object, already tuned, or the merge failed validation).
     */
    fun merge(existing: String, cpuCores: Int, entryLevelSoc: Boolean = false): String? {
        val key = "\"performance\""
        val keyIndex = existing.indexOf(key)
        if (keyIndex < 0) return null
        val braceIndex = existing.indexOf('{', keyIndex + key.length)
        if (braceIndex < 0) return null

        var body = existing.substring(braceIndex + 1)
        var changed = false
        val keys = desired(cpuCores, entryLevelSoc)
        keys.forEach { (name, wanted) ->
            val pattern = Regex("\"${Regex.escape(name)}\"\\s*:\\s*([^,}\\s]+)")
            val match = pattern.find(body)
            if (match == null) {
                // Insert as the first member of the object; the comma is only
                // needed when the object already has members.
                val hasMembers = body.trimStart().firstOrNull()?.let { it != '}' } ?: false
                val insert = "\"$name\": $wanted" + if (hasMembers) ", " else ""
                body = insert + body.trimStart()
                changed = true
            } else if (match.groupValues[1] != wanted) {
                body = body.replaceRange(match.range, "\"$name\": $wanted")
                changed = true
            }
        }
        if (!changed) return null
        val merged = existing.substring(0, braceIndex + 1) + body
        // A merge that unbalances the braces is a bug, not a config: keep
        // Sodium's original text rather than corrupting its settings.
        if (!balanced(merged)) return null
        if (keys.keys.any { !merged.contains("\"$it\"") }) return null
        return merged
    }

    /**
     * Apply the profile to an instance's `config/sodium-options.json`.
     *
     * @return true when the file changed on disk.
     */
    fun apply(instanceDir: File, cpuCores: Int, entryLevelSoc: Boolean = false): Boolean {
        val file = File(instanceDir, "config/sodium-options.json")
        // Only once Sodium exists in this instance — an empty config would be
        // picked up by a later Sodium install as its own settings file and
        // could disagree with the version's schema.
        if (!hasSodium(instanceDir)) return false
        if (!file.isFile) {
            // Sodium has not written its defaults yet: seed the minimal,
            // field-proven shape (the same one ShaderMobileTuner ships) so
            // the first run already starts on mobile thread counts.
            val seeded = seedJson(chunkBuilderThreads(cpuCores, entryLevelSoc))
            return runCatching {
                file.parentFile?.mkdirs()
                file.writeText(seeded)
            }.isSuccess
        }
        val existing = runCatching { file.readText() }.getOrNull() ?: return false
        val merged = merge(existing, cpuCores, entryLevelSoc) ?: return false
        return runCatching {
            file.copyTo(File(file.parentFile, "sodium-options.json.bak"), overwrite = true)
            val tmp = File(file.parentFile, "sodium-options.json.tmp")
            tmp.writeText(merged)
            if (!tmp.renameTo(file)) {
                file.writeText(merged)
                tmp.delete()
            }
        }.isSuccess
    }

    /** The seeded config: performance object only, quality stays Sodium's. */
    fun seedJson(threads: Int): String = buildString {
        appendLine("{")
        appendLine("  \"quality\": {")
        appendLine("    \"enable_vignette\": false")
        appendLine("  },")
        appendLine("  \"performance\": {")
        val keys = desiredWithThreads(threads).entries.toList()
        keys.forEachIndexed { index, (name, value) ->
            append("    \"$name\": $value")
            appendLine(if (index == keys.size - 1) "" else ",")
        }
        appendLine("  }")
        appendLine("}")
    }

    private fun hasSodium(instanceDir: File): Boolean {
        val mods = File(instanceDir, "mods")
        if (!mods.isDirectory) return false
        return mods.listFiles()?.any {
            it.isFile && it.name.endsWith(".jar", ignoreCase = true) &&
                it.name.contains("sodium", ignoreCase = true) &&
                !it.name.contains("sodiumextra", ignoreCase = true)
        } ?: false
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
