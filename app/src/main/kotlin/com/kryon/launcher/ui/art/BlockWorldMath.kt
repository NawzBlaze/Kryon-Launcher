package com.kryon.launcher.ui.art

import kotlin.math.abs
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
     * One column of the silhouette before quantisation.
     *
     * Two sines at an irrational-ish frequency ratio, so the ridge never visibly repeats across a
     * phone-width image. Returns a value in roughly [-1, 1].
     */
    fun wave(x: Float, frequency: Float, phase: Float): Float =
        sin(x * frequency + phase) * 0.72f +
            sin(x * frequency * 2.3f + phase * 1.7f) * 0.28f

    /**
     * The top edge of a ridge at column [x], snapped to a [stepPx] grid.
     *
     * The snap is the entire visual idea: without it the ridge is a smooth curve, and the image
     * stops looking built out of blocks.
     */
    fun ridgeTopY(
        x: Float,
        baseline: Float,
        amplitude: Float,
        frequency: Float,
        phase: Float,
        stepPx: Float
    ): Float {
        val rawTop = baseline - abs(wave(x, frequency, phase)) * amplitude
        return floor(rawTop / stepPx) * stepPx
    }
}
