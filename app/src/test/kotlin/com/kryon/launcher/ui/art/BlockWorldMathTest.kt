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
    fun `wave stays inside its documented range`() {
        // The ridge maths assumes roughly [-1, 1]; amplitude is multiplied by this, so an
        // out-of-range value would push a ridge off the top of the image.
        for (i in 0 until 2_000) {
            val v = BlockWorldMath.wave(i.toFloat() * 0.37f, 0.055f, 1.9f)
            assertTrue("wave out of range at $i: $v", v >= -1.001f && v <= 1.001f)
        }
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
}
