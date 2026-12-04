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
}
