package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class QualityAutoPickTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `headroom raises scale and render distance one step`() {
        val start = QualityAutoPick.State.of(scalePercent = 55, renderDistance = 6)
        val result = QualityAutoPick.fold(start, averageFps = 47)

        assertEquals(QualityAutoPick.Action.STEP_UP, result.action)
        assertEquals(63, result.state.scalePercent)
        assertEquals(7, result.state.renderDistance)
        assertEquals(1, result.state.step)
    }

    @Test
    fun `a single slow session only counts a strike`() {
        val start = QualityAutoPick.State.of(scalePercent = 55, renderDistance = 6)
        val first = QualityAutoPick.fold(start, averageFps = 18)

        assertEquals(QualityAutoPick.Action.HOLD, first.action)
        assertEquals(1, first.state.lowStreak)
        assertEquals(55, first.state.scalePercent)

        val second = QualityAutoPick.fold(first.state, averageFps = 19)
        assertEquals(QualityAutoPick.Action.STEP_DOWN, second.action)
        assertEquals(47, second.state.scalePercent)
        assertEquals(5, second.state.renderDistance)
        assertEquals(0, second.state.lowStreak)
    }

    @Test
    fun `mid band holds without touching the tuning`() {
        val start = QualityAutoPick.State.of(scalePercent = 55, renderDistance = 6)
        val result = QualityAutoPick.fold(start, averageFps = 33)

        assertEquals(QualityAutoPick.Action.HOLD, result.action)
        assertEquals(55, result.state.scalePercent)
        assertEquals(6, result.state.renderDistance)
        assertEquals(0, result.state.lowStreak)
    }

    @Test
    fun `raise followed by a drop locks that ceiling so the ladder cannot ping-pong`() {
        val start = QualityAutoPick.State.of(scalePercent = 55, renderDistance = 6)
        val raised = QualityAutoPick.fold(start, averageFps = 45).state
        assertEquals(63, raised.scalePercent)

        val slow1 = QualityAutoPick.fold(raised, averageFps = 15)
        val dropped = QualityAutoPick.fold(slow1.state, averageFps = 16)
        assertEquals(QualityAutoPick.Action.STEP_DOWN, dropped.action)
        assertEquals(55, dropped.state.scalePercent)
        assertEquals(0, dropped.state.step)
        assertEquals(0, dropped.state.maxStep)

        // Even a great session may not walk back into the setting that failed.
        val fast = QualityAutoPick.fold(dropped.state, averageFps = 60)
        assertEquals(QualityAutoPick.Action.HOLD, fast.action)
        assertEquals(55, fast.state.scalePercent)
    }

    @Test
    fun `clamps keep the ladder inside playable bounds`() {
        var state = QualityAutoPick.State.of(scalePercent = QualityAutoPick.MAX_SCALE, renderDistance = QualityAutoPick.MAX_RD)
        repeat(4) { state = QualityAutoPick.fold(state, averageFps = 90).state }
        assertEquals(QualityAutoPick.MAX_SCALE, state.scalePercent)
        assertEquals(QualityAutoPick.MAX_RD, state.renderDistance)
        assertEquals(QualityAutoPick.MAX_STEP, state.step)

        state = QualityAutoPick.State.of(scalePercent = QualityAutoPick.MIN_SCALE, renderDistance = QualityAutoPick.MIN_RD)
        repeat(6) {
            state = QualityAutoPick.fold(state, averageFps = 5).state
            state = QualityAutoPick.fold(state, averageFps = 5).state
        }
        assertEquals(QualityAutoPick.MIN_SCALE, state.scalePercent)
        assertEquals(QualityAutoPick.MIN_RD, state.renderDistance)
        assertEquals(QualityAutoPick.MIN_STEP, state.step)
    }

    @Test
    fun `state file round-trips and a missing file reads as null`() {
        val dir = tempFolder.newFolder("ladder")

        assertNull(QualityAutoPick.readState(dir))
        assertNull(QualityAutoPick.pendingTuning(dir, scalePercent = 55, renderDistance = 6))

        val state = QualityAutoPick.State(
            scalePercent = 63,
            renderDistance = 7,
            step = 1,
            lowStreak = 1,
            maxStep = 2,
            measurements = 2,
            lastAction = "up"
        )
        assertTrue(QualityAutoPick.writeState(dir, state))
        assertEquals(state, QualityAutoPick.readState(dir))
    }

    @Test
    fun `pending tuning only reports a real change`() {
        val dir = tempFolder.newFolder("pending")
        QualityAutoPick.writeState(dir, QualityAutoPick.State.of(scalePercent = 47, renderDistance = 5))

        val pending = QualityAutoPick.pendingTuning(dir, scalePercent = 55, renderDistance = 6)
        assertNotNull(pending)
        assertEquals(47, pending!!.scalePercent)

        assertNull(QualityAutoPick.pendingTuning(dir, scalePercent = 47, renderDistance = 5))
    }

    @Test
    fun `garbage file is ignored instead of crashing the launch`() {
        val dir = tempFolder.newFolder("garbage")
        File(dir, QualityAutoPick.FILE_NAME).writeText("not a ladder\n\u0000\u0001")

        assertNull(QualityAutoPick.readState(dir))
    }

    @Test
    fun `ladder stops measuring once it has settled`() {
        var state = QualityAutoPick.State.of(scalePercent = 55, renderDistance = 6)
        assertTrue(state.wantsAnotherMeasurement)

        repeat(QualityAutoPick.MAX_MEASUREMENTS) {
            state = QualityAutoPick.fold(state, averageFps = 33).state
        }
        assertFalse(state.wantsAnotherMeasurement)
        assertEquals(QualityAutoPick.MAX_MEASUREMENTS, state.measurements)
    }
}
