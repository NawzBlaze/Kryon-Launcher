package com.kryon.launcher.core.runtime

/**
 * One plain-language line that explains what a Minecraft crash report means.
 *
 * Field reports paste a crash dump and stop at "exit code -1": the actual cause
 * is buried in the report file Minecraft writes, three screens below the wall
 * of loader output. This classifies the report text into the handful of
 * families that account for nearly every launch failure, so the crash dialog
 * can lead with the answer instead of the stack trace.
 *
 * It never overclaims: unrecognised text falls back to a neutral sentence
 * rather than a guess.
 */
object CrashCauseClassifier {

    enum class Cause {
        MOD_DEPENDENCY,
        MOD_CONFLICT,
        MOD_VERSION_MISMATCH,
        RENDERER,
        OUT_OF_MEMORY,
        NATIVE_CRASH,
        UNKNOWN
    }

    fun causeOf(crashText: String): Cause {
        val text = crashText.lowercase()
        return when {
            "hard_dep" in text ||
                "incompatible mods found" in text ||
                "requires version" in text && "which is missing" in text -> Cause.MOD_DEPENDENCY

            "mixin apply failed" in text ||
                "mixin.apply" in text ||
                "mixin transformation" in text ||
                "mixin.injection" in text -> Cause.MOD_CONFLICT

            "outofmemoryerror" in text ||
                "java heap space" in text ||
                "gc overhead limit" in text -> Cause.OUT_OF_MEMORY

            "noclassdeffounderror" in text ||
                "classnotfoundexception" in text ||
                "unsupportedclassversionerror" in text ||
                "nosuchmethoderror" in text ||
                "no such method" in text -> Cause.MOD_VERSION_MISMATCH

            "sigsegv" in text ||
                "exception_access_violation" in text ||
                "fatal signal" in text ||
                "native crash" in text -> Cause.NATIVE_CRASH

            "glfw" in text && ("error" in text || "failed" in text) ||
                "failed to create window" in text ||
                "no surface" in text ||
                "egl" in text && "error" in text ||
                "opengl" in text && "error" in text ||
                "graphics device" in text && "none" in text -> Cause.RENDERER

            else -> Cause.UNKNOWN
        }
    }

    /** The sentence shown above the raw report. */
    fun explain(cause: Cause): String = when (cause) {
        Cause.MOD_DEPENDENCY ->
            "A mod is missing a dependency. Fabric Loader stopped before the game started — " +
                "install the missing mod, or disable the one that needs it."

        Cause.MOD_CONFLICT ->
            "Two mods are patching the same game code. Disable the newest mod you added and retry."

        Cause.MOD_VERSION_MISMATCH ->
            "A mod was built for a different Minecraft or Java version. Update it or disable it."

        Cause.OUT_OF_MEMORY ->
            "The game ran out of memory. Lower the heap in Settings (or close background apps) and retry."

        Cause.RENDERER ->
            "The graphics layer could not initialise on this device. Switch the renderer in " +
                "Settings → Advanced (MobileGlues ↔ NG-GL4ES) and retry."

        Cause.NATIVE_CRASH ->
            "A native crash inside the graphics driver or a mod's native library. Trying the other " +
                "renderer is the first step; if it repeats, send this report."

        Cause.UNKNOWN ->
            "Kryon could not classify this crash automatically. The report below is what it needs."
    }

    /** Convenience: classify and explain in one call. */
    fun summarise(crashText: String): String = explain(causeOf(crashText))
}
