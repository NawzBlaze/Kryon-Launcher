package com.kryon.launcher.ui.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureNanoTime

/**
 * Tests for the pure half of the procedural artwork generator ([BlockWorldMath]).
 *
 * These matter because the artwork is not decorative-only: it is identity. If the seed were
 * unstable an instance's landscape would change on every launch, and if it were derived from the
 * display name, renaming an instance would silently reshuffle the home screen. Both are
 * correctness bugs that a screenshot review would never catch.
 *
 * [BlockWorldArt.render] itself allocates an Android `Bitmap`, so the draw calls cannot run here;
 * everything up to the draw can, and does, through the same implementation the app ships.
 */
class BlockWorldMathTest {

    @Test
    fun `seed is stable for the same instance id`() {
        assertEquals(BlockWorldMath.seedFor("survival-1"), BlockWorldMath.seedFor("survival-1"))
        assertEquals(BlockWorldMath.seedFor(""), BlockWorldMath.seedFor(""))
    }

    @Test
    fun `different instances get different seeds`() {
        val ids = listOf("survival-1", "vanilla-2", "old-3", "a", "b", "c", "survival-10")
        val seeds = ids.map { BlockWorldMath.seedFor(it) }
        assertEquals("seeds must be unique across instances", ids.size, seeds.toSet().size)
    }

    @Test
    fun `seed depends on the id and not on any display name`() {
        // The property is structural: seedFor takes only the id. This pins the observable
        // consequence - renaming cannot change the seed, but a different id must.
        val id = "instance-abc"
        assertEquals(BlockWorldMath.seedFor(id), BlockWorldMath.seedFor(id))
        assertTrue(BlockWorldMath.seedFor(id) != BlockWorldMath.seedFor("instance-abd"))
    }

    @Test
    fun `seed is well distributed across ids`() {
        val seeds = (1..2_000).map { BlockWorldMath.seedFor("instance-$it") }
        // Bucket the high byte. A poor hash piles everything into a few buckets, and every
        // instance would get the same landscape.
        val buckets = seeds.map { (it ushr 24) and 0xFF }.toSet()
        assertTrue("expected a wide spread of high bytes, got ${buckets.size}", buckets.size > 200)
    }

    @Test
    fun `height stays inside its documented range`() {
        // heightAt is documented as [0, 1] and is multiplied by amplitude, so an out-of-range
        // value would push a ridge off the top of the image or below the baseline.
        for (i in 0 until 2_000) {
            val v = BlockWorldMath.heightAt(i.toFloat() * 0.37f, 0.055f, 1.9f)
            assertTrue("height out of range at $i: $v", v >= 0f && v <= 1f)
        }
    }

    /**
     * Regression: an earlier implementation used `abs()` of the sine sum, which rectifies the
     * waveform and turns every zero-crossing into a V. The ridge rendered as a row of spikes
     * instead of hills. Broad peaks must outnumber sharp reversals.
     */
    @Test
    fun `ridgeline is landforms, not rectified spikes`() {
        var reversals = 0
        var prev = BlockWorldMath.heightAt(0f, 0.055f, 1.9f)
        var prevDelta = 0f
        for (i in 1 until 360) {
            val cur = BlockWorldMath.heightAt(i.toFloat(), 0.055f, 1.9f)
            val delta = cur - prev
            if (prevDelta != 0f && delta != 0f && (delta > 0f) != (prevDelta > 0f)) {
                reversals++
            }
            if (delta != 0f) prevDelta = delta
            prev = cur
        }
        // A rectified wave reverses at every zero-crossing; over 360 columns at this frequency
        // that is well over 40. Broad landforms reverse far less often.
        assertTrue("expected few direction changes, got $reversals", reversals < 40)
    }

    @Test
    fun `ridge top is always quantised to the step grid`() {
        val stepPx = 5f
        for (i in 0 until 500) {
            val top = BlockWorldMath.ridgeTopY(
                x = i.toFloat(),
                baseline = 240f,
                amplitude = 68f,
                frequency = 0.055f,
                phase = 1.9f,
                stepPx = stepPx
            )
            assertEquals(
                "ridge top at x=$i is not a multiple of $stepPx",
                0f,
                top % stepPx,
                0.0001f
            )
        }
    }

