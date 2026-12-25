package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ShaderPackProfileTunerTest {

    // Shape of Complementary's shaders.properties: the profile order IS the index.
    private val properties = """
        profile.POTATO=!SHADOWS !SHADOW !LIGHT_SHAFTS !AA
        profile.VLOW=SHADOWS SHADOW_QUALITY 4 !LIGHT_SHAFTS
        profile.LOW=SHADOWS 6 !SHADOW_COLORED
        profile.MEDIUM=SHADOWS 12 LIGHT_SHAFTS
        profile.HIGH=SHADOWS 12 LIGHT_SHAFTS CLOUDS_HIGH
        profile.ULTRA=SHADOWS 16 LIGHT_SHAFTS CLOUDS_HIGH WORLD_SPACE_REFLECTIONS
        screen.PROFILE=Profile
    """.trimIndent()

    @Test
    fun `profiles are indexed in declaration order`() {
        assertEquals(
            listOf("POTATO", "VLOW", "LOW", "MEDIUM", "HIGH", "ULTRA"),
            ShaderPackProfileTuner.profileKeys(properties)
        )
    }

    @Test
    fun `mid-range picks the cheapest profile that still has shadows`() {
        val choice = ShaderPackProfileTuner.choose(properties, ShaderPackProfileTuner.MID_END)
        // VLOW keeps 4-chunk shadows and reflections: the quality-preserving cut.
        assertEquals("VLOW", choice?.key)
        assertEquals(1, choice?.index)
    }

    @Test
    fun `low-end picks the pack's own potato profile`() {
        val choice = ShaderPackProfileTuner.choose(properties, ShaderPackProfileTuner.LOW_END)
        assertEquals("POTATO", choice?.key)
        assertEquals(0, choice?.index)
    }

    @Test
    fun `name matching ignores case and separators`() {
        val declared = "profile.very_low=SHADOWS 4\nprofile.low=SHADOWS 6"
        val choice = ShaderPackProfileTuner.choose(declared, listOf("Very Low"))
        assertEquals("very_low", choice?.key)
        assertEquals(0, choice?.index)
    }

    @Test
    fun `a pack without profiles is left alone`() {
        assertNull(ShaderPackProfileTuner.choose("screen.SHADOWS=Shadows", ShaderPackProfileTuner.MID_END))
        val dir = File.createTempFile("kryon-inst", "").apply { delete(); mkdirs() }
        File(dir, "shaderpacks").mkdirs()
        assertNull(ShaderPackProfileTuner.apply(dir, "missing.zip", ShaderPackProfileTuner.MID_END))
    }

    @Test
    fun `applying a profile writes the index into the pack options file`() {
        val dir = File.createTempFile("kryon-inst", "").apply { delete(); mkdirs() }
        File(dir, "shaderpacks").mkdirs()
        val zip = File(dir, "shaderpacks/Complementary.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("shaders/shaders.properties"))
            out.write(properties.toByteArray())
            out.closeEntry()
        }
        // An existing user choice must survive, only the profile line is replaced.
        File(dir, "shaderpacks/Complementary.zip.txt").writeText("option.CLOUDS=1\noption.PROFILE=5\n")

        val applied = ShaderPackProfileTuner.apply(dir, "Complementary.zip", ShaderPackProfileTuner.MID_END)
        assertEquals("VLOW", applied)
        val text = File(dir, "shaderpacks/Complementary.zip.txt").readText()
        assertTrue(text.contains("option.PROFILE=1"))
        assertTrue(text.contains("option.CLOUDS=1"))
        assertTrue(!text.contains("option.PROFILE=5"))
    }
}
