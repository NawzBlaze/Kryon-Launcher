package com.kryon.launcher.core.runtime

/**
 * Turns a native crash dump into the one fact that actually locates the fault: **which library was
 * executing**.
 *
 * The launcher already reports that a launch ended in a signal. That is not enough to act on: a
 * SIGABRT delivered inside `libc.so`'s `abort()` says nothing about who called it. The frame list
 * does, as long as it is read in order and the system frames in front of it are skipped — a crash
 * in `libmobileglues.so` is a very different bug from a crash in the JRE's `libjvm.so`.
 *
 * Two deliberate constraints:
 *
 *  - **Only basenames are kept.** Tombstone frames carry absolute paths such as
 *    `/data/user/0/<pkg>/files/instances/<instance>/...`. An instance name is user data, so the
 *    full path is used to classify a frame and then thrown away. Nothing that reaches the report
 *    can contain a directory the user named.
 *  - **No attribution without evidence.** If every frame is a system library, or no dump was
 *    captured at all, [Result.firstEngineFrame] stays null and [render] says so. Guessing a library
 *    from an unrelated log line would send the next investigation in the wrong direction, which is
 *    exactly what this digest exists to prevent.
 */
object NativeFaultDigest {

    /** Where a frame came from. Drives which frame is worth naming first. */
    enum class Kind(val label: String) {
        /** One of the unpacked engine/JRE native libraries this launcher manages. */
        Engine("engine"),
        /** Part of the bundled Java runtime. */
        Jre("jre"),
        /** Platform library: bionic, libc++, the ART runtime. Not ours to fix. */
        System("system"),
        /** A path that did not match anything known — reported as-is rather than assumed. */
        Unknown("unknown")
    }

    data class Frame(
        /** Position in the dump, 0 = where the signal was delivered. */
        val index: Int,
        /** File name only. Never a directory. */
        val library: String,
        val kind: Kind
    )

    data class Result(
        /** e.g. `6 (SIGABRT)`, or null when the dump did not state one. */
        val signal: String?,
        /** Bionic's abort message — the line that usually explains the trigger. */
        val abortMessage: String?,
        /** Distinct libraries in delivery order. */
        val frames: List<Frame>,
        /** First frame that is ours; null when the fault is entirely in the platform. */
        val firstEngineFrame: Frame?
    ) {
        /** True when the dump points at one of our libraries rather than only at the platform. */
        val locatesFault: Boolean get() = firstEngineFrame != null
    }

    // #00 pc 00000000000f4a6c  /data/.../lib/arm64-v8a/libpojavexec.so (offset 0x1)
    //
    // Two shapes appear in practice and both must match:
    //   tombstone   "      #00 pc 0000000000f4a6c  /data/app/.../lib/arm64-v8a/libc.so"
    //   logcat      "      #00 pc 0000000000000abc  /apex/com.android.runtime/lib64/bionic/libc.so (abort+164)"
    // The path may contain spaces in theory, so the path group is lazy up to an optional " ("
    // suffix rather than greedy to end of line.
    private val FRAME = Regex("""^\s*#(\d+)\s+pc\s+[0-9a-fA-F]+\s+(\S.*?)(?:\s+\(.*)?$""")
    private val SIGNAL = Regex("""signal\s+(\d+)\s+\(([A-Z0-9]+)\)""")
    private val ABORT = Regex("""Abort message:\s*'?(.*?)'?\s*$""")

    private val JRE_MARKERS = listOf("/jre", "/java/", "libjvm.so", "libjli.so", "libjava.so", "libjimage.so")
    private val SYSTEM_MARKERS = listOf("/apex/", "/system/", "/system_ext/", "/vendor/lib")

    /**
     * Every library the engine pack is allowed to contain, plus the renderer names the app can
     * resolve. Taken from the same constant the extractor enforces, so a library that appears in a
     * tombstone but is not on this list is genuinely unexpected rather than merely unlisted.
     */
    private val ENGINE_LIB_NAMES: Set<String> =
        (RendererPackManager.ALLOWED_ENGINE_LIBS + LibraryDiagnostics.OPTIONAL_ENGINE_LIBS +
            listOf("libMG.so", "libgl4es.so")).map { it.lowercase() }.toSet()

