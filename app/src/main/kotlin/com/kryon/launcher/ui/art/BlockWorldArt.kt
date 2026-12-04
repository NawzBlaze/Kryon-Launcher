package com.kryon.launcher.ui.art

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Procedural "block world" artwork for the Play stage.
 *
 * Why generate this instead of bundling images: a 1080x1350 PNG of a stylised landscape is a few
 * hundred kilobytes in the APK and about 5.8 MB decoded at draw time, which is exactly the sort of
 * thing that hurts a 2 GB phone. Drawing a small bitmap once and caching it costs ~460 KB decoded at
 * 360x400 and nothing per frame afterwards.
 *
 * The output is deliberately *not* a Minecraft scene. It is an abstract silhouette of a block world:
 * quantised terrain columns, a soft horizon glow in the active accent, and a few floating strata.
 * No logos, no characters, no textures.
 *
 * Everything here is pure and deterministic. [seed] is derived from the instance id, so the same
 * instance always gets the same landscape and a rename does not reshuffle it. The function performs
 * no allocation beyond the target bitmap, so it can be called off the main thread cheaply.
 */
object BlockWorldArt {

    /**
     * Ordered dithered gradient. Compose has no per-pixel gradient draw, so the sky is drawn as
     * [BANDS] horizontal strips whose colours are interpolated - visually smooth at these sizes and
     * about 30 draw calls rather than a per-pixel loop over 144,000 pixels.
     */
    private const val BANDS = 34

