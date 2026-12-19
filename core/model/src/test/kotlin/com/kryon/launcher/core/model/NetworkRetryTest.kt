package com.kryon.launcher.core.model

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkRetryTest {

    @Test
    fun `returns the first successful attempt without sleeping`() {
        var calls = 0
        val result = NetworkRetry.retrying(baseDelayMs = 1) { attempt ->
            calls = attempt
            "ok-$attempt"
        }
        assertEquals("ok-1", result)
        assertEquals(1, calls)
    }

    @Test
    fun `retries IOExceptions until an attempt succeeds`() {
        var calls = 0
        val result = NetworkRetry.retrying(baseDelayMs = 1) { attempt ->
            calls = attempt
            if (attempt < 3) throw IOException("flaky network (attempt $attempt)")
            "recovered"
        }
        assertEquals("recovered", result)
        assertEquals(3, calls)
    }

    @Test
    fun `gives up after the configured number of attempts`() {
        var calls = 0
        assertThrows(IOException::class.java) {
            NetworkRetry.retrying(attempts = 3, baseDelayMs = 1) { attempt ->
                calls = attempt
                throw IOException("still down")
            }
        }
        assertEquals(3, calls)
    }

    @Test
    fun `non-IOException failures abort immediately without retrying`() {
        var calls = 0
        assertThrows(IllegalStateException::class.java) {
            NetworkRetry.retrying(baseDelayMs = 1) { attempt ->
                calls = attempt
                throw IllegalStateException("HTTP 404 — permanent")
            }
        }
        assertEquals(1, calls)
    }

    @Test
    fun `only IOExceptions are retryable by default`() {
        assertTrue(NetworkRetry.isRetryable(IOException("timeout")))
        assertTrue(!NetworkRetry.isRetryable(IllegalStateException("HTTP 404")))
        assertTrue(!NetworkRetry.isRetryable(IllegalArgumentException("bad json")))
    }
}
