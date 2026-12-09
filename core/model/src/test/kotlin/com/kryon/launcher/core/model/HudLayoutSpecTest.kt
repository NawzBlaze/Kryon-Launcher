package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Geometry guarantees for the default touch HUD.
 *
 * The HUD only exists in landscape (GameActivity is sensorLandscape), so a device
 * reported as 360x640 dp is evaluated at 640x360 dp - the orientation it actually runs in.
 */
class HudLayoutSpecTest {

    private data class Device(val widthDp: Float, val heightDp: Float)

    private fun landscape(shortSide: Float, longSide: Float) = Device(longSide, shortSide)

    private val devices = listOf(landscape(360f, 640f), landscape(411f, 914f))
    private val scales = listOf(0.6f, 1.0f, 1.35f)
    private val alwaysVisible = HudLayoutSpec.anchors(false, 1f).keys - ControlLayoutConfig.OPTIONAL_HUD_IDS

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
                    assertTrue("$ctx: left margin ${r.xDp}", r.xDp >= 8f)
                    assertTrue("$ctx: top margin ${r.yDp}", r.yDp >= 8f)
                    assertTrue("$ctx: right margin", device.widthDp - (r.xDp + r.widthDp) >= 8f)
                    assertTrue("$ctx: bottom margin", device.heightDp - (r.yDp + r.heightDp) >= 8f)
                }
            }
        }
    }

    @Test
    fun `primary controls never overlap each other`() {
        val ids = listOf("joystick", "attack", "jump", "use", "crouch")
        devices.forEach { device ->
            scales.forEach { scale ->
                val rects = rects(device, scale)
                ids.forEachIndexed { i, a ->
                    for (b in ids.drop(i + 1)) {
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
    fun `every visible target is at least 56 dp and attack at least 64 dp`() {
        devices.forEach { device ->
            scales.forEach { scale ->
                rects(device, scale).filterKeys { it in alwaysVisible }.forEach { (id, r) ->
                    val ctx = "$id @ ${device.widthDp}x${device.heightDp} scale=$scale"
                    assertTrue("$ctx width ${r.widthDp}", r.widthDp >= 56f)
                    assertTrue("$ctx height ${r.heightDp}", r.heightDp >= 56f)
                    if (id == "attack") assertTrue("$ctx must stay >= 64", r.widthDp >= 64f)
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
                listOf("jump", "use", "crouch").forEach { other ->
                    assertTrue(
                        "attack $attack must be >= $other ${rects.getValue(other).widthDp}",
                        attack >= rects.getValue(other).widthDp
                    )
                }
            }
        }
    }

    @Test
    fun `left-handed layout is the exact horizontal mirror with identical sizes`() {
        devices.forEach { device ->
            scales.forEach { scale ->
                val right = rects(device, scale, leftHanded = false)
                val left = rects(device, scale, leftHanded = true)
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
}
