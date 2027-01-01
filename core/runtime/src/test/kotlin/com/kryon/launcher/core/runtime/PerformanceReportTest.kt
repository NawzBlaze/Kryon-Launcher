package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.performance.LatestSession
import com.kryon.launcher.core.performance.SessionPerformance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceReportTest {

    private fun sampleJson(avg: Double, verdict: String = "POOR") = """
        {
          "schema": "kryon-benchmark-v1",
          "timestampMillis": 1766000000000,
          "durationSeconds": 60,
          "device": { "model": "V2031" },
          "settings": {
            "instanceId": "abc",
            "minecraftVersion": "26.3",
            "renderer": "mobileglues",
            "scalePercent": "55",
            "javaMajor": "21"
          },
          "settingsHash": "deadbeefdeadbeef",
          "stats": {
            "avgFps": $avg,
            "minFps": 9,
            "p1LowFps": 9,
            "p5Fps": 12,
            "p95Fps": 34,
            "stutterSeconds": 4,
            "verdict": "$verdict",
            "samplesPerSecond": [30, 28, 9, 12, 27]
          }
        }
    """.trimIndent()

    @Test
    fun `parses a real benchmark document`() {
        val report = SessionPerformanceReportParser.parse(sampleJson(24.5))
        assertNotNull(report)
        assertEquals(24.5, report!!.averageFps, 0.001)
        assertEquals(9, report.minimumFps)
        assertEquals(34, report.p95Fps)
        assertEquals(4, report.stutterSeconds)
        assertEquals(BenchmarkVerdict.POOR, report.verdict)
        assertEquals("mobileglues", report.renderer)
        assertEquals(55, report.scalePercent)
        assertEquals(1766000000000L, report.recordedAtMillis)
        assertEquals(listOf(30, 28, 9, 12, 27), report.samples)
        assertTrue(report.hasSparkline)
        val snapshot = SessionPerformanceReportParser.snapshot(report)
        assertEquals("mobileglues", snapshot.renderer)
        assertEquals(55, snapshot.scalePercent)
        assertEquals("26.3", snapshot.minecraftVersion)
    }

    @Test
    fun `unreadable or partial documents return null instead of inventing numbers`() {
        assertNull(SessionPerformanceReportParser.parse(""))
        assertNull(SessionPerformanceReportParser.parse("{\"stats\":"))
        assertNull(SessionPerformanceReportParser.parse("""{"schema":"x"}"""))
        // stats without avgFps is not a measurement we can show.
        assertNull(SessionPerformanceReportParser.parse("""{"stats":{"minFps":3}}"""))
    }

    @Test
    fun `a latest gameplay session stays aggregate-only instead of inventing percentiles`() {
        val session = SessionPerformance(
            sustainedFps = 40,
            drsHitFloor = false,
            panelHz = 60,
            measuredAtMs = 2_000,
            averageFps = 42,
            worstFps = 17,
            sampleCount = 3,
            durationSeconds = 3,
            renderer = "mobileglues",
            scalePercent = 55,
            minecraftVersion = "1.21.1"
        )
        val report = SessionPerformanceReportParser.fromLatestSession(
            latest = LatestSession.Record(session)
        )
        assertEquals(42.0, report.averageFps, 0.001)
        assertEquals(17, report.p1LowFps)
        assertEquals(0, report.p95Fps)
        assertEquals(0, report.stutterSeconds)
        assertTrue(report.samples.isEmpty())
        assertTrue(report.partialSession)
        assertEquals(2_000L, report.recordedAtMillis)
        assertEquals("mobileglues", report.renderer)
        assertEquals(55, report.scalePercent)
        assertEquals("1.21.1", report.minecraftVersion)
    }

    @Test
    fun `benchmark snapshots retain the settings that produced the measurement`() {
        val original = SessionPerformanceReportParser.parse(sampleJson(24.5))!!
        val converted = SessionPerformanceReportParser.fromLatestSession(
            LatestSession.Benchmark(SessionPerformanceReportParser.snapshot(original))
        )
        assertEquals(original.averageFps, converted.averageFps, 0.001)
        assertEquals(original.renderer, converted.renderer)
        assertEquals(original.scalePercent, converted.scalePercent)
        assertEquals(original.minecraftVersion, converted.minecraftVersion)
        assertFalse(converted.partialSession)
    }

    @Test
    fun `legacy session records leave measurement settings unknown`() {
        val session = SessionPerformance(
            sustainedFps = 43,
            drsHitFloor = true,
            panelHz = 90,
            measuredAtMs = 5
        )
        val report = SessionPerformanceReportParser.fromLatestSession(LatestSession.Record(session))
        assertEquals(43.0, report.averageFps, 0.001)
        assertEquals("", report.renderer)
        assertEquals(0, report.scalePercent)
        assertEquals("", report.minecraftVersion)
    }

    @Test
    fun `an old benchmark without settings does not invent measurement metadata`() {
        val legacy = SessionPerformanceReportParser.parse(
            """{"stats":{"avgFps":20.0}}"""
        )!!
        val converted = SessionPerformanceReportParser.fromLatestSession(
            LatestSession.Benchmark(SessionPerformanceReportParser.snapshot(legacy))
        )
        assertEquals("", converted.renderer)
        assertEquals(0, converted.scalePercent)
        assertEquals("", converted.minecraftVersion)
    }

    @Test
    fun `missing sodium is always the first lever on a slow run`() {
        val report = SessionPerformanceReportParser.parse(sampleJson(22.0))!!
        val advice = PerformanceAdvisor.advise(
            report, boostInstalled = false, rendererId = "mobileglues", scalePercent = 55, renderDistance = 4
        )
        assertEquals(PerformanceAdvisor.Lever.INSTALL_FPS_BOOST, advice.lever)
        assertTrue(advice.headline.contains("Sodium"))
    }

    @Test
    fun `with sodium installed the renderer becomes the lever on a very slow mall mali run`() {
        val report = SessionPerformanceReportParser.parse(sampleJson(22.0))!!
        val advice = PerformanceAdvisor.advise(
            report, boostInstalled = true, rendererId = "mobileglues", scalePercent = 55, renderDistance = 4
        )
        assertEquals(PerformanceAdvisor.Lever.TRY_OTHER_RENDERER, advice.lever)
    }

    @Test
    fun `scale is the lever when the renderer is already the alternative one`() {
        val report = SessionPerformanceReportParser.parse(sampleJson(22.0))!!
        val advice = PerformanceAdvisor.advise(
            report, boostInstalled = true, rendererId = "ng-gl4es", scalePercent = 100, renderDistance = 4
        )
        assertEquals(PerformanceAdvisor.Lever.LOWER_RENDER_SCALE, advice.lever)
        // The suggestion never goes below the storage floor.
        assertTrue(advice.detail.contains("85%"))
    }

    @Test
    fun `render distance is only suggested after scale is already low`() {
        val report = SessionPerformanceReportParser.parse(sampleJson(38.0))!!
        val advice = PerformanceAdvisor.advise(
            report, boostInstalled = true, rendererId = "ng-gl4es", scalePercent = 50, renderDistance = 8
        )
        assertEquals(PerformanceAdvisor.Lever.LOWER_RENDER_DISTANCE, advice.lever)
    }

    @Test
    fun `a smooth run gets no advice at all`() {
        val report = SessionPerformanceReportParser.parse(sampleJson(58.0, verdict = "SMOOTH"))!!
        val advice = PerformanceAdvisor.advise(
            report, boostInstalled = true, rendererId = "mobileglues", scalePercent = 80, renderDistance = 6
        )
        assertEquals(PerformanceAdvisor.Lever.NONE, advice.lever)
        assertTrue(advice.headline.contains("Smooth"))
    }

    @Test
    fun `a profile that never ran a benchmark is told how to get one`() {
        val advice = PerformanceAdvisor.advise(
            report = null, boostInstalled = true, rendererId = "mobileglues", scalePercent = 75, renderDistance = 6
        )
        assertEquals(PerformanceAdvisor.Lever.NONE, advice.lever)
        assertTrue(advice.headline.contains("No benchmark"))
    }
}