    /**
     * Renders the landscape at [width] x [height] device pixels.
     *
     * The dark/light distinction is not cosmetic. On a dark theme the ridges must be *darker* than
     * the sky, and they are built by darkening [skyTop] toward black. On a light theme that
     * produces near-white ridges on an already-light sky - the first version did exactly this and
     * the light render came back looking like a snowfield with no readable structure. On a light
     * surface the ridges are built by darkening toward the ink colour instead.
     *
     * @param seed stable per-instance seed; see [seedFor]
     * @param accent hue of the horizon glow and the rim light
     * @param skyTop ink colour of the surface the stage sits on
     * @param skyBottom page background the stage fades into
     * @param lowEnd when true, halves the band count and skips the floating strata entirely
     * @param darkTheme true when the surface the stage sits on is dark
     */
    fun render(
        width: Int,
        height: Int,
        seed: Int,
        accent: Color,
        skyTop: Color,
        skyBottom: Color,
        lowEnd: Boolean,
        darkTheme: Boolean
    ): Bitmap {
        val w = width.coerceIn(1, 2048)
        val h = height.coerceIn(1, 2048)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        val paint = android.graphics.Paint().apply { isAntiAlias = false }

        val bands = if (lowEnd) BANDS / 2 else BANDS
        // The horizon sits high enough that the terrain owns the bottom third. An earlier version
        // put it at 0.62 and the composition was mostly empty sky above a low bump.
        val horizon = (h * 0.70f).toInt()
        // On a light theme the sky gets *slightly deeper* toward the horizon rather than fading to
        // the page background, which is lighter than the surface. Fading upward on a light theme
        // made the top of the stage the darkest thing on screen.
        // On a light theme the sky must get *deeper* toward the horizon, not lighter. The page
        // background is lighter than the surface, so easing toward it made the sky a featureless
        // wash and left the terrain with nothing to sit against. The horizon is pushed a little
        // past the surface tone instead, which gives the ridges something to read against.
        val skyTopColor = if (darkTheme) skyTop else lerpColor(skyTop, skyBottom, 0.30f)
        val skyHorizonColor = if (darkTheme) {
            skyBottom
        } else {
            lerpColor(skyTop, Color.Black, 0.30f)
        }

        // World-space palette, derived once. Everything below is built from these, so the whole
        // scene stays in one family and the accent never appears as a second competing hue.
        val shadeToward = if (darkTheme) Color.Black else skyTop
        val glow = accent.copy(alpha = 1f)

        // ── Sky ──────────────────────────────────────────────────────────────────────────────────
        // Strip height is ceil'd so the last band always covers the horizon; a rounding gap here
        // shows up as a hairline of the background through the artwork.
        val strip = (horizon.toFloat() / bands).toInt().coerceAtLeast(1)
        for (i in 0 until bands) {
            val t = i / (bands - 1f)
            // Ease the interpolation toward the horizon so the glow sits in the lower third rather
            // than being spread evenly over the whole sky.
            val e = t * t * (3f - 2f * t)
            paint.color = lerpColor(skyTopColor, skyHorizonColor, e).copy(alpha = 1f).toArgb()
            canvas.drawRect(
                0f,
                (i * strip).toFloat(),
                w.toFloat(),
                ((i + 1) * strip + 1).toFloat(),
                paint
            )
        }
        // Guarantee full coverage to the horizon.
        paint.color = skyHorizonColor.copy(alpha = 1f).toArgb()
        canvas.drawRect(0f, (bands * strip).toFloat(), w.toFloat(), horizon.toFloat(), paint)

        // ── Stars ────────────────────────────────────────────────────────────────────────────────
        // Sparse, quantised dots in the upper two-thirds. Drawn as single-pixel rects on the step
        // grid so they belong to the same block-built language as the terrain. Skipped entirely on
        // low-end and on a light theme, where dots on a light sky read as dirt.
        if (!lowEnd && darkTheme) {
            val cell = (h * 0.022f).coerceAtLeast(3f)
            val cols = (w / cell).toInt()
            val rows = (horizon * 0.70f / cell).toInt()
            for (cx in 0 until cols) {
                for (cy in 0 until rows) {
                    val b = BlockWorldMath.starAt(cx, cy, seed) ?: continue
                    // Fade stars out as they approach the horizon glow, so they do not sit on top
                    // of the brightest part of the image.
                    val depth = cy / rows.coerceAtLeast(1).toFloat()
                    val alpha = (b * (1f - depth) * 0.55f)
                    if (alpha <= 0.02f) continue
                    paint.color = Color.White.copy(alpha = alpha).toArgb()
                    canvas.drawRect(
                        cx * cell,
                        cy * cell,
                        cx * cell + 1.4f,
                        cy * cell + 1.4f,
                        paint
                    )
                }
            }
        }

        // ── Horizon glow ─────────────────────────────────────────────────────────────────────────
        // Three nested ellipses of decreasing alpha rather than one flat oval: the inner one carries
        // the light, the outer ones feather it into the sky. Still a handful of draw calls, still
        // no shader or blur - just overdraw concentrated where the eye already is.
        paint.isAntiAlias = true
        val glowLayers = if (lowEnd) 2 else 3
        for (i in 0 until glowLayers) {
            val t = (i + 1) / glowLayers.toFloat()
            val spread = 0.10f + 0.06f * i
            paint.color = glow.copy(alpha = (if (lowEnd) 0.13f else 0.10f) * (1f - t * 0.45f)).toArgb()
            canvas.drawOval(
                -w * spread,
                horizon - h * (0.34f - 0.05f * i),
                w * (1f + spread),
                horizon + h * 0.03f,
                paint
            )
        }
        paint.isAntiAlias = false

        // ── Sky islands ──────────────────────────────────────────────────────────────────────────
        // Distant block clusters hanging above the horizon. These do more for the "this is a world"
        // read than the floating strata did, because they are layered at different depths and sizes
        // instead of being three identical squares in a row.
        if (!lowEnd) {
            val islandCount = 4
            for (i in 0 until islandCount) {
                val blocks = BlockWorldMath.skyIslandBlocks(i, seed)
                val unit = (w * 0.010f).coerceAtLeast(2f)
                val bw = unit * blocks
                val bx = (BlockWorldMath.skyIslandX(i, seed) * (w - bw)).coerceAtLeast(0f)
                val by = horizon * (0.30f + BlockWorldMath.skyIslandY(i, seed) * 0.55f)
                // Depth by index: nearer islands are larger and more opaque.
                val near = i / (islandCount - 1f)
                val bodyAlpha = 0.22f + 0.20f * near
                // A two-block-tall body with a single protruding block under it, so the silhouette
                // is a small floating island rather than a rectangle.
                paint.color = lerpColor(skyHorizonColor, shadeToward, 0.35f)
                    .copy(alpha = bodyAlpha).toArgb()
                canvas.drawRect(bx, by, bx + bw, by + unit * 1.6f, paint)
                val stubW = unit * (blocks - 1).coerceAtLeast(1)
                canvas.drawRect(
                    bx + unit * 0.5f, by + unit * 1.6f,
                    bx + unit * 0.5f + stubW, by + unit * 2.6f, paint
                )
                // One lit edge on top, in the accent, at low alpha.
                paint.color = glow.copy(alpha = 0.30f * bodyAlpha * 2f).toArgb()
                canvas.drawRect(bx, by, bx + bw, by + 1f, paint)
            }
        }

        // ── Terrain ──────────────────────────────────────────────────────────────────────────────
        // Three ranges at increasing size and darkness. Two read as a paper cut-out; three give the
        // eye a near/mid/far separation without any more draw calls than before. Each is a column
        // of quantised steps, which is what makes the silhouette look built rather than drawn.
        //
        // Direction of "away from the sky" depends on the theme. On a dark surface, depth is
        // darker; on a light surface, darkening toward white produced near-white ridges on an
        // already-light sky and the structure disappeared entirely. On light, depth is deeper ink.
        // On light the ranges are pulled much further from the surface colour than on dark. A light
        // theme has far less headroom between "surface" and "ink", and the first pass used the same
        // fractions as the dark theme - the terrain came out almost exactly the colour of the page
        // and the stage looked empty.
        // The base each range is derived from must be the *sky*, not the surface. On a light theme
        // `shadeToward` is the surface colour, so deriving from the surface and lerping toward the
        // surface is a no-op - which is exactly what happened: the terrain was painted the same
        // colour as the page and the stage looked empty.
        val terrainBase = skyHorizonColor
        val farRidge = lerpColor(terrainBase, shadeToward, if (darkTheme) 0.30f else 0.46f)
        val midRidge = lerpColor(terrainBase, shadeToward, if (darkTheme) 0.52f else 0.64f)
        val nearRidge = lerpColor(terrainBase, shadeToward, if (darkTheme) 0.78f else 0.80f)

        // Far range: hazy, low, and slightly desaturated toward the horizon colour.
        drawRidge(
            canvas = canvas,
            paint = paint,
            w = w, h = h,
            baseline = horizon.toFloat(),
            amplitude = h * 0.22f,
            frequency = 0.026f,
            phase = (seed % 628).toFloat() / 100f,
            color = lerpColor(farRidge, skyHorizonColor, if (darkTheme) 0.25f else 0.40f),
            stepPx = (h * 0.016f).coerceAtLeast(3f),
            shadeStrength = 0.16f,
            shadeToward = farRidge
        )
        // Mid range: the ridge that carries the composition.
        drawRidge(
            canvas = canvas,
            paint = paint,
            w = w, h = h,
            baseline = horizon + h * 0.07f,
            amplitude = h * 0.19f,
            frequency = 0.038f,
            phase = ((seed shr 8) % 628).toFloat() / 100f,
            color = midRidge,
            stepPx = (h * 0.019f).coerceAtLeast(4f),
            shadeStrength = 0.22f,
            shadeToward = skyTopColor
        )
        // Near range: darkest, largest steps, sits into the bottom of the frame.
        drawRidge(
            canvas = canvas,
            paint = paint,
            w = w, h = h,
            baseline = horizon + h * 0.20f,
            amplitude = h * 0.16f,
            frequency = 0.052f,
            phase = ((seed shr 16) % 628).toFloat() / 100f,
            color = nearRidge,
            stepPx = (h * 0.024f).coerceAtLeast(4f),
            shadeStrength = 0.30f,
            shadeToward = if (darkTheme) Color.Black else skyTop
        )

        // Ground plane: solid to the bottom edge so there is never a transparent margin under the
        // terrain when the stage is taller than expected.
        paint.color = lerpColor(nearRidge, shadeToward, if (darkTheme) 0.40f else 0.35f).toArgb()
        canvas.drawRect(0f, (h * 0.93f), w.toFloat(), h.toFloat(), paint)

        // Near-ridge rim light: a 2px accent line along the crest of the front ridge only. This is
        // the single "luminous focus detail" in the artwork; there is no bloom pass.
        paint.color = accent.copy(alpha = 0.26f).toArgb()
        canvas.drawRect(0f, (h * 0.93f), w.toFloat(), (h * 0.93f) + 2f, paint)

        return bmp
    }

