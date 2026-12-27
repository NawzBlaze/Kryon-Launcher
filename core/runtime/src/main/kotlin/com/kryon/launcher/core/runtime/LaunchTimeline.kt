package com.kryon.launcher.core.runtime

/**
 * Kryon 1.0 — launch phase timeline.
 *
 * "Tap Play → first frame" used to be one opaque wait of 30–90 s. Every
 * slow launch report since then ("Starting JVM takes forever", "world
 * creation hangs") has needed the same answer: *which* phase ate the time?
 * This recorder stamps the five launch phases on a monotonic clock and
 * formats a one-line breakdown for the boot log, so the next field report
 * arrives with its diagnosis attached instead of a guess.
 *
 * Pure Kotlin and thread-safe (the JVM thread and the UI thread stamp
 * different phases). No Android types, no I/O — formatting is pure, so
 * the breakdown is unit-tested on the JVM.
 */
enum class LaunchPhase {
    /** User tapped Play. */
    LAUNCH_REQUESTED,
    /** Instance files, JRE and renderer packs verified/extracted. */
    PREPARING,
    /** JVM process spawned. */
    JVM_STARTING,
    /** First rendered frame on the game surface. */
    FIRST_FRAME,
    /**
     * The player entered a world ("Preparing spawn area"/"Time elapsed" in the log).
     *
     * Separate from FIRST_FRAME on purpose: the distance between the two is the
     * main-menu + world-generation time, and it is the number that decides whether a
     * launch *feels* slow even when the JVM itself started quickly.
     */
    WORLD_JOINED,
    /** Game session reported running. */
    GAME_RUNNING
}

class LaunchTimeline {

    private val lock = Any()
    private val marksMs = LinkedHashMap<LaunchPhase, Long>()

    fun mark(phase: LaunchPhase, atMs: Long = System.currentTimeMillis()) {
        synchronized(lock) { marksMs[phase] = atMs }
    }

    fun elapsedMs(from: LaunchPhase, to: LaunchPhase): Long? = synchronized(lock) {
        val a = marksMs[from] ?: return@synchronized null
        val b = marksMs[to] ?: return@synchronized null
        (b - a).coerceAtLeast(0L)
    }

    fun totalElapsedMs(): Long? = synchronized(lock) {
        val first = marksMs.values.minOrNull() ?: return@synchronized null
        val last = marksMs.values.maxOrNull() ?: return@synchronized null
        (last - first).coerceAtLeast(0L)
    }

    /** All marks, in phase order, for diagnostics dumps. */
    fun snapshot(): List<Pair<LaunchPhase, Long>> = synchronized(lock) {
        LaunchPhase.entries.mapNotNull { phase -> marksMs[phase]?.let { phase to it } }
    }

    /**
     * One-line breakdown, e.g.
     * `launch: requested→preparing 1.2s, preparing→jvm 18.4s, jvm→first-frame 42.1s (total 61.7s)`.
     * Empty until at least two phases are stamped. Contains no paths or
     * tokens — safe to write to the shareable boot log verbatim.
     */
    fun summary(): String = synchronized(lock) {
        val ordered = LaunchPhase.entries.mapNotNull { phase ->
            marksMs[phase]?.let { phase to it }
        }
        if (ordered.size < 2) return@synchronized ""
        val parts = ordered.zipWithNext { (aPhase, aMs), (bPhase, bMs) ->
            "${aPhase.name.lowercase().replace('_', '-')}→${bPhase.name.lowercase().replace('_', '-')}" +
                " ${(bMs - aMs).coerceAtLeast(0L) / 1000.0}"
        }
        "launch: ${parts.joinToString(", ")} (total ${(ordered.last().second - ordered.first().second).coerceAtLeast(0L) / 1000.0}s)"
    }
}
