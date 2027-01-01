package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashReportFormatterTest {

    @Test
    fun `raw jvm log gets identity without changing an existing report`() {
        val raw = "# A fatal error\n# SIGSEGV (0xb)\n# Problematic frame:\n# C [libSDL3.so+0xb699c]"
        val context = listOf(
            "Kryon: 1.3.25 (156)",
            "Instance: Test profile (test-id)",
            "Device: Test Phone | Android 14"
        )
        val formatted = CrashReportFormatter.format(raw, context)
        assertTrue(formatted.startsWith("=== Kryon crash context ==="))
        assertTrue(formatted.contains("Kryon: 1.3.25 (156)"))
        assertTrue(formatted.contains("libSDL3.so+0xb699c"))

        val alreadyIdentified = CrashReportFormatter.format(formatted, context)
        assertEquals(formatted, alreadyIdentified)
    }

    @Test
    fun `long fatal log retains native frames and host tail`() {
        val raw = "# A fatal error\n# SIGSEGV (0xb)\n# Problematic frame:\n" +
            "# C [libSDL3.so+0xb699c]\nCommand Line: " + "x".repeat(5_000) +
            "\nCurrent thread (0x1): JavaThread \"Render thread\"\n" +
            "Native frames: libSDL3.so+0xb699c\n" + "y".repeat(8_000) +
            "\nHardware: Qualcomm SM8250\nEND."
        val formatted = CrashReportFormatter.format(
            raw,
            listOf("Kryon: 1.3.25 (156)", "Device: Test Phone")
        )
        assertTrue(formatted.contains("Native frames: libSDL3.so+0xb699c"))
        assertTrue(formatted.contains("Hardware: Qualcomm SM8250"))
        assertTrue(formatted.contains("middle omitted"))
    }

    @Test
    fun `SDL provenance is kept with the raw fatal report`() {
        val raw = "# A fatal error\n# SIGSEGV (0xb)\n# Problematic frame:\n# C [libSDL3.so+0xb699c]"
        val formatted = CrashReportFormatter.format(
            raw,
            listOf("Kryon: 1.3.26 (157)"),
            listOf("=== SDL3 native library ===\nSHA-256: abc123")
        )
        assertTrue(formatted.contains("=== SDL3 native library ==="))
        assertTrue(formatted.indexOf("=== SDL3 native library ===") < formatted.indexOf("# A fatal error"))
        assertTrue(formatted.contains("libSDL3.so+0xb699c"))
    }

    @Test
    fun `ordinary crash text is only trimmed`() {
        assertEquals("Description: test", CrashReportFormatter.format("  Description: test  "))
    }
}
