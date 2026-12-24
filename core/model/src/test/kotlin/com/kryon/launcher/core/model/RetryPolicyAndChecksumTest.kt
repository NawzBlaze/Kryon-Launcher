package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RetryPolicyAndChecksumTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `retry delay doubles and caps`() {
        val policy = RetryPolicy(maxAttempts = 6, baseDelayMs = 800, maxDelayMs = 8_000, jitterFraction = 0.0)
        assertEquals(800L, policy.delayFor(1))
        assertEquals(1_600L, policy.delayFor(2))
        assertEquals(3_200L, policy.delayFor(3))
        assertEquals(6_400L, policy.delayFor(4))
        assertEquals(8_000L, policy.delayFor(5)) // capped
        assertEquals(8_000L, policy.delayFor(6))
    }

    @Test
    fun `jitter stays within bounds and can retry only before the last attempt`() {
        val policy = RetryPolicy(maxAttempts = 3, baseDelayMs = 1_000, maxDelayMs = 10_000, jitterFraction = 0.25)
        repeat(20) { seed ->
            val delay = policy.delayFor(2, jitterSeed = seed.toLong() * 7919L)
            assertTrue(delay in 1_200L..2_800L) // 2000 +/- 25%
        }
        assertTrue(policy.canRetry(1))
        assertTrue(policy.canRetry(2))
        assertFalse(policy.canRetry(3))
    }

    @Test
    fun `checksum verifies known sha1 and rejects tampering and malformed expected`() {
        val file = File(temp.root, "hello.txt").apply { writeText("hello") }
        // SHA-1 of "hello"
        val expected = "aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d"
        assertTrue(ChecksumVerifier.verifyFile(file, expected, ChecksumVerifier.Algorithm.SHA1))
        assertTrue(ChecksumVerifier.verifyFile(file, expected.uppercase(), ChecksumVerifier.Algorithm.SHA1))
        file.writeText("hello!")
        assertFalse(ChecksumVerifier.verifyFile(file, expected, ChecksumVerifier.Algorithm.SHA1))
        assertFalse(ChecksumVerifier.verifyFile(file, "abc", ChecksumVerifier.Algorithm.SHA1))
        assertFalse(ChecksumVerifier.verifyFile(file, expected, ChecksumVerifier.Algorithm.SHA256))
    }

    @Test
    fun `settings sanitizer clamps ranges and is idempotent`() {
        val bad = InstanceSettings(
            maxMemoryMb = 99_999, resolutionScalePercent = 400, targetFpsCap = 10_000,
            renderDistance = 0, guiScale = 99
        )
        val clean = bad.sanitized()
        assertEquals(3584, clean.maxMemoryMb)
        assertEquals(100, clean.resolutionScalePercent)
        assertEquals(260, clean.targetFpsCap)
        assertEquals(2, clean.renderDistance)
        assertEquals(4, clean.guiScale)
        assertEquals(clean, clean.sanitized())
    }
}
