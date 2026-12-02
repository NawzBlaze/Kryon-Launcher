package com.kryon.launcher.core.skins

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class PngDimensions(val width: Int, val height: Int) {
    val isValidMinecraftSkin: Boolean
        get() = (width == 64 && height == 64) || (width == 64 && height == 32)
}

object SkinValidator {

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun parsePngDimensions(bytes: ByteArray): PngDimensions? {
        if (bytes.size < 24) return null
        for (i in PNG_SIGNATURE.indices) {
            if (bytes[i] != PNG_SIGNATURE[i]) return null
        }
        // IHDR chunk starts at byte 8 (length[4], "IHDR"[4], width[4], height[4])
        val ihdrTag = String(bytes, 12, 4, Charsets.US_ASCII)
        if (ihdrTag != "IHDR") return null

        val buffer = ByteBuffer.wrap(bytes, 16, 8).order(ByteOrder.BIG_ENDIAN)
        val width = buffer.int
        val height = buffer.int
        return PngDimensions(width, height)
    }
}