    /**
     * Extracts the fault location from a raw dump. Returns null when the text contains nothing
     * that looks like a native crash, so a caller can distinguish "not captured" from
     * "captured and inconclusive".
     */
    fun parse(text: String): Result? {
        if (text.isBlank()) return null

        var signal: String? = null
        var abortMessage: String? = null
        val frames = mutableListOf<Frame>()
        val seen = mutableSetOf<String>()

        for (line in text.lineSequence()) {
            if (signal == null) {
                SIGNAL.find(line)?.let { m ->
                    signal = "${m.groupValues[1]} (${m.groupValues[2]})"
                }
            }
            if (abortMessage == null) {
                ABORT.find(line)?.let { m ->
                    val message = m.groupValues[1].trim()
                    if (message.isNotEmpty()) abortMessage = message
                }
            }
            // Frames are deduplicated by library: a stack that recurses through the same .so would
            // otherwise produce twenty identical entries and hide the one that changed.
            FRAME.find(line)?.let { m ->
                val index = m.groupValues[1].toIntOrNull() ?: return@let
                val path = m.groupValues[2].trim()
                val name = basename(path)
                if (name.isEmpty()) return@let
                if (seen.add(name)) {
                    frames += Frame(index = index, library = name, kind = classify(path, name))
                }
            }
        }

        if (signal == null && abortMessage == null && frames.isEmpty()) return null

        return Result(
            signal = signal,
            abortMessage = abortMessage,
            frames = frames.sortedBy { it.index },
            firstEngineFrame = frames.sortedBy { it.index }.firstOrNull { it.kind == Kind.Engine }
        )
    }

    /**
     * Renders the digest for the report. Written for someone reading a ZIP with no other context,
     * so an absent result explains *why* it is absent instead of leaving a blank heading.
     */
    fun render(result: Result?, captured: Boolean): String = buildString {
        if (result == null) {
            appendLine("No native crash dump was available for this launch.")
            appendLine()
            appendLine(
                if (captured) {
                    "The crash-buffer read returned no usable frames. On a non-debuggable build " +
                        "Android withholds the native crash buffer from apps, so this is expected " +
                        "for a release install and is not a sign that the process died without a " +
                        "signal."
                } else {
                    "The crash buffer was not read for this build. This build is not debuggable, " +
                        "and Android only exposes the native crash buffer to debuggable apps."
                }
            )
            return@buildString
        }

        appendLine("signal: ${result.signal ?: "not stated in the dump"}")
        appendLine("abort message: ${result.abortMessage ?: "not stated in the dump"}")
        appendLine()

        val locating = result.firstEngineFrame
        if (locating != null) {
            appendLine("first launcher-managed frame: #${locating.index} ${locating.library} (${locating.kind.label})")
            appendLine(
                "The signal was delivered while executing ${locating.library}. That names the " +
                    "library to investigate; it does not on its own prove the library is at fault, " +
                    "because a bad pointer may have been passed into it from elsewhere."
            )
        } else {
            appendLine("first launcher-managed frame: none")
            appendLine(
                "Every frame in the dump belongs to the platform, so this dump does not identify a " +
                    "library. The trigger is still unknown; do not treat a system-library frame as " +
                    "the cause."
            )
        }
        appendLine()
        appendLine("distinct libraries in delivery order (file names only, paths intentionally dropped):")
        result.frames.forEach { frame ->
            appendLine("  #${frame.index} ${frame.library} [${frame.kind.label}]")
        }
    }

    private fun basename(path: String): String {
        // "base.apk!/lib/arm64-v8a/libfoo.so" and plain paths both end at the last '/'.
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.substringAfterLast('/').trim()
    }

    private fun classify(path: String, name: String): Kind {
        val p = path.lowercase()
        val n = name.lowercase()
        // Path is checked before name because the same file name exists in more than one place:
        // libc++_shared.so ships inside the engine pack *and* is a platform library. The path is
        // the only thing that says which one the frame belongs to.
        //
        // JRE is checked before system: a crash inside libjvm is a runtime-pack problem, and
        // conflating it with "the platform crashed" would send the next step to the wrong place.
        if (JRE_MARKERS.any { p.contains(it) }) return Kind.Jre
        if (SYSTEM_MARKERS.any { p.contains(it) }) return Kind.System
        if (p.contains("/files/runtimes") || p.contains("native_engine")) return Kind.Engine
        if (n in ENGINE_LIB_NAMES) return Kind.Engine
        return Kind.Unknown
    }
}
