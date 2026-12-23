package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RendererAutoPickTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun instanceDir() = tempFolder.newFolder("instance")

    @Test
    fun `alternative from MobileGlues is always GL4ES`() {
        assertEquals(
            RendererBackend.GL4ES,
            RendererAutoPick.pickAlternative(RendererBackend.MOBILE_GLUES, 2, 0)
        )
    }

    @Test
    fun `GL4ES upgrades to MobileGlues only when the probe proved ES 3_2`() {
        assertEquals(
            RendererBackend.MOBILE_GLUES,
            RendererAutoPick.pickAlternative(RendererBackend.GL4ES, 3, 2)
        )
        assertEquals(
            RendererBackend.MOBILE_GLUES,
            RendererAutoPick.pickAlternative(RendererBackend.NG_GL4ES, 3, 5)
        )
        // ES 3.1 device: MobileGlues would black-screen — no A/B at all.
        assertNull(RendererAutoPick.pickAlternative(RendererBackend.GL4ES, 3, 1))
        // Unknown probe (cache not written yet) — conservative: no A/B.
        assertNull(RendererAutoPick.pickAlternative(RendererBackend.GL4ES, 0, 0))
        // AUTO reaches this only as a resolved id; raw AUTO never flips.
        assertNull(RendererAutoPick.pickAlternative(RendererBackend.AUTO, 3, 2))
    }

    @Test
    fun `flip_pending launches the B leg and done launches the winner`() {
        val dir = instanceDir()
        // Absent file: configured backend untouched.
        assertEquals(RendererBackend.GL4ES, RendererAutoPick.effectiveRenderer(dir, RendererBackend.GL4ES))

        RendererAutoPick.writeFlipPending(dir, RendererBackend.GL4ES, 31, RendererBackend.MOBILE_GLUES)
        assertEquals(
            RendererBackend.MOBILE_GLUES,
            RendererAutoPick.effectiveRenderer(dir, RendererBackend.GL4ES)
        )
        // Flip request never overrides an unrelated configured backend type
        // mismatch — the configured value is only the fallback for bad data.
        assertEquals(null, RendererAutoPick.winnerOrNull(dir))

        RendererAutoPick.writeDone(dir, RendererAutoPick.read(dir)!!, 47, RendererBackend.MOBILE_GLUES)
        assertEquals(
            RendererBackend.MOBILE_GLUES,
            RendererAutoPick.effectiveRenderer(dir, RendererBackend.GL4ES)
        )
        assertEquals(RendererBackend.MOBILE_GLUES, RendererAutoPick.winnerOrNull(dir))
    }

    @Test
    fun `corrupt or foreign file falls back to the configured backend`() {
        val dir = instanceDir()
        RendererAutoPick.fileIn(dir).writeText("garbage without separator\n")
        assertNull(RendererAutoPick.read(dir))
        assertEquals(RendererBackend.GL4ES, RendererAutoPick.effectiveRenderer(dir, RendererBackend.GL4ES))

        RendererAutoPick.fileIn(dir).writeText("phase=flip_pending\nrendererB=NOT_A_BACKEND\n")
        assertEquals(RendererBackend.GL4ES, RendererAutoPick.effectiveRenderer(dir, RendererBackend.GL4ES))
    }

    @Test
    fun `cancel deletes the state so the probe plan applies again`() {
        val dir = instanceDir()
        RendererAutoPick.writeFlipPending(dir, RendererBackend.GL4ES, 30, RendererBackend.MOBILE_GLUES)
        RendererAutoPick.cancel(dir)
        assertFalse(RendererAutoPick.fileIn(dir).exists())
        assertEquals(RendererBackend.NG_GL4ES, RendererAutoPick.effectiveRenderer(dir, RendererBackend.NG_GL4ES))
    }

    @Test
    fun `B wins the A-B only when it beats A by the full 10 percent margin`() {
        // P5 anti-noise margin: the benchmark averages a 1 Hz FPS counter, so a
        // couple of percent is run-to-run noise. Only a real win may flip the file.
        val a = RendererBackend.GL4ES
        val b = RendererBackend.MOBILE_GLUES
        // 50 > 45 * 1.10 = 49.5 → B.
        assertEquals(b, RendererAutoPick.abWinner(45.0, 50.0, a, b))
        // 49 <= 49.5 → noise, keep A.
        assertEquals(a, RendererAutoPick.abWinner(45.0, 49.0, a, b))
        // Exact 10% (44 vs 40) is NOT strictly more than the margin → keep A.
        assertEquals(a, RendererAutoPick.abWinner(40.0, 44.0, a, b))
        // Tie and loss keep A, obviously.
        assertEquals(a, RendererAutoPick.abWinner(42.0, 42.0, a, b))
        assertEquals(a, RendererAutoPick.abWinner(42.0, 30.0, a, b))
    }

    @Test
    fun `the margin constant is exactly 1_10 so the rule is auditable in one place`() {
        assertEquals(1.10, RendererAutoPick.AB_WIN_MARGIN_FACTOR, 0.0)
    }
}
