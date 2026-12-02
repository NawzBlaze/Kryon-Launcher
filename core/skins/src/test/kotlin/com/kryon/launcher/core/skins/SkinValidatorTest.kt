package com.kryon.launcher.core.skins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SkinValidatorTest {

    @Test
    fun `validates 64x64 PNG header`() {
        val fakePng = buildMinimalPngHeader(64, 64)
        val dims = SkinValidator.parsePngDimensions(fakePng)
        assertNotNull(dims)
        assertEquals(64, dims?.width)
        assertEquals(64, dims?.height)
        assertTrue(dims?.isValidMinecraftSkin == true)
    }

    @Test
    fun `rejects non-64px skin size`() {
        val fakePng = buildMinimalPngHeader(128, 128)
        val dims = SkinValidator.parsePngDimensions(fakePng)
        assertNotNull(dims)
        assertFalse(dims?.isValidMinecraftSkin == true)
    }

    @Test
    fun `rejects invalid non-PNG bytes`() {
        assertNull(SkinValidator.parsePngDimensions("not a png".toByteArray()))
    }

    private fun buildMinimalPngHeader(width: Int, height: Int): ByteArray {
        val buffer = ByteBuffer.allocate(24).order(ByteOrder.BIG_ENDIAN)
        buffer.put(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        buffer.putInt(13)
        buffer.put("IHDR".toByteArray(Charsets.US_ASCII))
        buffer.putInt(width)
        buffer.putInt(height)
        return buffer.array()
    }
}
