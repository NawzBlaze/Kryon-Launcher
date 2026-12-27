package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The opt-in performance report: what it says, what it refuses, and the escaping that keeps
 * a player's text from breaking the JSON the server has to parse.
 */
class PerformanceFeedbackTest {

    private fun report(
        note: String = "",
        samples: Int = 240,
        panelHz: Int = 120,
        sustained: Int = 96,
        mods: Int = 24
    ) = PerformanceFeedback.Report(
        appVersion = "1.3.5",
        device = PerformanceFeedback.Device(
            model = "CPH2385",
            manufacturer = "OnePlus",
            android = "14",
            abi = "arm64-v8a",
            cores = 8,
            ramMb = 8192,
            soc = "MT6789",
            gpu = "Mali-G57"
        ),
        profile = PerformanceFeedback.Profile(
            minecraftVersion = "1.21.1",
            loader = "Fabric",
            renderer = "MOBILE_GLUES",
            tier = "BALANCED",
            heapMb = 2048,
            renderScalePercent = 70,
            modCount = mods,
            framePacing = "peak"
        ),
        session = PerformanceFeedback.Session(
            panelHz = panelHz,
            sustainedFps = sustained,
            averageFps = 104,
            worstFps = 41,
            samples = samples,
            drsHitFloor = false,
            durationSeconds = samples,
            maxFpsWritten = panelHz
        ),
        userNote = note
    )

    @Test
    fun `a report needs a real session behind it`() {
        assertTrue(PerformanceFeedback.isWorthSending(report()))
        // A launch that never reached a world must not ask the player for anything.
        assertFalse(PerformanceFeedback.isWorthSending(report(samples = 3)))
        // Unknown panel: the numbers cannot be compared to anything.
        assertFalse(PerformanceFeedback.isWorthSending(report(panelHz = 0)))
    }

    @Test
    fun `the summary compares the session to the panel, not to a guess`() {
        val held = PerformanceFeedback.summary(report(panelHz = 120, sustained = 118))
        assertTrue(held.contains("OnePlus CPH2385"))
        assertTrue(held.contains("118 FPS sustained"))
        assertTrue(held.contains("held the 120 Hz panel"))
        assertTrue(held.contains("MC 1.21.1"))
        assertTrue(held.contains("24 mods"))

        // 96 of 120 is inside the "close enough" band and must not be called a failure.
        assertTrue(PerformanceFeedback.summary(report(panelHz = 120, sustained = 108)).contains("close to the 120 Hz panel"))
        // 42 of 120 is not, and saying so is the point of the report.
        assertTrue(PerformanceFeedback.summary(report(panelHz = 120, sustained = 42)).contains("under the 120 Hz panel"))
        // An unknown device still produces a usable line.
        val anonymous = PerformanceFeedback.Report(appVersion = "1.3.5")
        assertTrue(PerformanceFeedback.summary(anonymous).contains("Unknown device"))
    }

    @Test
    fun `the player's note is carried, trimmed and capped`() {
        val summary = PerformanceFeedback.summary(report(note = "   shaders drop me to 30   "))
        assertTrue(summary.endsWith("shaders drop me to 30"))
        assertFalse("surrounding whitespace is not content", summary.contains("   shaders"))
        val long = PerformanceFeedback.summary(report(note = "x".repeat(1000)))
        assertTrue("a pasted log must not become the report", long.length < 600)
    }

    @Test
    fun `the payload is valid JSON with numbers as numbers`() {
        val json = PerformanceFeedback.toJson(report())
        // Structure: one object, balanced, no trailing comma before the closing brace.
        assertTrue(json.startsWith("{"))
        assertTrue(json.endsWith("}"))
        assertFalse(json.contains(",}"))
        assertEquals("every quote opens and closes", 0, json.count { it == '"' } % 2)
        // Fields the team actually charts.
        assertTrue(json.contains("\"panelHz\":120"))
        assertTrue(json.contains("\"sustainedFps\":96"))
        assertTrue(json.contains("\"modCount\":24"))
        assertTrue(json.contains("\"drsHitFloor\":false"))
        assertTrue(json.contains("\"schema\":1"))
        assertTrue(json.contains("\"appVersion\":\"1.3.5\""))
        // No field carries an identifier of any kind.
        assertFalse(json.contains("accountId"))
        assertFalse(json.contains("token", ignoreCase = true))
    }

    @Test
    fun `text that would break the payload is escaped`() {
        assertEquals("My \\\"hardcore\\\" world", PerformanceFeedback.escape("My \"hardcore\" world"))
        assertEquals("a\\\\b", PerformanceFeedback.escape("a\\b"))
        assertEquals("line1\\nline2", PerformanceFeedback.escape("line1\nline2"))
        assertEquals("tab\\there", PerformanceFeedback.escape("tab\there"))
        // A control character is illegal raw in JSON and must be escaped.
        assertEquals("bell\\u0007", PerformanceFeedback.escape("bell\u0007"))

        // Text that reaches the payload goes through the same escaping, whoever wrote it:
        // a device model string or a version label can carry anything the OEM felt like.
        val weird = PerformanceFeedback.Report(
            appVersion = "1.3.5 \"beta\"",
            device = PerformanceFeedback.Device(model = "Mi\n11"),
            session = PerformanceFeedback.Session(panelHz = 90, sustainedFps = 88, samples = 60)
        )
        val json = PerformanceFeedback.toJson(weird)
        assertTrue(json.contains("\"appVersion\":\"1.3.5 \\\"beta\\\"\""))
        assertTrue(json.contains("\"model\":\"Mi\\n11\""))
        // No raw newline or tab may appear inside the document, escaped or not.
        assertFalse(json.contains('\n'))
        assertFalse(json.contains('\t'))
    }

    @Test
    fun `the payload is bounded`() {
        val huge = PerformanceFeedback.toJson(report(note = "x".repeat(200_000)))
        assertTrue(
            "the server rejects oversized payloads, so the launcher must not send one",
            huge.length <= PerformanceFeedback.MAX_PAYLOAD_CHARS
        )
    }
}
