package com.kryon.launcher.core.runtime

/**
 * Coalesces a noisy producer's lines into as few UI deliveries as possible.
 *
 * Why this exists (audit A19, 2026-12): every JVM log line reached the game screen through
 * `runOnUiThread`, i.e. **one UI-thread post per line**. One post is nothing; a mod that
 * fails in a loop or a shader pack that prints per-chunk is not — a few thousand lines a
 * second turns into a few thousand runnables queued on the thread that also drives the HUD,
 * and the frame time of the game screen goes with it. The console drawer only needs the
 * text, not the timing, so the lines are buffered and handed over in batches.
 *
 * The invariant that makes it safe is that **exactly one drain is in flight at a time**:
 * [offer] returns `true` for the offer that must post a drain, and `false` while one is
 * already pending, so a flood costs one posted runnable per batch instead of one per line.
 *
 * Thread-safe: the producer is the JVM's logging thread, [drain] runs on the UI thread, and
 * `appendLog` itself is called from both.
 *
 * @param maxPending hard bound on buffered lines. A producer faster than the UI thread must
 *   not be able to grow this without limit; the oldest lines are dropped first, which is also
 *   what the console does when it is full.
 */
class UiLogCoalescer(private val maxPending: Int = 400) {

    init {
        require(maxPending > 0) { "maxPending must be positive" }
    }

    private val lock = Any()
    private val pending = ArrayDeque<String>()
    private var drainInFlight = false

    /** Lines buffered right now. Diagnostics and tests only. */
    val pendingCount: Int get() = synchronized(lock) { pending.size }

    /**
     * Buffer [line]. Returns `true` when the caller must now post exactly one [drain];
     * `false` when a drain is already on its way and this line will ride along with it.
     */
    fun offer(line: String): Boolean = synchronized(lock) {
        if (pending.size >= maxPending) pending.removeFirst()
        pending.addLast(line)
        if (drainInFlight) {
            false
        } else {
            drainInFlight = true
            true
        }
    }

    /**
     * Take everything buffered, oldest first, and allow the next [offer] to post again.
     * Always clears the in-flight flag, even when there is nothing to hand over — otherwise
     * one lost drain would silence the console for the rest of the session.
     */
    fun drain(): List<String> = synchronized(lock) {
        drainInFlight = false
        if (pending.isEmpty()) return emptyList()
        val batch = ArrayList<String>(pending.size)
        batch.addAll(pending)
        pending.clear()
        batch
    }
}
