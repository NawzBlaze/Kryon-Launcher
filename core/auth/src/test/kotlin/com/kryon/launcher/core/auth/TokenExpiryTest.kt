package com.kryon.launcher.core.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenExpiryTest {

    @Test
    fun `fresh token is not expiring soon`() {
        assertFalse(TokenExpiry.isExpiringSoon(expiresAtEpochMs = 1_000_000L, nowEpochMs = 100_000L))
        assertFalse(TokenExpiry.isExpired(expiresAtEpochMs = 1_000_000L, nowEpochMs = 100_000L))
        assertEquals(900_000L, TokenExpiry.remainingMs(1_000_000L, 100_000L))
    }

    @Test
    fun `token inside skew window refreshes early`() {
        assertTrue(TokenExpiry.isExpiringSoon(expiresAtEpochMs = 200_000L, nowEpochMs = 150_000L))
        assertFalse(TokenExpiry.isExpired(expiresAtEpochMs = 200_000L, nowEpochMs = 150_000L))
    }

    @Test
    fun `unknown epoch counts as expired`() {
        assertTrue(TokenExpiry.isExpiringSoon(expiresAtEpochMs = 0L, nowEpochMs = 1L))
        assertTrue(TokenExpiry.isExpired(expiresAtEpochMs = 0L, nowEpochMs = 1L))
        assertEquals(0L, TokenExpiry.remainingMs(0L, 1L))
    }
}
