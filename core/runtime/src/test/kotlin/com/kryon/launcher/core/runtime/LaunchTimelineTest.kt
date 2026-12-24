package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchTimelineTest {

    @Test
    fun `elapsed between stamped phases`() {
        val timeline = LaunchTimeline()
        timeline.mark(LaunchPhase.LAUNCH_REQUESTED, atMs = 1_000)
        timeline.mark(LaunchPhase.JVM_STARTING, atMs = 19_000)
        assertEquals(18_000L, timeline.elapsedMs(LaunchPhase.LAUNCH_REQUESTED, LaunchPhase.JVM_STARTING))
        assertNull(timeline.elapsedMs(LaunchPhase.JVM_STARTING, LaunchPhase.FIRST_FRAME))
    }

    @Test
    fun `summary is empty until two phases are stamped`() {
        val timeline = LaunchTimeline()
        timeline.mark(LaunchPhase.LAUNCH_REQUESTED, atMs = 0)
        assertEquals("", timeline.summary())
    }

    @Test
    fun `summary reports per-phase seconds and total`() {
        val timeline = LaunchTimeline()
        timeline.mark(LaunchPhase.LAUNCH_REQUESTED, atMs = 0)
        timeline.mark(LaunchPhase.PREPARING, atMs = 1_200)
        timeline.mark(LaunchPhase.JVM_STARTING, atMs = 19_600)
        timeline.mark(LaunchPhase.FIRST_FRAME, atMs = 61_700)
        val summary = timeline.summary()
        assertTrue(summary.startsWith("launch: "))
        assertTrue(summary.contains("(total 61.7s)"))
        assertEquals(61_700L, timeline.totalElapsedMs())
    }

    @Test
    fun `snapshot returns phases in enum order regardless of stamp order`() {
        val timeline = LaunchTimeline()
        timeline.mark(LaunchPhase.FIRST_FRAME, atMs = 5_000)
        timeline.mark(LaunchPhase.LAUNCH_REQUESTED, atMs = 0)
        assertEquals(
            listOf(LaunchPhase.LAUNCH_REQUESTED, LaunchPhase.FIRST_FRAME),
            timeline.snapshot().map { it.first }
        )
    }
}
