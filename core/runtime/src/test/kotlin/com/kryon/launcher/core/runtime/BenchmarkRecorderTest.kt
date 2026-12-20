package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkRecorderTest {

    @Test
    fun `recorder needs a full duration before producing JSON`() {
        val recorder = BenchmarkRecorder(durationSeconds = 3)
        recorder.addSample(60)
        recorder.addSample(58)
        assertFalse(recorder.isFinished)
        assertNull(recorder.toJson(device = emptyMap(), settings = emptyMap()))

        recorder.addSample(55)
        assertTrue(recorder.isFinished)
        assertNotNull(recorder.toJson(device = emptyMap(), settings = emptyMap()))
    }

    @Test
    fun `stats compute average minimum and nearest-rank p1 over per-second samples`() {
        //60 samples:59×60 FPS + one12 FPS stutter second.
        val samples = List(59) { 60 } + 12
        assertEquals(59.2, BenchmarkStats.average(samples), 0.001)
        assertEquals(12, BenchmarkStats.minimum(samples))
        // Nearest-rank ceil(0.01×60)=1 → the worst second.
        assertEquals(12, BenchmarkStats.p1Low(samples))

        val flat = List(60) { 45 }
        assertEquals(45.0, BenchmarkStats.average(flat), 0.001)
        assertEquals(45, BenchmarkStats.p1Low(flat))
    }

    @Test
    fun `json carries stats samples settings hash and device block`() {
        val recorder = BenchmarkRecorder(durationSeconds = 5)
        listOf(60, 61, 59, 40, 62).forEach(recorder::addSample)
        val json = recorder.toJson(
            device = mapOf("model" to "Redmi 9A", "api" to "29"),
            settings = mapOf("renderer" to "nggl4es", "scale" to "75")
        )!!

        assertTrue(json.contains("\"schema\": \"kryon-benchmark-v1\""))
        assertTrue(json.contains("\"avgFps\": 56.4"))
        assertTrue(json.contains("\"minFps\": 40"))
        assertTrue(json.contains("\"p1LowFps\": 40"))
        assertTrue(json.contains("\"samplesPerSecond\": [60, 61, 59, 40, 62]"))
        assertTrue(json.contains("\"model\": \"Redmi 9A\""))
        assertTrue(json.contains("\"renderer\": \"nggl4es\""))
        assertTrue(json.contains("\"settingsHash\": \""))
        // The hash must be stable across runs with identical settings.
        assertEquals(
            BenchmarkStats.settingsHash("renderer=nggl4es|scale=75"),
            BenchmarkStats.settingsHash("renderer=nggl4es|scale=75")
        )
        assertTrue(BenchmarkStats.settingsHash("a").length == 16)
    }

    @Test
    fun `json escapes quotes and control characters in device strings`() {
        val recorder = BenchmarkRecorder(durationSeconds = 1)
        recorder.addSample(30)
        val json = recorder.toJson(
            device = mapOf("model" to "Weird \"Phone\"\nName"),
            settings = emptyMap()
        )!!
        assertTrue(json.contains("Weird \\\"Phone\\\"\\nName"))
    }

    @Test
    fun `negative fps samples clamp to zero`() {
        val recorder = BenchmarkRecorder(durationSeconds = 2)
        recorder.addSample(-5)
        recorder.addSample(0)
        assertEquals(listOf(0, 0), recorder.samples)
    }
}
