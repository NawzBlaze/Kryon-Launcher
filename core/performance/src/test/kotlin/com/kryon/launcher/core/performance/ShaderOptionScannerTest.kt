package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipOutputStream

class ShaderOptionScannerTest {

    @Test
    fun `numeric define with allowed list parses default and options`() {
        val def = ShaderOptionScanner.parseDefineLine(
            "#define shadowMapResolution 1024 // [256 512 1024 2048] Shadow map size"
        )
        assertNotNull(def)
        assertEquals("shadowMapResolution", def!!.name)
        assertEquals("1024", def.defaultValue)
        assertEquals(listOf("256", "512", "1024", "2048"), def.allowedValues)
        assertFalse(def.isBoolean)
        assertEquals("256", ShaderOptionScanner.cheapestValue(def))
    }

    @Test
    fun `uncommented boolean define defaults on and cheapest is false`() {
        val def = ShaderOptionScanner.parseDefineLine("#define BLOOM")
        assertNotNull(def)
        assertTrue(def!!.isBoolean)
        assertTrue(def.defaultOn)
        assertEquals("false", ShaderOptionScanner.cheapestValue(def))
    }

    @Test
    fun `commented boolean define defaults off`() {
        val def = ShaderOptionScanner.parseDefineLine("// #define BLOOM")
        assertNotNull(def)
        assertTrue(def!!.isBoolean)
        assertFalse(def.defaultOn)
    }

    @Test
    fun `numeric define without an allowed list is never guessed`() {
        val def = ShaderOptionScanner.parseDefineLine("#define shadowDistance 48.0")
        assertNotNull(def)
        assertFalse(def!!.isBoolean)
        assertTrue(def.allowedValues.isEmpty())
        // No declared set: the tuner must not invent a value.
        assertNull(ShaderOptionScanner.cheapestValue(def))
    }

    @Test
    fun `string option prefers OFF then LOW over the first declared value`() {
        val def = ShaderOptionScanner.parseDefineLine(
            "#define CLOUDS MEDIUM // [LOW MEDIUM HIGH OFF] Cloud quality"
        )
        assertNotNull(def)
        assertEquals("OFF", ShaderOptionScanner.cheapestValue(def!!))
    }

    @Test
    fun `non-define and function-like lines are ignored`() {
        assertNull(ShaderOptionScanner.parseDefineLine("void main() { }"))
        assertNull(ShaderOptionScanner.parseDefineLine("#define MAX(x) ((x) + 1)"))
        assertNull(ShaderOptionScanner.parseDefineLine("// a plain comment"))
    }

    @Test
    fun `profiles parse from shaders properties`() {
        val props = "profile.LOW = !BLOOM\nprofile.MEDIUM = BLOOM\nscreen = <profile>\n"
        assertEquals(setOf("LOW", "MEDIUM"), ShaderOptionScanner.parseProfiles(props))
    }

    @Test
    fun `scanZip finds defines inside nested shader folders`() {
        val zipFile = File.createTempFile("pack", ".zip").apply { deleteOnExit() }
        ZipOutputStream(zipFile.outputStream()).use { out ->
            out.putNextEntry(java.util.zip.ZipEntry("shaders/world0/pass1.fsh"))
            out.write("#define shadowMapResolution 1024 // [256 512 1024] Shadow map size\n".toByteArray())
            out.closeEntry()
            out.putNextEntry(java.util.zip.ZipEntry("shaders/shaders.properties"))
            out.write("profile.LOW = !BLOOM\n".toByteArray())
            out.closeEntry()
        }
        val options = ShaderOptionScanner.scanZip(zipFile)
        assertTrue(options.containsKey("shadowMapResolution"))
        assertEquals(setOf("LOW"), ShaderOptionScanner.profilesInZip(zipFile))
    }
}
