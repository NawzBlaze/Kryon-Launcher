package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JvmArgMergerAndBenchmarkAnalyzerTest {

    @Test
    fun `dedupe keeps last keyed value and drops exact duplicates`() {
        val merged = JvmArgMerger.dedupe(
            listOf(
                "-Djava.io.tmpdir=/old", "-Xmx1024M", "-XX:+UseG1GC",
                "-Djava.io.tmpdir=/new", "-XX:-UseG1GC", "-XX:+UseG1GC", "-cp", "x.jar"
            )
        )
        assertEquals(
            listOf("-Xmx1024M", "-Djava.io.tmpdir=/new", "-XX:+UseG1GC", "-cp", "x.jar"),
            merged
        )
    }

    @Test
    fun `merge lets custom args win for keyed options`() {
        val merged = JvmArgMerger.merge(
            listOf("-Duser.home=/a", "-Xmx512M"),
            listOf("-Duser.home=/b")
        )
        assertEquals(listOf("-Xmx512M", "-Duser.home=/b"), merged)
    }

    @Test
    fun `smooth run has no recommendation`() {
        val analysis = BenchmarkAnalyzer.analyze(List(60) { 60 })
        assertEquals(BenchmarkVerdict.SMOOTH, analysis.verdict)
        assertNull(analysis.recommendation)
        assertEquals(60, analysis.p95Fps)
        assertEquals(0, analysis.stutterSeconds)
    }

    @Test
    fun `stuttery run is poor and recommends scale first`() {
        val samples = List(30) { 55 } + List(30) { 4 }
        val analysis = BenchmarkAnalyzer.analyze(samples)
        assertEquals(BenchmarkVerdict.POOR, analysis.verdict)
        assertTrue(analysis.stutterSeconds > 0)
        assertTrue(analysis.recommendation!!.contains("scale", ignoreCase = true))
    }

    @Test
    fun `percentile uses nearest rank`() {
        val samples = (1..100).toList()
        assertEquals(5, BenchmarkAnalyzer.percentile(samples, 5))
        assertEquals(95, BenchmarkAnalyzer.percentile(samples, 95))
        assertEquals(0, BenchmarkAnalyzer.percentile(emptyList(), 50))
    }
}
