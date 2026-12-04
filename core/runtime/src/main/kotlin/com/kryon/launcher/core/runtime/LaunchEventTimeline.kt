package com.kryon.launcher.core.runtime

/**
 * Ordered, timestamped record of one launch, so an exit code can be tied to the exact stage that
 * produced it instead of being guessed at from a generic Java-launcher table.
 *
 * The problem this solves: the user saw "JVM Exit (6)" and the log contained a line proving Java
 * code had already run (MioLibPatcher). A bare 6 taken from `JLI_Launch`'s return value does not
 * prove `LoadJavaVM()` failed — a game that calls `System.exit(6)`, or a VM that fails after
 * starting, produces the same number. Only the sequence of stages distinguishes them, so every
 * transition is recorded with a monotonic clock and the same launch id.
 *
 * Pure JVM, no android.* imports: the ordering and attribution rules are unit-tested.
 */
class LaunchEventTimeline(
    val launchId: String,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    /** Stage names, in the order a normal launch passes through them. */
    enum class Stage(val label: String) {
        PREPARING("preparing"),
        JRE_DLOPEN("jre-dlopen"),
        SURFACE_READY("surface-ready"),
        JVM_CALL_START("jvm-call-start"),
        JLI_RETURNED("jli-returned"),
        EXIT_HOOK("exit-hook"),
        BOOT_EXCEPTION("boot-exception"),
        UNCAUGHT_EXCEPTION("uncaught-exception"),
        FINISHED("finished")
    }

    data class Event(
        val atMs: Long,
        val stage: Stage,
        val detail: String
    )

    private val events = mutableListOf<Event>()
    private val startMs = clockMs()
    /** Most recent exit signal reported by the native exit hook, if any. */
    var lastExitCode: Int? = null
        private set
    var lastExitWasSignal: Boolean = false
        private set

    @Synchronized
    fun mark(stage: Stage, detail: String = ""): Event {
        val event = Event(clockMs() - startMs, stage, detail)
        events += event
        return event
    }

    /** Records what the native exit hook reported. This is the only trustworthy exit source. */
    @Synchronized
    fun markExit(code: Int, isSignal: Boolean, origin: String) {
        lastExitCode = code
        lastExitWasSignal = isSignal
        mark(Stage.EXIT_HOOK, "code=$code isSignal=$isSignal origin=$origin")
    }

    @Synchronized
    fun snapshot(): List<Event> = events.toList()

    /** True once the in-process JLI call has been entered. */
    @Synchronized
    fun jvmCallStarted(): Boolean = events.any { it.stage == Stage.JVM_CALL_START }

    /** True once JLI_Launch returned to the bridge. */
    @Synchronized
    fun jliReturned(): Boolean = events.any { it.stage == Stage.JLI_RETURNED }

    /**
     * What a launch through the wrapper does to exit attribution.
     *
     * When MioLaunchWrapper.jar is present the launcher prepends it to the classpath and sets the
     * main class to `mio.Wrapper`, which then loads the real main class. A failure to load or run
     * the real main class is therefore raised from `mio.Wrapper.main`, and the value the embedding
     * bridge observes is whatever the wrapper/agent path produced - not necessarily the number
     * java.c would have returned. This is why attribution is recorded rather than inferred from
     * the main class name.
     */
    internal fun wrapperNote(usesMioWrapper: Boolean): String? =
        if (usesMioWrapper) {
            "launch goes through mio.Wrapper: the real main class is loaded by the wrapper, so a " +
                "failure there surfaces as a wrapper-level exit, not a JLI LoadJavaVM failure"
        } else null

    /**
     * Attributes an exit code to the stage that produced it, using only recorded evidence.
     *
     * The distinction that matters for the reported bug:
     *  - exit hook fired after JVM_CALL_START and the log shows Java code ran  -> the value came
     *    from inside the running VM (game/main/System.exit or a VM shutdown), *not* LoadJavaVM.
     *  - code came straight from JLI_Launch with no exit-hook event               -> the launcher's
     *    own return path (a genuine pre-main launcher failure such as a missing libjvm.so).
     */
    @Synchronized
    fun attribute(exitCode: Int?, isSignal: Boolean, jliReturnCode: Int?): Attribution {
        val stages = events.map { it.stage }.toSet()
        val exitHookSeen = Stage.EXIT_HOOK in stages
        val returned = Stage.JLI_RETURNED in stages
        val bootFailed = Stage.BOOT_EXCEPTION in stages

        val origin = when {
            exitHookSeen && lastExitCode == exitCode && returned && jliReturnCode?.let { it != exitCode } == true ->
                // Observed in the wild: the game prints its own exit status ("OpenJDK exited with
                // code : 1") while the embedding bridge's hook reports a different number for the
                // same launch. Recording both, with this label, is the only honest thing to do -
                // picking one silently is how a wrong root cause gets invented.
                "DISAGREEMENT: native exit hook reported $exitCode but JLI_Launch returned " +
                    "$jliReturnCode for the same launch; both values are recorded verbatim"
            exitHookSeen && lastExitCode == exitCode ->
                "native exit hook (libexithook/libpojavexec) reported this code from the running VM"
            returned && jliReturnCode == exitCode ->
                "return value of JLI_Launch through VMLauncher.launchJVM"
            bootFailed ->
                "launcher boot path threw before or during the JVM call"
            else ->
                "unattributed: no recorded stage matches this code"
        }

        val impliesLoadJavaVmFailure = when {
            // Only a launcher return with no Java-side evidence at all can be that.
            returned && !exitHookSeen && !bootFailed && jliReturnCode == 6 -> true
            else -> false
        }

        return Attribution(
            exitCode = exitCode,
            isSignal = isSignal,
            origin = origin,
            impliesLoadJavaVmFailure = impliesLoadJavaVmFailure,
            stagesSeen = events.map { "${it.atMs}ms ${it.stage.label}${if (it.detail.isBlank()) "" else " (${it.detail})"}" }
        )
    }

    data class Attribution(
        val exitCode: Int?,
        val isSignal: Boolean,
        val origin: String,
        /** True only when nothing in the launch suggests Java code started. */
        val impliesLoadJavaVmFailure: Boolean,
        val stagesSeen: List<String>
    )

    /** Renders the timeline for a human-readable diagnostics report. */
    @Synchronized
    fun render(): String = buildString {
        appendLine("Launch id: $launchId")
        appendLine("Stage timeline (ms since launch start):")
        if (events.isEmpty()) appendLine("  (no events recorded)")
        events.forEach { event ->
            val detail = if (event.detail.isBlank()) "" else " — ${event.detail}"
            appendLine("  [${event.atMs.toString().padStart(6)}] ${event.stage.label}$detail")
        }
    }
}
