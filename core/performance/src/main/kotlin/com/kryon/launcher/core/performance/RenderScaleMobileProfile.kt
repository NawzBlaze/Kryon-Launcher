package com.kryon.launcher.core.performance

import java.io.File

/**
 * Mobile profile for the Render Scale mod (Modrinth slug `renderscale`,
 * upstream `markuslool/SuperRenderScale`): the mod renders the 3D view
 * into a scaled internal framebuffer and blits it to the real window, so
 * GUI, inventory and text stay at native panel resolution while the world
 * renders small. That separation is the whole point — Kryon's surface
 * scaling shrinks the window itself, and Minecraft derives GUI scale from
 * that window, which is the root cause of the "inventory tiny/blurry in
 * potato mode" saga. With internal scaling on, the surface plans at 100%
 * and the mod owns the pixels.
 *
 * Schema verified against upstream source on 2026-12-30
 * (`dev.zelo.renderscale.config.RenderScaleConfig`): Cloth AutoConfig with
 * the Jankson serializer, file `config/renderscale.json5`, flat keys:
 * - `scale` (float): internal fraction, e.g. 0.55. Present in every build.
 * - `forceLinear` (bool): linear (smooth) filtering of the upscale.
 *   Present in every build.
 * - `fsr` / `fsrSharpness` (bool/int): FSR1 upscale + RCAS sharpening.
 *   Upstream gates these to Minecraft >= 1.21.11 builds; older builds have
 *   no such fields, so Kryon only writes them when the caller says the
 *   running version supports them ([preferFsr]).
 *
 * The write mirrors [SodiumMobileProfile] exactly: textual merge into the
 * existing file (unknown keys and the player's own tweaks survive),
 * brace validation, one rolling `.bak`, tmp+rename, and a hard no-op
 * when the mod jar is absent or disabled. Keys are matched with optional
 * quotes because JSON5 (Jankson's syntax) permits unquoted identifiers.
 *
 * Precondition owned by the caller: shader packs. Upstream advises
 * against linear filtering under shaders (packs bring their own AA), and
 * the mod's own notes mark Fabulous graphics unsupported on 1.21.1. Kryon
 * never writes Fabulous itself ([VideoDetailProfile] only ever writes
 * graphicsMode 0/1, re-asserted every launch), and the launch path only
 * activates internal scaling with no shader pack active — when a pack
 * appears later, the caller resets the scale to 1.0 through [apply].
 */
object RenderScaleMobileProfile {

    /**
     * Whether an enabled Render Scale jar sits in the instance's `mods/`
     * directory. A `.jar.disabled` file does not count: it does not load.
     * Ground truth is the filesystem, not the tracked-install records, so
     * a manually dropped jar enables the feature exactly like a catalog
     * install does.
     */
    fun isEnabledIn(instanceDir: File): Boolean {
        val mods = File(instanceDir, "mods")
        if (!mods.isDirectory) return false
        return mods.listFiles()?.any {
            it.isFile && it.name.endsWith(".jar", ignoreCase = true) &&
                it.name.contains("renderscale", ignoreCase = true)
        } ?: false
    }

    /** Keys written into the mod config root object, in write order. */
    private fun desiredKeys(internalScalePercent: Int, preferFsr: Boolean): LinkedHashMap<String, String> =
        linkedMapOf<String, String>().apply {
            put("scale", formatScale(internalScalePercent))
            put("forceLinear", "true")
            if (preferFsr) {
                put("fsr", "true")
                put("fsrSharpness", "60")
            }
        }

    /**
     * Percent to the mod's float fraction, Jankson-style: 100 -> "1.0",
     * 55 -> "0.55", 50 -> "0.5", 30 -> "0.3". Pure integer math so the
     * written text is identical on every locale (no decimal-comma risk).
     */
    internal fun formatScale(internalScalePercent: Int): String {
        val percent = internalScalePercent.coerceIn(1, 100)
        if (percent == 100) return "1.0"
        val frac = percent % 100
        return if (frac % 10 == 0) {
            "0.${frac / 10}"
        } else {
            "0.${frac.toString().padStart(2, '0')}"
        }
    }

    /**
     * Rewrite the Render Scale config text with Kryon's internal scale.
     *
     * @return the new file text, or null when nothing needs to change
     *   (already at the wanted values, or the merge failed validation).
     */
    fun merge(existing: String, internalScalePercent: Int, preferFsr: Boolean): String? {
        val braceIndex = existing.indexOf('{')
        if (braceIndex < 0) return null

        var body = existing.substring(braceIndex + 1)
        var changed = false
        desiredKeys(internalScalePercent, preferFsr).forEach { (name, wanted) ->
            // JSON5 permits unquoted keys; match both spellings.
            val pattern = Regex("\"?${Regex.escape(name)}\"?\\s*:\\s*([^,}\\s]+)")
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
        // the mod's original text rather than corrupting its settings.
        if (!balanced(merged)) return null
        if (!merged.contains("\"scale\"")) return null
        return merged
    }

    /**
     * Apply the internal scale to an instance's Render Scale config.
     *
     * @param internalScalePercent Kryon's setting (30..90 while active;
     *   100 resets the mod to full-size, used when a shader pack forces
     *   internal scaling off for a launch).
     * @param preferFsr true when the running Minecraft version's mod build
     *   has the FSR fields (upstream: >= 1.21.11).
     * @return true when the file changed on disk.
     */
    fun apply(instanceDir: File, internalScalePercent: Int, preferFsr: Boolean): Boolean {
        if (internalScalePercent <= 0) return false
        // Only once the mod exists in this instance — a config seeded
        // before the jar arrives would outlive the install it describes.
        if (!isEnabledIn(instanceDir)) return false
        val file = configFile(instanceDir)
        if (!file.isFile) {
            // The mod has not written its defaults yet: seed the minimal
            // verified shape so the first run already starts scaled.
            val seeded = seedJson(internalScalePercent, preferFsr)
            return runCatching {
                file.parentFile?.mkdirs()
                file.writeText(seeded)
            }.isSuccess
        }
        val existing = runCatching { file.readText() }.getOrNull() ?: return false
        val merged = merge(existing, internalScalePercent, preferFsr) ?: return false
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

    /** The seeded config: only the keys Kryon owns, in verified shape. */
    fun seedJson(internalScalePercent: Int, preferFsr: Boolean): String = buildString {
        appendLine("{")
        val keys = desiredKeys(internalScalePercent, preferFsr).entries.toList()
        keys.forEachIndexed { index, (name, value) ->
            append("    \"$name\": $value")
            appendLine(if (index == keys.size - 1) "" else ",")
        }
        appendLine("}")
    }

    /**
     * The config file the mod will actually read. Cloth's Jankson
     * serializer writes `renderscale.json5`; older/foreign builds may use
     * plain `.json`. An existing file always wins over the default name,
     * so Kryon merges into whichever file the mod itself created.
     */
    private fun configFile(instanceDir: File): File {
        val dir = File(instanceDir, "config")
        val json5 = File(dir, "renderscale.json5")
        if (json5.isFile) return json5
        val json = File(dir, "renderscale.json")
        if (json.isFile) return json
        return json5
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
