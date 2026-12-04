package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reported failure was "Minecraft JVM Exit (6)" *after* a line proving Java code ran.
 *
 * A raw 6 from JLI_Launch's return value is not proof of LoadJavaVM() failure: the same number
 * comes out of the running VM. These tests pin the attribution rules that decide which one it is,
 * because getting this wrong is exactly how a cosmetic warning gets mislabelled as a root cause.
 */
class LaunchEventTimelineTest {

    @Test
    fun `a 6 from the running VM is not attributed to LoadJavaVM`() {
        val timeline = LaunchEventTimeline("launch-1") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START, "VMLauncher.launchJVM")
        // Java code ran: this is what MioPatcher's line proves happened.
        timeline.mark(LaunchEventTimeline.Stage.EXIT_HOOK, "libexithook reported exit")
        timeline.markExit(6, isSignal = false, origin = "libexithook")

        val attribution = timeline.attribute(exitCode = 6, isSignal = false, jliReturnCode = null)

        assertFalse(
            "exit 6 after Java started must NOT be called a LoadJavaVM failure",
            attribution.impliesLoadJavaVmFailure
        )
        assertTrue(
            "the origin must name the exit hook, not the launcher: ${attribution.origin}",
            attribution.origin.contains("exit hook")
        )
    }

    @Test
    fun `a 6 with no Java-side evidence is attributed to the launcher return path`() {
        val timeline = LaunchEventTimeline("launch-2") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START, "VMLauncher.launchJVM")
        timeline.mark(LaunchEventTimeline.Stage.JLI_RETURNED, "code=6")

        val attribution = timeline.attribute(exitCode = 6, isSignal = false, jliReturnCode = 6)

        assertTrue(
            "only a launcher return with no running-VM evidence matches LoadJavaVM failure",
            attribution.impliesLoadJavaVmFailure
        )
        assertTrue(attribution.origin.contains("JLI_Launch"))
    }

    @Test
    fun `a boot exception is never blamed on the exit code`() {
        val timeline = LaunchEventTimeline("launch-3") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.BOOT_EXCEPTION, "Failed to dlopen libjvm.so")

        val attribution = timeline.attribute(exitCode = -1, isSignal = false, jliReturnCode = null)
        assertFalse(attribution.impliesLoadJavaVmFailure)
        assertTrue(attribution.origin.contains("boot path"))
        assertTrue("the thrown stage must be listed", attribution.stagesSeen.any { it.contains("boot-exception") })
    }

    @Test
    fun `an unmatched code is reported as unattributed rather than guessed`() {
        val timeline = LaunchEventTimeline("launch-4") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START)
        val attribution = timeline.attribute(exitCode = 137, isSignal = true, jliReturnCode = null)
        assertTrue(attribution.origin.startsWith("unattributed"))
        assertFalse(attribution.impliesLoadJavaVmFailure)
    }

    @Test
    fun `stages are ordered and carry elapsed milliseconds`() {
        var now = 0L
        val timeline = LaunchEventTimeline("launch-5") { now }
        timeline.mark(LaunchEventTimeline.Stage.PREPARING)
        now += 250
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START)
        now += 750
        timeline.mark(LaunchEventTimeline.Stage.JLI_RETURNED, "code=6")

        val events = timeline.snapshot()
        assertEquals(3, events.size)
        assertEquals(0L, events[0].atMs)
        assertEquals(250L, events[1].atMs)
        assertEquals(1000L, events[2].atMs)
        assertEquals(LaunchEventTimeline.Stage.JLI_RETURNED, events.last().stage)
        assertTrue(timeline.jvmCallStarted())
        assertTrue(timeline.jliReturned())
    }


    /**
     * Seen in the wild (FoldCraftLauncher logs): the game itself prints its own exit status while
     * the embedding bridge's exit hook reports a different number for the same launch. Recording
     * both verbatim, and labelling the disagreement, is the only way to avoid inventing a cause.
     */
    @Test
    fun `exit hook and JLI return disagreeing is reported as a disagreement`() {
        val timeline = LaunchEventTimeline("launch-8") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START)
        timeline.markExit(6, isSignal = false, origin = "libexithook")
        timeline.mark(LaunchEventTimeline.Stage.JLI_RETURNED, "code=1")

        val attribution = timeline.attribute(exitCode = 6, isSignal = false, jliReturnCode = 1)

        assertTrue(
            "a mismatch must be labelled, not resolved silently: ${attribution.origin}",
            attribution.origin.startsWith("DISAGREEMENT")
        )
        assertTrue("both numbers must appear", attribution.origin.contains("6") && attribution.origin.contains("1"))
        assertFalse(
            "a disagreement is not evidence of LoadJavaVM failure",
            attribution.impliesLoadJavaVmFailure
        )
    }

    @Test
    fun `wrapper launches are documented as changing exit attribution`() {
        val timeline = LaunchEventTimeline("launch-9") { 0L }
        val note = timeline.wrapperNote(usesMioWrapper = true)
        assertTrue(note != null && note.contains("mio.Wrapper"))
        assertTrue(note!!.contains("not a JLI LoadJavaVM failure"))
        assertEquals(null, timeline.wrapperNote(usesMioWrapper = false))
    }

    @Test
    fun `signal exits are recorded as signals, not codes`() {
        val timeline = LaunchEventTimeline("launch-6") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START)
        timeline.markExit(11, isSignal = true, origin = "libexithook")
        val attribution = timeline.attribute(exitCode = 11, isSignal = true, jliReturnCode = null)
        assertTrue("SIGSEGV must stay a signal", attribution.isSignal)
        assertFalse(attribution.impliesLoadJavaVmFailure)
    }

    @Test
    fun `render includes the launch id and every stage`() {
        val timeline = LaunchEventTimeline("launch-7") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.PREPARING, "instance=vanilla")
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START)
        val text = timeline.render()
        assertTrue(text.contains("launch-7"))
        assertTrue(text.contains("preparing"))
        assertTrue(text.contains("jvm-call-start"))
        assertTrue(text.contains("instance=vanilla"))
    }
}
