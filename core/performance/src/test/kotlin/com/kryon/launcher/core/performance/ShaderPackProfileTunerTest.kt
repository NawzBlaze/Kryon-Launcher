package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ShaderPackProfileTunerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // Valid Iris profile constraints. The shader source below declares every
    // option used here, just as a real pack declares its options in GLSL.
    private val properties = """
        profile.POTATO=!SHADOWS !SHADOW !LIGHT_SHAFTS !AA
        profile.VLOW=SHADOWS SHADOW_QUALITY=4 !LIGHT_SHAFTS
        profile.LOW=SHADOWS SHADOW_QUALITY=6 !SHADOW_COLORED
        profile.MEDIUM=SHADOWS SHADOW_QUALITY=12 LIGHT_SHAFTS
        profile.HIGH=SHADOWS SHADOW_QUALITY=12 LIGHT_SHAFTS CLOUDS_HIGH
        profile.ULTRA=SHADOWS SHADOW_QUALITY=16 LIGHT_SHAFTS CLOUDS_HIGH WORLD_SPACE_REFLECTIONS
        screen.PROFILE=Profile
    """.trimIndent()

    private fun writePack(dir: File, name: String = "Complementary.zip", propertiesText: String? = null) {
        val shaderDir = File(dir, "shaderpacks").apply { mkdirs() }
        val propertiesToWrite = propertiesText ?: properties
        ZipOutputStream(File(shaderDir, name).outputStream()).use { out ->
            out.putNextEntry(ZipEntry("shaders/shaders.properties"))
            out.write(propertiesToWrite.toByteArray())
            out.closeEntry()
            out.putNextEntry(ZipEntry("shaders/world0/pass1.fsh"))
            out.write(
                (
                    "#define SHADOWS\n" +
                        "#define SHADOW\n" +
                        "#define SHADOW_QUALITY 4 // [2 4 6 8 12 16] Shadow quality\n" +
                        "#define shadowMapResolution 1024 // [512 1024 2048 4096] Shadow map size\n" +
                        "#define LIGHT_SHAFTS\n" +
                        "#define AA\n" +
                        "#define SHADOW_COLORED\n" +
                        "#define CLOUDS_HIGH\n" +
                        "#define WORLD_SPACE_REFLECTIONS\n"
                    ).toByteArray()
            )
            out.closeEntry()
        }
    }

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
        val dir = tempFolder.newFolder("missing-pack")
        File(dir, "shaderpacks").mkdirs()
        assertNull(ShaderPackProfileTuner.apply(dir, "missing.zip", ShaderPackProfileTuner.MID_END))
    }

    @Test
    fun `applying a profile writes actual Iris options only to the canonical file`() {
        val dir = tempFolder.newFolder("profile-write")
        writePack(dir)
        val options = File(dir, "shaderpacks/Complementary.zip.txt")
        // Unknown player lines survive; the old Kryon index key is migrated away.
        options.writeText("option.CLOUDS=1\noption.PROFILE=5\n")

        val applied = ShaderPackProfileTuner.apply(dir, "Complementary.zip", ShaderPackProfileTuner.MID_END)
        assertEquals("VLOW", applied)
        val text = options.readText()
        assertTrue(text.contains("SHADOWS=true"))
        assertTrue(text.contains("SHADOW_QUALITY=4"))
        assertTrue(text.contains("LIGHT_SHAFTS=false"))
        assertTrue(text.contains("option.CLOUDS=1"))
        assertFalse(text.contains("option.PROFILE"))
        assertFalse(File(dir, "shaderpacks/Complementary.txt").exists())

        // Launch-time re-assertion is idempotent, not a second writer changing
        // the file on every launch.
        ShaderPackProfileTuner.apply(dir, "Complementary.zip", ShaderPackProfileTuner.MID_END)
        assertEquals(text, options.readText())
    }

    @Test
    fun `nested profiles contribute their declared constraints`() {
        val dir = tempFolder.newFolder("nested-profile")
        val nested = """
            profile.BASE=SHADOWS !LIGHT_SHAFTS
            profile.VLOW=profile.BASE SHADOW_QUALITY=4
        """.trimIndent()
        writePack(dir, propertiesText = nested)

        assertEquals("VLOW", ShaderPackProfileTuner.apply(dir, "Complementary.zip", listOf("VLOW")))
        val text = File(dir, "shaderpacks/Complementary.zip.txt").readText()
        assertTrue(text.contains("SHADOWS=true"))
        assertTrue(text.contains("LIGHT_SHAFTS=false"))
        assertTrue(text.contains("SHADOW_QUALITY=4"))
    }

    @Test
    fun `compatible profile constraints win without duplicate aliases`() {
        val dir = tempFolder.newFolder("compatible-profile")
        writePack(dir)
        val applied = ShaderPackProfileTuner.writeMobileOptions(
            shaderpacksDir = File(dir, "shaderpacks"),
            packFileName = "Complementary.zip",
            mobileOverrides = mapOf("SHADOW_QUALITY" to "2"),
            preferred = listOf("VLOW")
        )
        assertEquals("VLOW", applied)
        val text = File(dir, "shaderpacks/Complementary.zip.txt").readText()
        assertTrue(text.contains("SHADOW_QUALITY=4"))
        assertFalse(text.contains("SHADOW_QUALITY=2"))
    }

    @Test
    fun `profile above a device cap falls back to the safe mobile cap`() {
        val dir = tempFolder.newFolder("conflicting-profile")
        val conflicting = """
            profile.VLOW=SHADOWS shadowMapResolution=4096
        """.trimIndent()
        writePack(dir, propertiesText = conflicting)
        val applied = ShaderPackProfileTuner.writeMobileOptions(
            shaderpacksDir = File(dir, "shaderpacks"),
            packFileName = "Complementary.zip",
            mobileOverrides = mapOf("shadowMapResolution" to "1024"),
            preferred = listOf("VLOW"),
            capOverrides = mapOf("shadowMapResolution" to "1024")
        )
        assertNull(applied)
        val text = File(dir, "shaderpacks/Complementary.zip.txt").readText()
        assertTrue(text.contains("shadowMapResolution=1024"))
        assertFalse(text.contains("shadowMapResolution=4096"))
    }

    @Test
    fun `costly shadow options are clamped, never raised`() {
        val dir = tempFolder.newFolder("costly-options")
        File(dir, "shaderpacks").mkdirs()
        File(dir, "shaderpacks/Complementary.zip").mkdirs()
        val opts = File(dir, "shaderpacks/Complementary.zip.txt")
        opts.writeText(
            "option.PROFILE=5\n" +
                "option.shadowDistance=192\n" +
                "option.shadowMapResolution=4096\n" +
                "option.CLOUDS=1\n"
        )

        val midClamps = ShaderPackProfileTuner.capCostlyOptions(dir, "Complementary.zip", lowEnd = false)
        val afterMid = opts.readText()
        assertTrue(afterMid.contains("option.shadowDistance=96"))
        assertTrue(afterMid.contains("option.shadowMapResolution=2048"))
        assertTrue(afterMid.contains("option.CLOUDS=1"))
        assertTrue(afterMid.contains("option.PROFILE=5"))
        assertEquals(2, midClamps.size)

        val lowClamps = ShaderPackProfileTuner.capCostlyOptions(dir, "Complementary.zip", lowEnd = true)
        val afterLow = opts.readText()
        assertTrue(afterLow.contains("option.shadowDistance=64"))
        assertTrue(afterLow.contains("option.shadowMapResolution=1024"))
        assertEquals(2, lowClamps.size)
    }

    @Test
    fun `values already below the ceiling are left untouched`() {
        val dir = tempFolder.newFolder("below-ceiling")
        File(dir, "shaderpacks").mkdirs()
        File(dir, "shaderpacks/Pack").mkdirs()
        val opts = File(dir, "shaderpacks/Pack.txt")
        val original = "option.shadowDistance=32\noption.shadowMapResolution=1024\noption.CLOUDS_ALT=high\n"
        opts.writeText(original)

        assertTrue(ShaderPackProfileTuner.capCostlyOptions(dir, "Pack", lowEnd = true).isEmpty())
        assertEquals(original, opts.readText())
    }

    @Test
    fun `an uninstalled pack gets no cap pass`() {
        val dir = tempFolder.newFolder("uninstalled-cap")
        File(dir, "shaderpacks").mkdirs()
        assertTrue(ShaderPackProfileTuner.capCostlyOptions(dir, "missing.zip", lowEnd = true).isEmpty())
    }
}
