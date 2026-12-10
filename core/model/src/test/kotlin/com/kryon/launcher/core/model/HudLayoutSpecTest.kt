package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Geometry guarantees for the default touch HUD (landscape only). */
class HudLayoutSpecTest {

    private data class Device(val widthDp: Float, val heightDp: Float)

    private fun landscape(shortSide: Float, longSide: Float) = Device(longSide, shortSide)

    private val devices = listOf(landscape(360f, 640f), landscape(411f, 914f))
    private val scales = listOf(0.60f, 0.80f, 1.00f, 1.15f)
    private val primary = listOf("joystick", "attack", "jump", "use", "crouch")

    private fun rects(device: Device, scale: Float, leftHanded: Boolean = false) =
        HudLayoutSpec.rectsFor(
            HudLayoutSpec.anchors(leftHanded, scale),
            device.widthDp,
            device.heightDp
        )

    private fun overlaps(a: HudRect, b: HudRect): Boolean =
        a.xDp < b.xDp + b.widthDp && b.xDp < a.xDp + a.widthDp &&
            a.yDp < b.yDp + b.heightDp && b.yDp < a.yDp + a.heightDp

    @Test
    fun `every rect stays inside the screen with an 8 dp margin`() {
        devices.forEach { device ->
            scales.forEach { scale ->
                rects(device, scale).forEach { (id, r) ->
                    val ctx = "$id @ ${device.widthDp}x${device.heightDp} scale=$scale"
                    assertTrue("$ctx left ${r.xDp}", r.xDp >= 8f)
                    assertTrue("$ctx top ${r.yDp}", r.yDp >= 8f)
                    assertTrue("$ctx right", device.widthDp - (r.xDp + r.widthDp) >= 8f)
                    assertTrue("$ctx bottom", device.heightDp - (r.yDp + r.heightDp) >= 8f)
                }
            }
        }
    }

    @Test
    fun `primary controls never overlap each other`() {
        devices.forEach { device ->
            scales.forEach { scale ->
                val rects = rects(device, scale)
                primary.forEachIndexed { i, a ->
                    for (b in primary.drop(i + 1)) {
                        assertFalse(
                            "$a overlaps $b @ ${device.widthDp}x${device.heightDp} scale=$scale",
                            overlaps(rects.getValue(a), rects.getValue(b))
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `attack is the largest right-side control`() {
        devices.forEach { device ->
            scales.forEach { scale ->
                val rects = rects(device, scale)
                val attack = rects.getValue("attack").widthDp
                listOf("jump", "use", "crouch").forEach {
                    assertTrue("attack $attack >= $it ${rects.getValue(it).widthDp}", attack >= rects.getValue(it).widthDp)
                }
            }
        }
    }

    @Test
    fun `left-handed layout mirrors x exactly with identical sizes`() {
        devices.forEach { device ->
            scales.forEach { scale ->
                val right = rects(device, scale, false)
                val left = rects(device, scale, true)
                right.keys.forEach { id ->
                    val r = right.getValue(id)
                    val l = left.getValue(id)
                    assertEquals("$id size", r.widthDp, l.widthDp, 0.01f)
                    assertEquals(
                        "$id mirror @ ${device.widthDp} scale=$scale",
                        device.widthDp - (r.xDp + r.widthDp),
                        l.xDp,
                        0.01f
                    )
                    assertEquals("$id y", r.yDp, l.yDp, 0.01f)
                }
            }
        }
    }

    @Test
    fun `scale is clamped to 60 through 115 percent`() {
        assertEquals(100f * 0.60f, HudLayoutSpec.anchors(false, 0.1f).getValue("joystick").baseSizeDp, 0.01f)
        assertEquals(100f * 1.15f, HudLayoutSpec.anchors(false, 5f).getValue("joystick").baseSizeDp, 0.01f)
    }
}
