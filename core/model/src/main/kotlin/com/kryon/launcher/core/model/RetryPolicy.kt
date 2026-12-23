package com.kryon.launcher.core.model

/**
 * Kryon 1.0 wave 2 — retry backoff policy.
 *
 * The old `NetworkRetry` computed `base * 2^(attempt-1)` inline with no cap
 * and no jitter: a long outage made attempts wait 800 ms, 1.6 s, 3.2 s,
 * 6.4 s … and every retry from every download path fired at the same
 * instant, re-hammering a CDN that was already returning 429s. This policy
 * caps the delay (so a retry loop never stalls a user-facing install for
 * minutes) and adds bounded jitter so concurrent retries decorrelate.
 *
 * Pure and deterministic given the jitter seed — unit-tested on the JVM.
 * `NetworkRetry.retrying` delegates to [delayFor] so the policy and the
 * loop can never drift apart.
 */
data class RetryPolicy(
    /** Total attempts including the first one. */
    val maxAttempts: Int = 3,
    /** Delay before the second attempt. */
    val baseDelayMs: Long = 800L,
    /** Hard ceiling for any single delay. */
    val maxDelayMs: Long = 8_000L,
    /** Jitter fraction in [0.0, 1.0]: delay varies by ±jitter × delay. */
    val jitterFraction: Double = 0.25
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be >= 1" }
        require(baseDelayMs >= 0L) { "baseDelayMs must be >= 0" }
        require(maxDelayMs >= baseDelayMs) { "maxDelayMs must be >= baseDelayMs" }
        require(jitterFraction in 0.0..1.0) { "jitterFraction must be in [0, 1]" }
    }

    /**
     * Delay after [failedAttempt] (1-based) before the next try.
     * `base, base×2, base×4, …` capped at [maxDelayMs], then jittered by
     * [jitterFraction] using [jitterSeed] (defaults to a time-based seed;
     * tests pass a fixed seed for determinism).
     */
    fun delayFor(failedAttempt: Int, jitterSeed: Long = System.nanoTime()): Long {
        require(failedAttempt >= 1) { "failedAttempt must be >= 1" }
        val exponent = (failedAttempt - 1).coerceAtMost(30)
        val raw = (baseDelayMs shl exponent).coerceAtMost(maxDelayMs)
        if (jitterFraction == 0.0 || raw <= 0L) return raw
        // Deterministic pseudo-jitter in [-1, 1] from the seed bits.
        val unit = ((jitterSeed ushr 16) and 0xFFFFL) / 65535.0 * 2.0 - 1.0
        val jittered = raw + (raw * jitterFraction * unit).toLong()
        return jittered.coerceIn(0L, maxDelayMs)
    }

    /** True when [failedAttempt] (1-based) may be followed by another try. */
    fun canRetry(failedAttempt: Int): Boolean = failedAttempt < maxAttempts
}
