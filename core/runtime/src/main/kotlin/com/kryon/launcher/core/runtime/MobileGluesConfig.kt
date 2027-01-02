package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.AtomicFileWriter
import com.kryon.launcher.core.model.MinecraftVersion
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File

/**
 * The `config.json` MobileGlues reads from `MG_DIR_PATH` while its library is loading.
 *
 * MobileGlues reads these settings as integers only. A JSON boolean counts as "not set",
 * so `true` does not switch a feature on. Unknown keys are ignored.
 *
 * Values follow ZalithLauncher2 2.9.2, whose renderer pack Kryon ships.
 */
object MobileGluesConfig {

    const val FILE_NAME = "config.json"

    /** GPU families on which timer queries are exposed to the game. */
    private val TIMER_QUERY_VENDORS = setOf("ADRENO", "XCLIPSE", "MALI")

    /**
     * MobileGlues' shader/program compatibility mode (Level1 in the integer
     * config protocol). MobileGlues 1.3.5 explicitly requires this for the
     * 26.3 rendering architecture and later. Level2 also hides framebuffer
     * errors, which is broader than this crash needs.
     */
    const val SHADER_PROGRAM_COMPATIBILITY = 2

    private val YEAR_BASED_SNAPSHOT = Regex("snapshot-(\\d+)")
    private val YEAR_BASED_PRE_RELEASE = Regex("(?:pre|rc)-?(\\d+)")

    fun requiresShaderProgramCompatibility(minecraftVersion: String?): Boolean {
        val parsed = MinecraftVersion.parseOrNull(minecraftVersion?.trim().orEmpty()) ?: return false
        // Weekly IDs such as 26w04a carry a week number, not the 26.4 release
        // number. Do not enable a rendering workaround for an unrelated snapshot.
        if (!parsed.isYearBased) return false
        if (parsed.major != 26 || parsed.minor != 3) {
            return parsed.major > 26 || (parsed.major == 26 && parsed.minor > 3)
        }
        // The upstream requirement starts at 26.3-snapshot-3. Keep earlier
        // snapshots strict, and parse the number rather than comparing strings
        // (snapshot-10 must sort after snapshot-3). Pre-releases and release
        // candidates come after that snapshot series and need the same mode;
        // the final 26.3 release needs it as well.
        val preRelease = parsed.preRelease.orEmpty()
        if (preRelease.isEmpty()) return true
        val snapshot = YEAR_BASED_SNAPSHOT.matchEntire(preRelease)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (snapshot != null) return snapshot >= 3
        return YEAR_BASED_PRE_RELEASE.matchEntire(preRelease) != null
    }

    fun json(gpuVendor: String, minecraftVersion: String? = null): String {
        val timerQuery = if (gpuVendor in TIMER_QUERY_VENDORS) 1 else 0
        val noError = if (requiresShaderProgramCompatibility(minecraftVersion)) {
            SHADER_PROGRAM_COMPATIBILITY
        } else {
            0
        }
        val settings = linkedMapOf(
            "enableANGLE" to 0,
            "enableNoError" to noError,
            "enableExtTimerQuery" to timerQuery,
            "enableExtComputeShader" to 0,
            "enableExtDirectStateAccess" to 0,
            // In MB.
            // 64 MB (was 32): the cache evicted live shaders mid-session on
            // 1.21.x, recompile hitches read as FPS drops in new terrain.
            "maxGlslCacheSize" to 64,
            "angleDepthClearFixMode" to 0,
            "customGLVersion" to 0,
            // FSR1 stays off. In this MobileGlues build it upscales to 1.3x or more of the
            // game surface and copies the result back 1:1, so it cannot add detail here.
            // After a resize it also renders the whole game into a 32-bit float buffer,
            // which needs four times the colour bandwidth of the normal 8-bit one.
            "fsr1Setting" to 0,
            "hideMGEnvLevel" to 0
        )
        return settings.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (key, value) ->
            "\"$key\":$value"
        }
    }

    /**
     * Merge Kryon's existing MobileGlues keys into an existing JSON object.
     * Unknown keys and nested player settings are retained. Returns null when
     * the input is not a JSON object or when the merged value is unchanged.
     */
    fun merge(existing: String, gpuVendor: String, minecraftVersion: String? = null): String? {
        val existingObject = runCatching {
            Json.parseToJsonElement(existing) as? JsonObject
        }.getOrNull() ?: return null
        val managed = Json.parseToJsonElement(json(gpuVendor, minecraftVersion)).jsonObject
        val merged = JsonObject(existingObject + managed)
        return if (merged == existingObject) null else merged.toString()
    }

    /**
     * Write the launch-time configuration without destroying unrelated JSON.
     * A malformed or non-object existing file is left byte-identical: replacing
     * it would discard settings that Kryon cannot safely parse.
     */
    fun write(directory: File, gpuVendor: String, minecraftVersion: String? = null) {
        directory.mkdirs()
        val target = File(directory, FILE_NAME)
        val existing = if (target.isFile) target.readText() else null
        if (existing == null) {
            AtomicFileWriter.writeText(target, json(gpuVendor, minecraftVersion))
            return
        }
        val merged = merge(existing, gpuVendor, minecraftVersion) ?: return
        AtomicFileWriter.writeText(target, merged)
    }
}
