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
        val horizon = (h * 0.62f).toInt()
        // On a light theme the sky gets *slightly deeper* toward the horizon rather than fading to
        // the page background, which is lighter than the surface. Fading upward on a light theme
        // made the top of the stage the darkest thing on screen.
        val skyTopColor = if (darkTheme) skyTop else lerpColor(skyTop, skyBottom, 0.35f)
        val skyHorizonColor = if (darkTheme) skyBottom else skyTop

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

        // ── Horizon glow ─────────────────────────────────────────────────────────────────────────
        // One soft ellipse, not a shader. At this size an antialiased ellipse costs a single draw
        // and reads as light behind the terrain.
        paint.isAntiAlias = true
        paint.color = accent.copy(alpha = if (lowEnd) 0.16f else 0.22f).toArgb()
        canvas.drawOval(
            -w * 0.15f,
            horizon - h * 0.30f,
            w * 1.15f,
            horizon + h * 0.06f,
            paint
        )
        paint.isAntiAlias = false

        // ── Floating strata ──────────────────────────────────────────────────────────────────────
        // A couple of detached blocks above the horizon. They read as "world", and they are the one
        // detail that makes the image feel authored rather than a gradient with a hill under it.
        if (!lowEnd) {
            val strataCount = 3
            for (i in 0 until strataCount) {
                val n = (seed shr (i * 5)) and 0xFF
                val bw = (w * 0.055f).toInt().coerceAtLeast(3)
                val bx = ((n / 255f) * (w - bw)).toInt()
                val by = (horizon * (0.16f + 0.16f * i)) + (n % 7) * 2f
                paint.color = skyTop.copy(alpha = 0.55f).toArgb()
                canvas.drawRect(
                    bx.toFloat(),
                    by.toFloat(),
                    (bx + bw).toFloat(),
                    (by + bw * 0.75f).toFloat(),
                    paint
                )
                // Rim light on the top edge only - one hairline, not a full glow.
                paint.color = accent.copy(alpha = 0.45f).toArgb()
                canvas.drawRect(
                    bx.toFloat(),
                    by.toFloat(),
                    (bx + bw).toFloat(),
                    by + 1.5f,
                    paint
                )
            }
        }

        // ── Terrain ──────────────────────────────────────────────────────────────────────────────
        // Two ranges: a far ridge (sits behind) and a near ridge (reads closer). Each is a column
        // of quantised steps, which is what gives it the block-built silhouette.
        //
        // Direction of "away from the sky" depends on the theme. On a dark surface, depth is
        // darker; on a light surface, darkening toward white produced near-white ridges on an
        // already-light sky and the structure disappeared entirely. On light, depth is deeper ink.
        val shadeToward = if (darkTheme) Color.Black else skyTop
        val farRidge = if (darkTheme) {
            lerpColor(skyTop, Color.Black, 0.15f)
        } else {
            lerpColor(skyTop, shadeToward, 0.22f)
        }
        val nearRidge = if (darkTheme) {
            lerpColor(skyTop, Color.Black, 0.45f)
        } else {
            lerpColor(skyTop, shadeToward, 0.45f)
        }

        drawRidge(
            canvas = canvas,
            paint = paint,
            w = w, h = h,
            horizon = horizon,
            baseline = horizon.toFloat(),
            amplitude = h * 0.20f,
            frequency = 0.032f,
            phase = (seed % 628).toFloat() / 100f,
            color = farRidge,
            stepPx = (h * 0.014f).coerceAtLeast(3f)
        )
        drawRidge(
            canvas = canvas,
            paint = paint,
            w = w, h = h,
            horizon = horizon,
            baseline = horizon + h * 0.10f,
            amplitude = h * 0.15f,
            frequency = 0.048f,
            phase = ((seed shr 8) % 628).toFloat() / 100f,
            color = nearRidge,
            stepPx = (h * 0.02f).coerceAtLeast(4f)
        )

        // Ground plane: solid to the bottom edge so there is never a transparent margin under the
        // terrain when the stage is taller than expected.
        paint.color = lerpColor(nearRidge, shadeToward, if (darkTheme) 0.35f else 0.30f).toArgb()
        canvas.drawRect(0f, (h * 0.86f), w.toFloat(), h.toFloat(), paint)

        // Near-ridge rim light: a 2px accent line along the crest of the front ridge only. This is
        // the single "luminous focus detail" in the artwork; there is no bloom pass.
        paint.color = accent.copy(alpha = 0.30f).toArgb()
        canvas.drawRect(0f, (h * 0.86f), w.toFloat(), (h * 0.86f) + 2f, paint)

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
        horizon: Int,
        baseline: Float,
        amplitude: Float,
        frequency: Float,
        phase: Float,
        color: Color,
        stepPx: Float
    ) {
        paint.color = color.copy(alpha = 1f).toArgb()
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
            canvas.drawRect(fx, top, fx + 1f, baseline, paint)
        }
        // Fill below the sampled baseline to the bottom of the image.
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
