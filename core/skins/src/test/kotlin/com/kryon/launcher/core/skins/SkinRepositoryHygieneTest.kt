package com.kryon.launcher.core.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the [SkinRepository.sanitizeFileName] helper and User-Agent constant.
 *
 * Before the fix, the User-Agent was hardcoded as `KryonLauncher/0.1.0` in two places
 * (resolveElyBySkinUrl and downloadBytes) while every other module used `0.6.0`. Skin
 * filenames were also written from unsanitised usernames, so a username containing `/`
 * or `..` could write outside the skins directory.
 */
class SkinRepositoryHygieneTest {

    @Test
    fun `sanitizeFileName preserves normal usernames unchanged`() {
        assertEquals("Notch", SkinRepository.sanitizeFileName("Notch"))
        assertEquals("jeb_", SkinRepository.sanitizeFileName("jeb_"))
        assertEquals("Player123", SkinRepository.sanitizeFileName("Player123"))
        assertEquals("Dream-X", SkinRepository.sanitizeFileName("Dream-X"))
    }

    @Test
    fun `sanitizeFileName replaces path separators with underscore`() {
        val malicious = "../etc/passwd"
        val sanitized = SkinRepository.sanitizeFileName(malicious)
        assertNotEquals(malicious, sanitized)
        assertTrue("Path separators must be replaced: $sanitized", !sanitized.contains("/"))
        assertTrue("Parent reference must be neutralised: $sanitized", !sanitized.contains(".."))
    }

    @Test
    fun `sanitizeFileName replaces backslash separators`() {
        val sanitized = SkinRepository.sanitizeFileName("..\\..\\windows\\system32")
        assertTrue(!sanitized.contains("\\"))
        assertTrue(!sanitized.contains(".."))
    }

    @Test
    fun `sanitizeFileName replaces shell metacharacters`() {
        val sanitized = SkinRepository.sanitizeFileName("user;rm -rf /")
        assertTrue(!sanitized.contains(";"))
        assertTrue(!sanitized.contains(" "))
    }

    @Test
    fun `sanitizeFileName returns non-empty stem for all-whitespace input`() {
        val sanitized = SkinRepository.sanitizeFileName("   ")
        assertEquals("skin", sanitized)
    }

    @Test
    fun `sanitizeFileName trims leading and trailing dots`() {
        val sanitized = SkinRepository.sanitizeFileName("...hidden...")
        assertEquals("hidden", sanitized)
    }

    @Test
    fun `sanitizeFileName preserves dots inside the stem`() {
        val sanitized = SkinRepository.sanitizeFileName("web_Player.123")
        assertEquals("web_Player.123", sanitized)
    }
}
