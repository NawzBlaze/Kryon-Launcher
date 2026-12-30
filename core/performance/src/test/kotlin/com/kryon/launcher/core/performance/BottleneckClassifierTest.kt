package com.kryon.launcher.core.performance

import com.kryon.launcher.core.performance.BottleneckClassifier.Bottleneck
import com.kryon.launcher.core.performance.BottleneckClassifier.Measurement
import org.junit.Assert.assertEquals
import org.junit.Test

class BottleneckClassifierTest {

    private fun m(scale: Int, fps: Int, rd: Int) = Measurement(scale, fps, rd)

    @Test
    fun `frame time that tracks pixels is gpu bound`() {
        // 60% -> 45% is a 44% pixel cut; frame time fell 37% (R = 0.86).
        assertEquals(
            Bottleneck.GPU_FILL,
            BottleneckClassifier.classify(m(60, 20, 4), m(45, 32, 4))
        )
        // Symmetric: raising the scale back costs the same frame time again.
        assertEquals(
            Bottleneck.GPU_FILL,
            BottleneckClassifier.classify(m(45, 32, 4), m(60, 20, 4))
        )
    }

    @Test
    fun `frame time that ignores pixels is cpu bound`() {
        // The V2031 shape: same 44% pixel cut, FPS 20 -> 21 (R = 0.11).
        assertEquals(
            Bottleneck.CPU_SIM,
            BottleneckClassifier.classify(m(60, 20, 4), m(45, 21, 4))
        )
        // Getting *slower* after a cut is also cuts-don't-help evidence.
        assertEquals(
            Bottleneck.CPU_SIM,
            BottleneckClassifier.classify(m(60, 30, 4), m(45, 27, 4))
        )
    }

    @Test
    fun `partial response is mixed`() {
        // 20 -> 25 FPS on the same cut: R = 0.46, between the two verdicts.
        assertEquals(
            Bottleneck.MIXED,
            BottleneckClassifier.classify(m(60, 20, 4), m(45, 25, 4))
        )
    }

    @Test
    fun `combined cuts that buy nothing prove cpu bound`() {
        // The ladder cuts scale AND render distance together; when even that
        // pair bought zero frame time, neither lever is the wall. (The exact
        // pair the ladder integration test produces at 55%/6 -> 47%/5.)
        assertEquals(
            Bottleneck.CPU_SIM,
            BottleneckClassifier.classify(m(55, 31, 6), m(47, 31, 5))
        )
    }

    @Test
    fun `combined cuts that help stay unknown`() {
        // Improvement after both levers moved cannot say which one worked —
        // claiming GPU_FILL here would be inventing evidence.
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(m(55, 24, 6), m(39, 44, 4))
        )
        // Both levers raised: equally confounded, equally silent.
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(m(45, 40, 4), m(55, 25, 6))
        )
    }

    @Test
    fun `thin evidence never guesses`() {
        // First measurement ever.
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(null, m(45, 30, 4))
        )
        // Same scale: no pixel change, no signal.
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(m(47, 31, 5), m(47, 30, 5))
        )
        // An 8-point step at high scales changes pixels by only ~11%.
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(m(95, 30, 4), m(100, 29, 4))
        )
        // Broken readings.
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(m(60, 0, 4), m(45, 30, 4))
        )
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(m(60, 20, 4), m(45, 0, 4))
        )
    }

    @Test
    fun `panel capped readings carry no cost signal`() {
        // At the 60 Hz ceiling the FPS cannot rise however cheap pixels get,
        // so a flat response there would fake a CPU verdict.
        assertEquals(
            Bottleneck.UNKNOWN,
            BottleneckClassifier.classify(m(60, 60, 4), m(45, 55, 4), panelHz = 60)
        )
        // The same shape without a known panel is judged on its face:
        // raising scale 45% -> 60% barely dented FPS (R = 0.12) — the pixels
        // were never the cost, CPU-side evidence.
        assertEquals(
            Bottleneck.CPU_SIM,
            BottleneckClassifier.classify(m(45, 60, 4), m(60, 55, 4))
        )
    }
}
