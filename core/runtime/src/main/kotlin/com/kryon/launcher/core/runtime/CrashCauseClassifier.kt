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
        WINDOW_BACKEND,
        SDL_NATIVE_CRASH,
        OUT_OF_MEMORY,
        NATIVE_CRASH,
        ENGINE_AGENT,
        STARTUP_MEMORY,
        SILENT_DEATH,
        UNKNOWN
    }

    /**
     * Marker the launcher appends to a recovered report when the game's own log
     * stops without any Java exception: the process was terminated from outside
     * (native crash in the driver, or Android reclaiming the memory) and there is
     * no stack trace to classify. Kept as a token so the detection lives in one
     * place and the sentence stays honest.
     */
    const val NO_JAVA_EXCEPTION_MARKER = "kryon:no-java-exception"

    fun causeOf(crashText: String): Cause {
        val text = crashText.lowercase()
        val sdlNativeCrash = "libsdl3" in text &&
            ("sigsegv" in text || "problematic frame" in text)
        val nativeFault = "sigsegv" in text ||
            "exception_access_violation" in text ||
            "fatal signal" in text ||
            ("native frames:" in text && "problematic frame" in text)
        val missingModDependency =
            ("requires version" in text && "which is missing" in text) ||
                "hard_dep_no_candidate" in text
        val modConflict =
            "neg_hard_dep" in text ||
                "conflicting version" in text ||
                "is incompatible with any version of mod" in text ||
                ("breaks" in text && "incompatible mods found" in text)

        return when {
            // A recovered report can contain both the silent-death marker and an
            // hs_err excerpt. The actual fault is more useful than the generic
            // marker, and SDL3 must win over the generic native-driver advice.
            sdlNativeCrash -> Cause.SDL_NATIVE_CRASH
            nativeFault -> Cause.NATIVE_CRASH
            NO_JAVA_EXCEPTION_MARKER in text -> Cause.SILENT_DEATH

            // NEG_HARD_DEP describes two mods that break each other; it is not
            // the same as HARD_DEP_NO_CANDIDATE, where a required mod is absent.
            // Keep the explicit missing-dependency case first, then conflicts.
            missingModDependency -> Cause.MOD_DEPENDENCY
            modConflict -> Cause.MOD_CONFLICT
            "hard_dep" in text || "incompatible mods found" in text -> Cause.MOD_DEPENDENCY

            "mixin apply failed" in text ||
                "mixin.apply" in text ||
                "mixin transformation" in text ||
                "mixin.injection" in text -> Cause.MOD_CONFLICT

            // Field report (v1.3.13, 2026-12-29): MC 26.4.1, Java 25, MobileGlues, two
            // different devices (3.4 GB and 7.7 GB), both died in
            // RenderSystem.initBackendSystem with "Unable to initialize SDL: Application
            // didn't initialize properly, did you include SDL_main.h…". That is the SDL3
            // window backend refusing to start from a launcher-hosted JVM — not a heap
            // problem and not the player's mods — and it used to be reported as "ran out of
            // memory", which sent them to the wrong setting.
            "unable to initialize sdl" in text ||
                "didn't initialize properly" in text ||
                "sdl_main.h" in text -> Cause.WINDOW_BACKEND

            "outofmemoryerror" in text ||
                "java heap space" in text ||
                "gc overhead limit" in text -> Cause.OUT_OF_MEMORY

            // Field report (v1.0.18): 26.4.1 on a 32-bit 2.8 GB phone, launched with
            // -Xmx495M, exited with code 1 right after JLI_Launch and never printed a
            // Java exception. That is the JVM starving before Minecraft exists: the
            // launcher's own report carries the heap it passed and the version, so it
            // can say so instead of "unknown crash".
            isStartupHeapStarvation(text) -> Cause.STARTUP_MEMORY

            // Before the generic class-loading rule: MC 26.x (Java 25, oshi 7.x FFM)
            // died in CrashReport.preload with NoClassDefFoundError for
            // com.mio.libpatcher.transformer.oshi.OshiLibcFunctionsStub. That is the
            // engine's javaagent helper being invisible to Fabric's Knot loader, not
            // a mod the player installed — telling them to "disable a mod" was wrong.
            "oshi" in text && "libpatcher" in text ||
                "oshilibcfunctionsstub" in text ->
                Cause.ENGINE_AGENT

            "noclassdeffounderror" in text ||
                "classnotfoundexception" in text ||
                "unsupportedclassversionerror" in text ||
                "nosuchmethoderror" in text ||
                "no such method" in text -> Cause.MOD_VERSION_MISMATCH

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

    /**
     * `JVM Exit (n)` with no Java exception, and a heap smaller than the version
     * needs. Deliberately narrow: a real OOM inside the game prints its own
     * `OutOfMemoryError`, and that path stays [Cause.OUT_OF_MEMORY].
     */
    private fun isStartupHeapStarvation(text: String): Boolean {
        if (!text.contains("jvm exit (")) return false
        val heap = Regex("-xmx(\\d+)m").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return false
        if (text.contains("outofmemoryerror") || text.contains("java heap space")) return false
        val version = Regex("minecraft:\\s*([0-9][0-9a-z._-]*)").find(text)
            ?.groupValues?.getOrNull(1) ?: return false
        val required = com.kryon.launcher.core.model.MinecraftVersion
            .parseOrNull(version)?.recommendedHeapFloorMb ?: return false
        return heap < required * 0.75f
    }

    /** The sentence shown above the raw report. */
    fun explain(cause: Cause): String = when (cause) {
        Cause.MOD_DEPENDENCY ->
            "A mod is missing a dependency. Fabric Loader stopped before the game started — " +
                "install the missing mod, or disable the one that needs it."

        Cause.MOD_CONFLICT ->
            "The installed mods are incompatible with each other or the game. Follow Fabric's " +
                "suggested replacement, or disable the conflicting mod and retry."

        Cause.MOD_VERSION_MISMATCH ->
            "A mod was built for a different Minecraft or Java version. Update it or disable it."

        Cause.ENGINE_AGENT ->
            "The engine's Java agent could not hand its helper classes to Minecraft's " +
                "class loader (MC 26.x / Java 25 path). Update Kryon, then relaunch — this " +
                "is a launcher component, not a mod you added."

        Cause.STARTUP_MEMORY ->
            "The JVM was given less memory than this Minecraft version needs and exited " +
                "before the game could start — no mod is involved. Close other apps and " +
                "retry, or start a lighter version; the report below lists the exact heap " +
                "Kryon passed (-Xmx)."

        Cause.SILENT_DEATH ->
            "Minecraft's log stops with no Java exception, so the process was killed from " +
                "outside: a native crash in the graphics driver, or Android reclaiming memory. " +
                "The next Play already switches renderer; if it repeats, lower the heap and the " +
                "render scale, and send this report."

        Cause.OUT_OF_MEMORY ->
            "The game ran out of memory. Lower the heap in Settings (or close background apps) and retry."

        Cause.RENDERER ->
            "The graphics layer could not initialise on this device. Switch the renderer in " +
                "Settings → Advanced (MobileGlues ↔ NG-GL4ES) and retry."

        Cause.WINDOW_BACKEND ->
            "The game's window backend (SDL3) refused to start, so Minecraft stopped before " +
                "its first frame — no mod and no heap setting is involved. Update Kryon and " +
                "relaunch; this is the launcher's hand-off, not your profile."

        Cause.SDL_NATIVE_CRASH ->
            "Native crash inside libSDL3, the window layer Minecraft 26.x draws through: " +
                "the SDL3 library faulted (SIGSEGV) before Java could report anything, so " +
                "this is not your mods or heap. Changing the renderer cannot fix the SDL3 " +
                "library itself; use a 1.21.x profile instead (that path uses GLFW, no SDL3), " +
                "and send the full report — its 'Native frames' section near the top names " +
                "the exact SDL function."

        Cause.NATIVE_CRASH ->
            "A native crash inside the graphics driver or a mod's native library. Trying the other " +
                "renderer is the first step; if it repeats, send this report."

        Cause.UNKNOWN ->
            "Kryon could not classify this crash automatically. The report below is what it needs."
    }

    /** Convenience: classify and explain in one call. */
    fun summarise(crashText: String): String = explain(causeOf(crashText))

    /**
     * The slice of an `hs_err` fatal-error log that is actually worth sending.
     *
     * Field lesson (2026-12-30): both report paths shipped `takeLast(6000)` —
     * the meminfo/cpuinfo TAIL — while everything diagnostic (Problematic
     * frame, Command Line, Current thread, Native frames) sits near the HEAD.
     * Two libSDL3 SIGSEGV reports arrived as hundreds of lines of memory stats
     * with the faulting frame classified away to UNKNOWN. This excerpt keeps
     * the head (fault + command line), the Current-thread/Native-frames
     * window (the call stack that names the faulting function), and a short
     * tail (host/SoC lines), and marks the omissions honestly.
     */
    fun fatalLogExcerpt(text: String, maxChars: Int = 9000): String {
        if (text.length <= maxChars) return text
        val headLen = 2400
        val framesLen = 3200
        val tailLen = 1200
        // Prefer the actual call-stack anchors. "Problematic frame" is near the
        // head of hs_err; choosing it first can make the frames window start
        // before Current thread/Native frames and omit the useful stack.
        val framesAnchor = listOf("Current thread", "Native frames")
            .mapNotNull { marker -> text.indexOf(marker).takeIf { it >= 0 } }
            .minOrNull()
            ?: text.indexOf("Problematic frame").takeIf { it >= 0 }
            ?: headLen
        val framesStart = maxOf(headLen, framesAnchor - 120)
        val framesEnd = minOf(text.length, framesStart + framesLen)
        return buildString {
            append(text.take(headLen))
            append("\n[... hs_err excerpt: middle omitted ...]\n")
            if (framesEnd > framesStart) {
                append(text.substring(framesStart, framesEnd))
                append("\n[... hs_err excerpt: middle omitted ...]\n")
            }
            append(text.takeLast(tailLen))
        }
    }
}