    /**
     * Quantising must produce a *small* number of distinct heights - that is what makes the
     * silhouette read as block-built rather than as a smooth curve. This is the property a future
     * "prettier" refactor is most likely to break.
     */
    @Test
    fun `quantised silhouette produces a bounded step count`() {
        val heights = mutableSetOf<Float>()
        for (x in 0 until 360) {
            heights += BlockWorldMath.ridgeTopY(
                x = x.toFloat(),
                baseline = 240f,
                amplitude = 68f,
                frequency = 0.055f,
                phase = 1.9f,
                stepPx = 5f
            )
        }
        assertTrue("expected <= 30 distinct steps, got ${heights.size}", heights.size <= 30)
        assertTrue("expected more than one step, got ${heights.size}", heights.size > 1)
    }

    /**
     * Sampling a phone-width silhouette costs ~360 columns of trigonometry. This is a regression
     * guard against making the generator expensive enough to notice on a 2 GB phone - not a
     * frame-time claim. The ceiling is deliberately far above what this should ever cost.
     */
    @Test
    fun `sampling a phone-width silhouette stays cheap`() {
        fun sampleOneImage() {
            var sum = 0f
            for (x in 0 until 360) {
                sum += BlockWorldMath.ridgeTopY(
                    x = x.toFloat(),
                    baseline = 240f,
                    amplitude = 68f,
                    frequency = 0.055f,
                    phase = 1.9f,
                    stepPx = 5f
                )
            }
            assertTrue(sum.isFinite())
        }

        repeat(50) { sampleOneImage() } // warm the JIT

        val nanos = measureNanoTime { repeat(500) { sampleOneImage() } }
        val perImageMs = (nanos / 500) / 1_000_000.0
        assertTrue(
            "silhouette sampling took %.3f ms per image".format(perImageMs),
            perImageMs < 20.0
        )
    }

    @Test
    fun `sky islands are deterministic and spread across the band`() {
        val seeds = listOf(1, 77, -4021, 9001)
        for (seed in seeds) {
            val xs = (0 until 4).map { BlockWorldMath.skyIslandX(it, seed) }
            // Deterministic: the same seed always produces the same skyline.
            assertEquals(xs, (0 until 4).map { BlockWorldMath.skyIslandX(it, seed) })
            // In range, and not all clustered in one corner - the golden-ratio step exists to
            // stop successive islands piling into a single mass.
            xs.forEach { assertTrue("x in [0,1): $it", it >= 0f && it < 1f) }
            assertTrue("islands must spread, got $xs", (xs.max() - xs.min()) > 0.15f)
        }
    }

    @Test
    fun `sky island height climbs with index and stays in the sky`() {
        val seed = 4242
        val ys = (0 until 4).map { BlockWorldMath.skyIslandY(it, seed) }
        ys.forEach { assertTrue("y in [0,1): $it", it >= 0f && it < 1f) }
        // Later indices sit lower in the frame (closer to the horizon).
        assertTrue("island band must descend, got $ys", ys.zipWithNext().all { (a, b) -> b > a })
    }

    @Test
    fun `sky island size stays small enough not to compete with the terrain`() {
        for (seed in listOf(0, 1, -1, Int.MAX_VALUE, Int.MIN_VALUE)) {
            for (i in 0 until 4) {
                val n = BlockWorldMath.skyIslandBlocks(i, seed)
                assertTrue("block count $n must be in 2..5", n in 2..5)
            }
        }
    }

    @Test
    fun `star field is sparse`() {
        // Count how many cells draw across a phone-sized sky. A dense field reads as static at
        // 360dp, which is what the first pass looked like.
        var drawn = 0
        var total = 0
        for (x in 0 until 40) {
            for (y in 0 until 20) {
                total++
                if (BlockWorldMath.starAt(x, y, 12345) != null) drawn++
            }
        }
        val ratio = drawn.toFloat() / total
        assertTrue("roughly one in fourteen cells should draw, got $drawn/$total", ratio < 0.15f)
        assertTrue("the sky must not be empty, got $drawn/$total", ratio > 0.005f)
    }

    @Test
    fun `star brightness is bounded and never pure white`() {
        for (x in 0 until 30) {
            for (y in 0 until 30) {
                val b = BlockWorldMath.starAt(x, y, 999) ?: continue
                assertTrue("brightness in (0,1): $b", b > 0f && b < 1f)
                assertTrue("no star may be full white: $b", b <= 0.85f)
            }
        }
    }

    @Test
    fun `star field depends on the seed`() {
        val a = (0 until 20).map { BlockWorldMath.starAt(it, 3, 111) }
        val b = (0 until 20).map { BlockWorldMath.starAt(it, 3, 222) }
        assertTrue("two seeds must not produce identical star fields", a != b)
    }
}
