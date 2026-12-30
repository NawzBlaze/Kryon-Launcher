package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.ModLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RenderScaleMobileProfileTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `percent formats to the mod float fraction without locale drift`() {
        assertEquals("1.0", RenderScaleMobileProfile.formatScale(100))
        assertEquals("0.55", RenderScaleMobileProfile.formatScale(55))
        assertEquals("0.5", RenderScaleMobileProfile.formatScale(50))
        assertEquals("0.3", RenderScaleMobileProfile.formatScale(30))
        assertEquals("0.9", RenderScaleMobileProfile.formatScale(90))
        assertEquals("0.75", RenderScaleMobileProfile.formatScale(75))
    }

    @Test
    fun `merge rewrites scale and preserves the player's other keys`() {
        val existing = """
            {
              "scale": 1.0,
              "hudEnabled": true,
              "hudCorner": "TOP_LEFT"
            }
        """.trimIndent()

        val merged = RenderScaleMobileProfile.merge(existing, internalScalePercent = 55, preferFsr = false)
        assertNotNull(merged)
        assertTrue(merged!!.contains("\"scale\": 0.55"))
        assertTrue(merged.contains("\"forceLinear\": true"))
        // Unknown keys survive untouched.
        assertTrue(merged.contains("\"hudEnabled\": true"))
        assertTrue(merged.contains("\"hudCorner\": \"TOP_LEFT\""))
        // No FSR keys on builds whose version has no such fields.
        assertFalse(merged.contains("\"fsr\""))
    }

    @Test
    fun `merge writes fsr keys only when the version supports them`() {
        val existing = "{ \"scale\": 1.0 }"
        val merged = RenderScaleMobileProfile.merge(existing, internalScalePercent = 65, preferFsr = true)
        assertNotNull(merged)
        assertTrue(merged!!.contains("\"scale\": 0.65"))
        assertTrue(merged.contains("\"fsr\": true"))
        assertTrue(merged.contains("\"fsrSharpness\": 60"))
    }

    @Test
    fun `merge accepts unquoted json5 keys`() {
        val existing = "{ scale: 1.0, forceLinear: false }"
        val merged = RenderScaleMobileProfile.merge(existing, internalScalePercent = 70, preferFsr = false)
        assertNotNull(merged)
        assertTrue(merged!!.contains("0.7"))
        assertFalse(merged.contains("1.0"))
    }

    @Test
    fun `merge is idempotent and rejects unbalanced text`() {
        val existing = "{ \"scale\": 0.55, \"forceLinear\": true }"
        // Already at the wanted values: no rewrite.
        assertNull(RenderScaleMobileProfile.merge(existing, internalScalePercent = 55, preferFsr = false))
        // Unbalanced braces stay byte-identical (null = keep original).
        assertNull(RenderScaleMobileProfile.merge("{ \"scale\": 1.0", internalScalePercent = 55, preferFsr = false))
        assertNull(RenderScaleMobileProfile.merge("not json at all", internalScalePercent = 55, preferFsr = false))
    }

    @Test
    fun `reset to full size writes the plain 1_0 fraction`() {
        val merged = RenderScaleMobileProfile.merge("{ \"scale\": 0.55 }", internalScalePercent = 100, preferFsr = false)
        assertNotNull(merged)
        assertTrue(merged!!.contains("\"scale\": 1.0"))
    }

    @Test
    fun `apply is a no-op without the mod jar`() {
        val dir = tempFolder.newFolder()
        assertFalse(RenderScaleMobileProfile.apply(dir, internalScalePercent = 55, preferFsr = false))
        assertFalse(File(dir, "config/renderscale.json5").exists())
    }

    @Test
    fun `apply ignores a disabled jar`() {
        val dir = tempFolder.newFolder()
        val mods = File(dir, "mods").apply { mkdirs() }
        File(mods, "renderscale-fabric-1.0.0.jar.disabled").writeText("x")
        assertFalse(RenderScaleMobileProfile.isEnabledIn(dir))
        assertFalse(RenderScaleMobileProfile.apply(dir, internalScalePercent = 55, preferFsr = false))
    }

    @Test
    fun `apply seeds the verified config when the jar is present`() {
        val dir = tempFolder.newFolder()
        val mods = File(dir, "mods").apply { mkdirs() }
        File(mods, "renderscale-fabric-2.0.0+1.21.1.jar").writeText("x")

        assertTrue(RenderScaleMobileProfile.isEnabledIn(dir))
        assertTrue(RenderScaleMobileProfile.apply(dir, internalScalePercent = 55, preferFsr = false))

        val written = File(dir, "config/renderscale.json5").readText()
        assertTrue(written.contains("\"scale\": 0.55"))
        assertTrue(written.contains("\"forceLinear\": true"))

        // Second launch with the same values changes nothing.
        assertFalse(RenderScaleMobileProfile.apply(dir, internalScalePercent = 55, preferFsr = false))
    }

    @Test
    fun `catalog offers renderscale to supported fabric versions only`() {
        val names = listOf("renderscale-fabric-2.0.0+1.21.1.jar")
        assertTrue(PotatoBoostCatalog.isPresentAsFile("renderscale", names))

        val offered = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, "1.21.1")
        assertTrue(offered.any { it.modrinthSlug == "renderscale" })

        val tooOld = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.FABRIC, "1.19.4")
        assertFalse(tooOld.any { it.modrinthSlug == "renderscale" })

        val vanilla = PotatoBoostCatalog.forLoaderAndVersion(ModLoader.VANILLA, "1.21.1")
        assertFalse(vanilla.any { it.modrinthSlug == "renderscale" })
    }
}
