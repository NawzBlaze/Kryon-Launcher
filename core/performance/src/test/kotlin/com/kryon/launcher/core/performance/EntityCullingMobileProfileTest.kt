package com.kryon.launcher.core.performance

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EntityCullingMobileProfileTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `merge replaces the stock trace distance and preserves other keys`() {
        val existing = """
            {
              "configVersion": 9,
              "safeMode": true,
              "tracingDistance": 128,
              "tickCulling": true,
              "hitboxLimit": 50
            }
        """.trimIndent()

        val merged = EntityCullingMobileProfile.merge(existing, tracingDistance = 48)
        assertNotNull(merged)
        assertTrue(merged!!.contains("\"tracingDistance\": 48"))
        assertFalse(merged.contains("\"tracingDistance\": 128"))
        // The player's other settings survive untouched.
        assertTrue(merged.contains("\"safeMode\": true"))
        assertTrue(merged.contains("\"hitboxLimit\": 50"))
        assertTrue(merged.contains("\"configVersion\": 9"))
    }

    @Test
    fun `merge inserts the key when the mod never wrote it`() {
        val merged = EntityCullingMobileProfile.merge("{ \"safeMode\": false }", tracingDistance = 64)
        assertNotNull(merged)
        assertTrue(merged!!.contains("\"tracingDistance\": 64"))
        assertTrue(merged.contains("\"safeMode\": false"))
    }

    @Test
    fun `merge is idempotent and rejects unbalanced text`() {
        assertNull(
            EntityCullingMobileProfile.merge("{ \"tracingDistance\": 48 }", tracingDistance = 48)
        )
        assertNull(
            EntityCullingMobileProfile.merge("{ \"tracingDistance\": 128", tracingDistance = 48)
        )
    }

    @Test
    fun `apply seeds a minimal config when the jar is present`() {
        val dir = tempFolder.newFolder()
        File(File(dir, "mods").apply { mkdirs() }, "entityculling-fabric-1.7.0.jar").writeText("x")

        assertTrue(EntityCullingMobileProfile.isEnabledIn(dir))
        assertTrue(EntityCullingMobileProfile.apply(dir, tracingDistance = 48))

        val written = File(dir, "config/entityculling.json").readText()
        assertTrue(written.contains("\"tracingDistance\": 48"))
        // Second launch with the same distance changes nothing.
        assertFalse(EntityCullingMobileProfile.apply(dir, tracingDistance = 48))
    }

    @Test
    fun `apply is a no-op without the jar or with a disabled jar`() {
        val dir = tempFolder.newFolder()
        assertFalse(EntityCullingMobileProfile.apply(dir, tracingDistance = 48))
        assertFalse(File(dir, "config/entityculling.json").exists())

        val dir2 = tempFolder.newFolder()
        File(File(dir2, "mods").apply { mkdirs() }, "entityculling-fabric-1.7.0.jar.disabled").writeText("x")
        assertFalse(EntityCullingMobileProfile.isEnabledIn(dir2))
        assertFalse(EntityCullingMobileProfile.apply(dir2, tracingDistance = 48))
    }
}
