package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The version now has exactly one home (`KryonVersion`), which `app/build.gradle.kts` and
 * the release workflow both parse. These tests pin the shape of what they parse, so a
 * malformed constant fails here instead of in a release build.
 */
class KryonVersionTest {

    @Test
    fun `version name is a plain dotted version with no prefix`() {
        assertTrue(
            "expected MAJOR.MINOR.PATCH, was ${KryonVersion.VERSION_NAME}",
            Regex("""^\d+\.\d+\.\d+$""").matches(KryonVersion.VERSION_NAME)
        )
    }

    @Test
    fun `version code is positive so the store never sees an upgrade to zero`() {
        assertTrue(KryonVersion.VERSION_CODE > 0)
    }

    @Test
    fun `user agent carries the same version the APK reports`() {
        // A mismatch here is what made diagnostics name the wrong build.
        assertEquals("KryonLauncher/${KryonVersion.VERSION_NAME}", KryonVersion.USER_AGENT)
    }
}
