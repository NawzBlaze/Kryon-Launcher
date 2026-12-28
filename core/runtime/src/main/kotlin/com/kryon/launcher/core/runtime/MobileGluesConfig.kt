package com.kryon.launcher.core.runtime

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

    fun json(gpuVendor: String): String {
        val timerQuery = if (gpuVendor in TIMER_QUERY_VENDORS) 1 else 0
        val settings = linkedMapOf(
            "enableANGLE" to 0,
            "enableNoError" to 0,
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

    fun write(directory: File, gpuVendor: String) {
        directory.mkdirs()
        File(directory, FILE_NAME).writeText(json(gpuVendor))
    }
}
