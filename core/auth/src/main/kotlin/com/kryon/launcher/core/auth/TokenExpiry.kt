package com.kryon.launcher.core.auth

/**
 * Kryon 1.0 wave 2 — token expiry policy, extracted from the inline check
 * in `AccountRepository.ensureFreshToken`.
 *
 * Microsoft access tokens live ~1 hour; refreshing at the exact expiry
 * second races the game's own token use and can produce a mid-launch
 * re-authentication. The policy refreshes a token when it is unknown
 * (epoch 0 — legacy accounts), already expired, or inside a safety skew
 * (default 60 s) before expiry. Pure epoch math, unit-tested.
 */
object TokenExpiry {

    /** Refresh window before expiry, in milliseconds. */
    const val DEFAULT_SKEW_MS = 60_000L

    /** True when the token is missing/unknown, expired, or expiring within [skewMs]. */
    fun isExpiringSoon(
        expiresAtEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis(),
        skewMs: Long = DEFAULT_SKEW_MS
    ): Boolean = expiresAtEpochMs <= 0L || nowEpochMs >= expiresAtEpochMs - skewMs

    /** True when the token has already expired (unknown epoch counts as expired). */
    fun isExpired(
        expiresAtEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean = expiresAtEpochMs <= 0L || nowEpochMs >= expiresAtEpochMs

    /** Milliseconds until expiry; <= 0 when expired or unknown. */
    fun remainingMs(
        expiresAtEpochMs: Long,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Long = (expiresAtEpochMs - nowEpochMs).coerceAtLeast(0L)
}
