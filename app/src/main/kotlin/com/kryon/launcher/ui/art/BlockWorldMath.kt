package com.kryon.launcher.ui.art

import kotlin.math.floor
import kotlin.math.sin

/**
 * The pure half of the procedural artwork: seeding and silhouette sampling.
 *
 * Split out from [BlockWorldArt] on purpose. Everything here is arithmetic over `Float`/`Int`, so it
 * runs in a plain JVM unit test - which means the properties that actually matter (a seed that does
 * not change between launches, a silhouette that really is quantised into blocks) are tested
 * against the shipping implementation rather than a copy of it in the test file.
 *
 * The Android draw calls stay in [BlockWorldArt].
 */
object BlockWorldMath {

    /**
     * Stable 32-bit seed from an instance id, FNV-1a.
     *
     * Not `String.hashCode()`: that is not specified to be stable across JVM versions, so an
     * instance's landscape could change underneath a user after an app update. FNV-1a is defined
     * by an explicit multiply/xor, so it is identical everywhere, forever.
     */
    fun seedFor(instanceId: String): Int {
        var h = -2128831035 // FNV-1a 32-bit offset basis
        for (c in instanceId) {
            h = h xor c.code
            h *= 16777619
        }
        return h
    }

    /**
     * One column of the silhouette before quantisation, normalised to [0, 1].
     *
     * Three sines at non-harmonic ratios so the ridge never visibly repeats across a phone-width
     * image, summed and remapped to 0..1 with the lowest one dominating: that gives broad
     * landforms with smaller detail on top, rather than the uniform ripple you get from equal
     * weights.
     *
     * Deliberately **not** `abs()` of the sum. An earlier version rectified the waveform, which
     * turns every zero-crossing into a V - the ridge read as a row of spikes rather than as hills.
     */
    fun heightAt(x: Float, frequency: Float, phase: Float): Float {
        val broad = sin(x * frequency + phase)
        val medium = sin(x * frequency * 2.3f + phase * 1.7f)
        val detail = sin(x * frequency * 5.1f + phase * 0.6f)
        // Weighted sum is in roughly [-1, 1]; remap to [0, 1].
        val sum = broad * 0.72f + medium * 0.21f + detail * 0.07f
        return ((sum + 1f) / 2f).coerceIn(0f, 1f)
    }

    /**
     * The top edge of a ridge at column [x], snapped to a [stepPx] grid.
     *
     * The snap is the entire visual idea: without it the ridge is a smooth curve, and the image
     * stops looking built out of blocks. The snap is done on the *result*, so neighbouring columns
     * that land in the same step band draw at exactly the same height - which is what produces the
     * stair-stepped silhouette.
     */
    fun ridgeTopY(
        x: Float,
        baseline: Float,
        amplitude: Float,
        frequency: Float,
        phase: Float,
        stepPx: Float
    ): Float {
        val h = heightAt(x, frequency, phase)
        // Height 1 is the crest, height 0 sits on the baseline.
        val rawTop = baseline - h * amplitude
        return floor(rawTop / stepPx) * stepPx
    }

    /**
     * Horizontal position of one block in the distant "sky islands" band, in [0, 1).
     *
     * Deterministic in the seed so an instance keeps its own skyline. The golden-ratio step keeps
     * successive islands from clumping into a single mass, which a plain modulo of the seed does.
     */
    fun skyIslandX(index: Int, seed: Int): Float {
        val n = (seed ushr (index * 4)) and 0xFF
        val base = (n / 255f)
        val spread = ((index * 0.61803398875f) % 1f)
        return ((base * 0.62f) + (spread * 0.38f)).coerceIn(0f, 1f)
    }

    /**
     * Vertical position of one sky island as a fraction of the sky height, in [0, 1).
     *
     * Higher islands sit closer to the horizon; the jitter comes from the seed so the band does not
     * read as an evenly spaced row of identical blocks.
     */
    fun skyIslandY(index: Int, seed: Int): Float {
        val n = (seed ushr (index * 3 + 1)) and 0x7F
        val band = 0.10f + 0.20f * index
        return (band + (n / 127f) * 0.16f).coerceIn(0f, 1f)
    }

    /**
     * Size of one sky island in blocks, in [2, 6].
     *
     * Small by design. The islands exist to give the sky a sense of scale and depth; a large one
     * competes with the terrain for attention and makes the composition noisy.
     */
    fun skyIslandBlocks(index: Int, seed: Int): Int {
        val n = (seed ushr (index * 7 + 2)) and 0x03
        return 2 + n
    }

    /**
     * A star sample for the upper sky, in [0, 1). Returns null when this index should not draw.
     *
     * Sparse on purpose: a dense field of stars reads as noise at phone size and draws attention
     * away from the title. Roughly one in six cells draws.
     */
    fun starAt(cellX: Int, cellY: Int, seed: Int): Float? {
        // Hash the cell coordinates with the seed. Integer mixing rather than sine hashing, so the
        // result does not depend on floating-point precision anywhere.
        var h = seed
        h = h xor (cellX * 0x9E3779B1.toInt())
        h = Integer.rotateLeft(h, 13)
        h = h xor (cellY * 0x85EBCA77.toInt())
        h = Integer.rotateLeft(h, 17)
        h *= 0xC2B2AE3D.toInt()
        val v = (h ushr 8) and 0xFFFF
        // Roughly one cell in fourteen draws. The first pass used one in six and the sky read as
        // static rather than as a night sky - at 360dp the difference between an accent and noise
        // is a couple of hundred dots.
        if (v % 14 != 0) return null
        // Brightness in [0.15, 0.85]. Nothing is pure white: a star that competes with the title
        // is a speck of dirt on the screen.
        return 0.15f + ((v % 64) / 64f) * 0.70f
    }
}
