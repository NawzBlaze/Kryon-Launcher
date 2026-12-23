package com.kryon.launcher.core.runtime

import java.io.File

/**
 * The `config.json` MobileGlues reads from `MG_DIR_PATH` while its library is loading.
 *
 * MobileGlues reads these settings as integers only. A JSON boolean counts as "not set",
 * so `true` does not switch a feature on. Unknown keys are ignored.
 *
 * Values follow ZalithLauncher2 2.9.2, whose renderer pack Kryon ships.
 *
 * Ordered-choice keys (the multidraw family) use Zalith's exact encoding, taken from
 * Zalith's `MobileGluesRenderer.writeMobileGluesConfig` + `ConfigTarget.JsonField`:
 * the value is ONE comma-separated JSON *string* ("native,multiindirect,..."), never a
 * JSON array, because `OrderedChoiceEntry` keeps its value as a single
 * `ConfigScalar.StringValue(default.joinToString(","))` and `writeMobileGluesConfig`
 * writes that string verbatim through `json.put(key, value.value)`. MobileGlues itself
 * splits that string on commas (`config/settings.cpp`: "multidrawOrder, comma
 * separated names, best first").
 *
 * The per-entry-point exception lists mirror Zalith's `defaultEnabled = false` gate:
 * by default they are NOT written at all, so MobileGlues' own internal per-function
 * defaults stay in charge — exactly the config.json Zalith produces out of the box.
 * They only appear when [json] is asked for them explicitly (the same thing happens
 * in Zalith only after the user flips the entry on in the renderer configuration UI).
 */
object MobileGluesConfig {

    const val FILE_NAME = "config.json"

    /** GPU families on which timer queries are exposed to the game. */
    private val TIMER_QUERY_VENDORS = setOf("ADRENO", "XCLIPSE", "MALI")

    /**
     * The global multi-draw preference order (best backend first), ported verbatim
     * from Zalith's `multidrawOrder` ordered choice. This is the single biggest
     * draw-call CPU win MobileGlues has: a whole chunk section's draw calls can
     * collapse into one `glMultiDrawArraysIndirect` (or the GPU's native
     * multi-draw extension) instead of one GL call per mesh — the exact per-call
     * overhead the GL4ES-family wrappers pay for on weak CPUs.
     */
    val MULTIDRAW_ORDER = listOf(
        "native", "multiindirect", "multibasevertex", "multiarrays",
        "indirect", "basevertex", "unroll", "compute"
    )

    /**
     * Per entry-point exception lists, ported verbatim from Zalith's ordered choices.
     * "native" is not a backend but the GLES-level native function of that entry
     * point, so each list reorders only the backends that are a distinct
     * implementation there. Disabled by default — see the object KDoc.
     */
    val MULTIDRAW_ORDER_ARRAYS = listOf("multiarrays", "multiindirect", "unroll")

    val MULTIDRAW_ORDER_ELEMENTS =
        listOf("multiarrays", "multiindirect", "multibasevertex", "indirect", "unroll")

    val MULTIDRAW_ORDER_ELEMENTS_BASE_VERTEX = listOf(
        "multibasevertex", "multiindirect", "indirect", "basevertex", "unroll", "compute"
    )

    val MULTIDRAW_ORDER_ARRAYS_INDIRECT = listOf("multiindirect", "indirect")

    val MULTIDRAW_ORDER_ELEMENTS_INDIRECT = listOf("multiindirect", "indirect")

    /**
     * @param gpuVendor GL_VENDOR as reported by the probe, used for the
     * timer-query gate (the same families Zalith exposes it for).
     * @param multidrawExceptionsEnabled when true, the per-entry-point exception
     * lists are written with their Zalith default orders. Off by default to mirror
     * Zalith's `defaultEnabled = false` gate — absent keys mean MobileGlues'
     * own internal defaults apply, which is the reference launcher's behavior.
     */
    fun json(gpuVendor: String, multidrawExceptionsEnabled: Boolean = false): String {
        val timerQuery = if (gpuVendor in TIMER_QUERY_VENDORS) 1 else 0
        // String values render as "key":"a,b,c" (Zalith's comma-joined order);
        // every other value stays a bare integer because MobileGlues treats
        // booleans as unset and only parses these knobs as integers.
        val settings = linkedMapOf<String, Any>(
            "enableANGLE" to 0,
            "enableNoError" to 0,
            "enableExtTimerQuery" to timerQuery,
            "enableExtComputeShader" to 0,
            "enableExtDirectStateAccess" to 0,
            // In MB.
            "maxGlslCacheSize" to 32,
            "angleDepthClearFixMode" to 0,
            "customGLVersion" to 0,
            // FSR1 stays off. In this MobileGlues build it upscales to 1.3x or more of the
            // game surface and copies the result back 1:1, so it cannot add detail here.
            // After a resize it also renders the whole game into a 32-bit float buffer,
            // which needs four times the colour bandwidth of the normal 8-bit one.
            "fsr1Setting" to 0,
            "hideMGEnvLevel" to 0,
            // Ordered-choice values are one comma-separated JSON string — never an
            // array of names; see the object KDoc for where the encoding comes from.
            "multidrawOrder" to MULTIDRAW_ORDER.joinToString(",")
        )
        if (multidrawExceptionsEnabled) {
            settings["multidrawOrderArrays"] = MULTIDRAW_ORDER_ARRAYS.joinToString(",")
            settings["multidrawOrderElements"] = MULTIDRAW_ORDER_ELEMENTS.joinToString(",")
            settings["multidrawOrderElementsBaseVertex"] =
                MULTIDRAW_ORDER_ELEMENTS_BASE_VERTEX.joinToString(",")
            settings["multidrawOrderArraysIndirect"] = MULTIDRAW_ORDER_ARRAYS_INDIRECT.joinToString(",")
            settings["multidrawOrderElementsIndirect"] =
                MULTIDRAW_ORDER_ELEMENTS_INDIRECT.joinToString(",")
        }
        return settings.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (key, value) ->
            if (value is String) "\"$key\":\"$value\"" else "\"$key\":$value"
        }
    }

    fun write(directory: File, gpuVendor: String, multidrawExceptionsEnabled: Boolean = false) {
        directory.mkdirs()
        File(directory, FILE_NAME).writeText(json(gpuVendor, multidrawExceptionsEnabled))
    }
}
