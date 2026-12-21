package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GpuProbeTest {

    private fun sample(
        renderer: String = "Adreno (TM) 610",
        glVersion: String = "OpenGL ES 3.2 V@612 (GIT)"
    ) = GpuProbe.Result(
        vendor = "Qualcomm",
        renderer = renderer,
        glVersion = glVersion,
        esMajor = 3,
        esMinor = 2,
        timestampMs = 1797871116901L,
        fingerprint = "google/redfin/redfin:13/test.123:user/release-keys"
    )

    @Test
    fun `json round-trip survives real driver strings`() {
        val original = sample()
        val parsed = GpuProbe.fromJson(GpuProbe.toJson(original))
        assertNotNull(parsed)
        assertEquals(original, parsed)
    }

    @Test
    fun `json round-trip escapes quotes and backslashes in GL strings`() {
        val tricky = sample(renderer = "Weird \"GPU\"\\driver")
        val parsed = GpuProbe.fromJson(GpuProbe.toJson(tricky))
        assertNotNull(parsed)
        assertEquals("Weird \"GPU\"\\driver", parsed!!.renderer)
    }

    @Test
    fun `fromJson rejects garbage and blank renderers`() {
        assertNull(GpuProbe.fromJson("not json at all"))
        assertNull(GpuProbe.fromJson("{\"renderer\":\"\"}"))
        assertNull(GpuProbe.fromJson(""))
    }

    @Test
    fun `parseEsVersion reads the standard GL_VERSION forms`() {
        assertEquals(3 to 2, GpuProbe.parseEsVersion("OpenGL ES 3.2 V@612 (GIT a1b2c3)"))
        assertEquals(3 to 1, GpuProbe.parseEsVersion("OpenGL ES 3.1"))
        assertEquals(3 to 0, GpuProbe.parseEsVersion("OpenGL ES 3.0"))
        // Legacy desktop-ish form some drivers emit.
        assertEquals(2 to 0, GpuProbe.parseEsVersion("OpenGL ES 2.0"))
        // The pre-GLES2 CM form still parses (the api<29 rule would catch it
        // anyway, but the number must not be lost).
        assertEquals(1 to 1, GpuProbe.parseEsVersion("OpenGL ES-CM 1.1"))
        assertNull(GpuProbe.parseEsVersion("totally not a GL string"))
    }
}
