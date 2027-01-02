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
        SHADER_COMPATIBILITY,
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

    /**
     * Recognise the exact core-GUI shader failure without claiming to know the
     * native conversion failure. The invalid directive and Minecraft's core GUI
     * pipeline must occur together so an unrelated mod/shader message is not
     * given this diagnosis; the MobileGlues log is still needed for the native
     * root cause.
     */
    fun isShaderVersionFailure(crashText: String): Boolean {
        val text = crashText.lowercase()
        val invalidVersion = "invalid #version" in text
        val coreGui = "minecraft:core/gui" in text || "minecraft:pipeline/gui_default" in text
        val shaderFailure = "failed to find or load pipeline" in text ||
            "couldn't compile vertex shader" in text ||
            "could not compile vertex shader" in text
        return invalidVersion && coreGui && shaderFailure
    }

    /**
     * Minecraft can fail to load its core GUI pipeline without printing the
     * underlying shader compiler line. The exact pipeline ID is still strong
     * evidence of a core rendering failure; do not require the optional
     * `Invalid #version` detail that some MobileGlues builds omit.
     */
    private fun isCoreGuiPipelineFailure(crashText: String): Boolean {
        val text = crashText.lowercase()
        return "failed to find or load pipeline" in text &&
            "minecraft:pipeline/gui_default" in text
    }

    // Match an actual exception class, not the JVM flag
    // `-XX:+ExitOnOutOfMemoryError` that appears in ordinary crash reports.
    private val OUT_OF_MEMORY_EXCEPTION =
        Regex("(^|[^a-z0-9_])outofmemoryerror([^a-z0-9_]|$)")

    private fun hasOutOfMemorySignature(crashText: String): Boolean {
        val text = crashText.lowercase()
        return OUT_OF_MEMORY_EXCEPTION.containsMatchIn(text) ||
            "java heap space" in text ||
            "gc overhead limit" in text
    }

    fun causeOf(crashText: String): Cause {
        val text = crashText.lowercase()
        val shaderVersionFailure = isShaderVersionFailure(crashText)
        val coreGuiPipelineFailure = isCoreGuiPipelineFailure(crashText)
        val sdlNativeCrash = "libsdl3" in text &&
            ("sigsegv" in text || "problematic frame" in text)
        val nativeFault = "sigsegv" in text ||
            "sigbus" in text ||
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

            // Prefer the exact Java shader signature over generic recovery
            // markers. A recovered report can also contain an old SDL_main.h
            // diagnostic or a silent-death marker; neither negates the core GUI
            // failure that is actually present in this launch's log.
            shaderVersionFailure || coreGuiPipelineFailure -> Cause.SHADER_COMPATIBILITY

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

            hasOutOfMemorySignature(text) -> Cause.OUT_OF_MEMORY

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
        if (hasOutOfMemorySignature(text)) return false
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

        Cause.SHADER_COMPATIBILITY ->
            "Minecraft could not load its core GUI shader/pipeline before the first frame — a " +
                "graphics/renderer compatibility failure, not a heap error or SDL initialization error. " +
                "For MobileGlues on MC 26.3+, Kryon writes the required shader/program compatibility " +
                "setting; if the failure persists, send the full log for the native conversion details."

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
        if (text.length <= maxChars || isAssembledReport(text)) return text
        val headLen = minOf(2400, maxChars.coerceAtLeast(1))
        val framesLen = 3200
        val tailLen = minOf(1200, maxChars / 4)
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
        // Do not replace the complete native stack with a fixed-size window. The
        // section normally ends at Java frames or the next HotSpot section; if its
        // boundary is unclear, retain the old bounded fallback instead of guessing.
        val framesWindow = nativeFramesSection(text)
            ?: text.substring(framesStart, framesEnd).trim()
        return buildString {
            append(text.take(headLen))
            append("\n[... hs_err excerpt: middle omitted ...]\n")
            if (framesWindow.isNotBlank()) {
                append(framesWindow)
                append("\n[... hs_err excerpt: middle omitted ...]\n")
            }
            append(text.takeLast(tailLen))
        }
    }

    /** True for a launcher-assembled report rather than a standalone HotSpot log. */
    fun isAssembledReport(text: String): Boolean =
        "=== Kryon crash context ===" in text ||
            "=== JVM fatal-error log" in text ||
            "=== Minecraft game process stopped unexpectedly ===" in text

    /**
     * Extract the complete `Native frames` section from a HotSpot fatal log.
     * A fixed character window can cut off the frames that identify the exact SDL
     * function. C, interpreted Java, stub and VM frames are all retained up to a
     * known HotSpot section boundary. Unfamiliar formats use the bounded fallback
     * instead of accidentally absorbing memory statistics as frames.
     */
    fun nativeFramesSection(text: String): String? {
        val lines = text.split('\n')
        val start = lines.indexOfFirst { it.trim().startsWith("Native frames:") }
        if (start < 0) return null
        // A real HotSpot section can contain C, j/J, v and V frames. Do not
        // stop at the first interpreted Java frame: that would retain only the
        // native library frame and lose the rest of the stack. A known section
        // boundary is required, and every non-blank line must look like a frame;
        // otherwise use the bounded fallback instead of absorbing memory stats.
        val boundary = (start + 1 until lines.size).firstOrNull { index ->
            isNativeFramesBoundary(lines[index])
        } ?: return null
        val frameLines = lines.subList(start + 1, boundary).filter { it.isNotBlank() }
        val markerHasFrame = ".so" in lines[start] || "+0x" in lines[start]
        if (frameLines.isEmpty()) {
            if (!markerHasFrame) return null
        } else if (frameLines.any { !isNativeFrameLine(it) }) {
            return null
        }

        val section = mutableListOf<String>()
        if (start > 0 && lines[start - 1].trim().removePrefix("# ").trim().startsWith("Current thread")) {
            section += lines[start - 1]
        }
        section += lines[start]
        section += frameLines
        return section.joinToString("\n").trim()
    }

    private fun isNativeFramesBoundary(line: String): Boolean {
        val trimmed = line.trim().removePrefix("# ").trim()
        return trimmed.startsWith("Java frames:") ||
            trimmed.startsWith("---------------") ||
            trimmed.startsWith("siginfo:") ||
            trimmed.startsWith("Registers:") ||
            trimmed.startsWith("Stack:") ||
            trimmed.startsWith("Memory:") ||
            trimmed.startsWith("Hardware:") ||
            trimmed.startsWith("Dynamic libraries:") ||
            trimmed.startsWith("VM Arguments:") ||
            trimmed.startsWith("Command Line:") ||
            trimmed.startsWith("Threads:") ||
            trimmed.startsWith("VM info:") ||
            trimmed.startsWith("vm_info:") ||
            trimmed.startsWith("elapsed time:") ||
            trimmed.startsWith("END.")
    }

    private fun isNativeFrameLine(line: String): Boolean {
        val trimmed = line.trim().removePrefix("# ").trim()
        if (trimmed.isEmpty()) return false
        if (Regex("^(?:0[xX][0-9a-fA-F]+|\\[[^]]+\\])(?:\\s.*)?$").matches(trimmed)) {
            return true
        }
        val parts = trimmed.split(Regex("\\s+"), limit = 2)
        if (parts.size != 2 || parts[0].length != 1 || !parts[0][0].isLetter()) return false
        val rest = parts[1]
        return (rest.contains("[") && rest.contains("]")) ||
            rest.contains("::") ||
            (rest.contains("(") && rest.contains(")")) ||
            rest.contains("+0x") ||
            rest.contains(".so") ||
            rest.contains("java.base@") ||
            rest.startsWith("~")
    }
}