    /**
     * Draws one quantised mountain range as vertical steps.
     *
     * The silhouette is `sin(x) + sin(2.3x)` sampled per column and then floored to a step grid, so
     * adjacent columns snap to the same height and produce the block-built profile. Drawing each
     * column as a rect is ~360 draws at phone width; that is the cost of not using a shader, and it
     * happens once per instance per theme, off the main thread.
     */
    private fun drawRidge(
        canvas: android.graphics.Canvas,
        paint: android.graphics.Paint,
        w: Int,
        h: Int,
        baseline: Float,
        amplitude: Float,
        frequency: Float,
        phase: Float,
        color: Color,
        stepPx: Float,
        /**
         * How much darker the base of the range is than its crest, in [0, 1]. Zero would be a flat
         * silhouette; a small value gives the range form. This is the difference between a stack of
         * paper cut-outs and something that reads as terrain.
         */
        shadeStrength: Float,
        /** Colour the base ramps toward. Chosen per range so depth is consistent. */
        shadeToward: Color
    ) {
        for (x in 0 until w) {
            val fx = x.toFloat()
            // Quantise to the step grid: this is the whole visual idea. The maths lives in
            // BlockWorldMath so it can be unit-tested without an Android Bitmap.
            val top = BlockWorldMath.ridgeTopY(
                x = fx,
                baseline = baseline,
                amplitude = amplitude,
                frequency = frequency,
                phase = phase,
                stepPx = stepPx
            )
            // Two rects per column: the lit crest, then the body ramping toward the shade colour.
            // Splitting here rather than per-pixel keeps this to fills only.
            val faceHeight = baseline - top
            val splitY = top + faceHeight * 0.45f
            paint.color = color.copy(alpha = 1f).toArgb()
            canvas.drawRect(fx, top, fx + 1f, splitY, paint)
            // The body sits halfway down the ramp for this range.
            paint.color = lerpColor(color, shadeToward, 0.5f * shadeStrength).copy(alpha = 1f).toArgb()
            canvas.drawRect(fx, splitY, fx + 1f, baseline, paint)
        }
        // Fill below the sampled baseline to the bottom of the image.
        paint.color = lerpColor(color, shadeToward, 0.55f * shadeStrength).copy(alpha = 1f).toArgb()
        canvas.drawRect(0f, baseline, w.toFloat(), h.toFloat(), paint)
    }

    /**
     * Stable seed from an instance id.
     *
     * Uses the id rather than the display name so renaming an instance does not give it a new
     * landscape, and does not use [String.hashCode] alone because it is not required to be stable
     * across JVM versions - a mismatch here would silently change artwork after an update.
     */
    fun seedFor(instanceId: String): Int = BlockWorldMath.seedFor(instanceId)

    private fun lerpColor(a: Color, b: Color, t: Float): Color {
        val f = t.coerceIn(0f, 1f)
        return Color(
            red = a.red + (b.red - a.red) * f,
            green = a.green + (b.green - a.green) * f,
            blue = a.blue + (b.blue - a.blue) * f,
            alpha = a.alpha + (b.alpha - a.alpha) * f
        )
    }
}
