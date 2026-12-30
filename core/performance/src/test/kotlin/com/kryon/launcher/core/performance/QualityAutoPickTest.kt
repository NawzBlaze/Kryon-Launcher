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
    fun `a 60 Hz panel does not treat 45 FPS as headroom`() {
        // The old absolute threshold (40) raised the load on a phone whose own budget is
        // 60 FPS. That is the exact path to a profile that sits at 30-50 FPS forever.
        val start = QualityAutoPick.State.of(scalePercent = 60, renderDistance = 4)
        val result = QualityAutoPick.fold(start, averageFps = 45, panelHz = 60)

        assertEquals(QualityAutoPick.Action.HOLD, result.action)
        assertEquals(60, result.state.scalePercent)
        assertEquals(4, result.state.renderDistance)
    }

    @Test
    fun `a 60 Hz panel cuts a session that misses four frames in five`() {
        val start = QualityAutoPick.State.of(scalePercent = 60, renderDistance = 6)
        val first = QualityAutoPick.fold(start, averageFps = 44, panelHz = 60)
        assertEquals(QualityAutoPick.Action.HOLD, first.action) // one strike only
        val second = QualityAutoPick.fold(first.state, averageFps = 46, panelHz = 60)

        assertEquals(QualityAutoPick.Action.STEP_DOWN, second.action)
        assertEquals(52, second.state.scalePercent)
        assertEquals(5, second.state.renderDistance)
    }

    @Test
    fun `a severe miss steps down twice in one window`() {
        // ~20 FPS on a 60 Hz panel (the V2031-class field report): under half the
        // panel is a verdict, not a strike. One benchmark window must land the
        // profile on the floor settings instead of making the player survive
        // four more 60-second measurement sessions to get there.
        val start = QualityAutoPick.State.of(scalePercent = 45, renderDistance = 4)
        val result = QualityAutoPick.fold(start, averageFps = 20, panelHz = 60)

        assertEquals(QualityAutoPick.Action.STEP_DOWN, result.action)
        assertEquals(30, result.state.scalePercent)
        assertEquals(2, result.state.renderDistance)
        assertEquals(-2, result.state.step)
        assertEquals(0, result.state.lowStreak)
    }

    @Test
    fun `thresholds follow the panel rate`() {
        assertEquals(40, QualityAutoPick.stepUpFps(0))
        assertEquals(25, QualityAutoPick.stepDownFps(0))
        assertEquals(57, QualityAutoPick.stepUpFps(60))
        assertEquals(48, QualityAutoPick.stepDownFps(60))
        assertEquals(114, QualityAutoPick.stepUpFps(120))
        assertEquals(96, QualityAutoPick.stepDownFps(120))
    }

    @Test
    fun `120 Hz panel keeps working until it can actually hold the panel`() {
        val start = QualityAutoPick.State.of(scalePercent = 70, renderDistance = 6)
        // 100 FPS on a 120 Hz screen is short of the 114 FPS headroom line: hold, do not raise.
        assertEquals(QualityAutoPick.Action.HOLD, QualityAutoPick.fold(start, 100, 120).action)
        // 118 FPS is headroom.
        assertEquals(QualityAutoPick.Action.STEP_UP, QualityAutoPick.fold(start, 118, 120).action)
    }

    @Test
    fun `floor says out loud that the phone cannot reach the panel`() {
        // Already at the heaviest cut this ladder will make: a second slow window must not
        // step past MIN_STEP, and the card has to name the panel rate instead of "holding".
        val floor = QualityAutoPick.State
            .of(scalePercent = QualityAutoPick.MIN_SCALE, renderDistance = QualityAutoPick.MIN_RD)
            .copy(step = QualityAutoPick.MIN_STEP)

        val result = QualityAutoPick.fold(floor, averageFps = 42, panelHz = 60)
        val line = QualityAutoPick.describe(result, averageFps = 42, panelHz = 60)

        assertEquals(QualityAutoPick.Action.HOLD, result.action)
        assertEquals(QualityAutoPick.MIN_SCALE, result.state.scalePercent)
        assertEquals(QualityAutoPick.MIN_STEP, result.state.step)
        assertTrue(line.contains("does not reach 60 FPS"))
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
