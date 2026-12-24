package com.kryon.launcher.core.model

import java.io.IOException

/**
 * Blocking retry helper for launcher downloads.
 *
 * Real-world installs on mobile networks fail constantly with one-shot requests:
 * connect timeouts mid-manifest, CDN resets halfway through a 3890-object asset
 * batch, HTTP 429/5xx bursts. Every install path in `core:installer` and
 * `core:runtime` therefore wraps its single-attempt body in [retrying] with
 * exponential backoff.
 *
 * Only [IOException]s are retried (OkHttp throws IOException subclasses for
 * connect/read/redirect failures). Callers convert retryable HTTP statuses
 * (429/5xx) into [IOException] so a flaky CDN is retried, while permanent
 * errors (404, SHA pin mismatch on signed artifacts, bad JSON) still fail fast
 * as non-IOExceptions.
 */
object NetworkRetry {

    /** Total attempts including the first one. */
    const val DEFAULT_ATTEMPTS = 3

    private const val DEFAULT_BASE_DELAY_MS = 800L

    /**
     * Runs [block] up to [attempts] times, sleeping per [RetryPolicy] between
     * tries (800 ms, 1600 ms, 3200 ms …, capped at 8 s with jitter).
     * Non-retryable throwables abort immediately.
     *
     * Must be called from a worker thread (all call sites run on Dispatchers.IO);
     * the sleeps are deliberate so a flaky network can recover between attempts.
     */
    fun <T> retrying(
        attempts: Int = DEFAULT_ATTEMPTS,
        baseDelayMs: Long = DEFAULT_BASE_DELAY_MS,
        policy: RetryPolicy = RetryPolicy(
            maxAttempts = attempts.coerceAtLeast(1),
            baseDelayMs = baseDelayMs
        ),
        shouldRetry: (Throwable) -> Boolean = ::isRetryable,
        block: (attempt: Int) -> T
    ): T {
        val maxAttempts = attempts.coerceAtLeast(1)
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            try {
                return block(attempt)
            } catch (err: Throwable) {
                lastError = err
                if (attempt >= maxAttempts || !shouldRetry(err)) throw err
                runCatching { Thread.sleep(policy.delayFor(attempt)) }
            }
        }
        throw lastError ?: IOException("Operation failed after $maxAttempts attempts")
    }

    /** Transient transport failures worth retrying: timeouts, resets, DNS blips. */
    fun isRetryable(err: Throwable): Boolean = err is IOException
}
