package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SodiumMobileProfileTest {

    @Test
    fun `chunk builder threads scale with the core count but never saturate the chip`() {
        assertEquals(2, SodiumMobileProfile.chunkBuilderThreads(4))
        // 8-core entry chips (2 big + 6 little): 4 workers piled onto little
        // cores and starved the render thread; 2 took minutes to catch up
        // after world entry. 3 is the balance.
        assertEquals(3, SodiumMobileProfile.chunkBuilderThreads(8))
        assertEquals(3, SodiumMobileProfile.chunkBuilderThreads(10))
        assertEquals(3, SodiumMobileProfile.chunkBuilderThreads(12))
        assertEquals(2, SodiumMobileProfile.chunkBuilderThreads(6))
    }

    @Test
    fun `merge inserts the mobile keys into an existing performance object`() {
        val existing = """
            {
              "quality": { "weather_quality": "FANCY" },
              "performance": {
                "chunk_builder_threads": 8,
                "some_future_key": 42
              }
            }
        """.trimIndent()

        val merged = SodiumMobileProfile.merge(existing, cpuCores = 8)
        assertNotNull(merged)
        // Mobile thread cap wins over Sodium's desktop default (cores).
        assertTrue(merged!!.contains("\"chunk_builder_threads\": 3"))
        assertFalse(merged.contains("\"chunk_builder_threads\": 8"))
        // Render-ahead limit is added even though Sodium never wrote it.
        assertTrue(merged.contains("\"cpu_render_ahead_limit\": 3"))
        // Unknown keys and untouched sections survive.
        assertTrue(merged.contains("\"some_future_key\": 42"))
        assertTrue(merged.contains("\"weather_quality\": \"FANCY\""))
        // Still valid JSON envelope for Sodium's parser.
        assertEquals(merged.count { it == '{' }, merged.count { it == '}' })
    }

    @Test
    fun `merge is idempotent once the profile is applied`() {
        val merged = SodiumMobileProfile.merge(
            """{ "performance": { "chunk_builder_threads": 8 } }""",
            cpuCores = 8
        )
        assertNotNull(merged)
        assertNull(SodiumMobileProfile.merge(merged!!, cpuCores = 8))
    }

    @Test
    fun `merge adds the performance keys to an empty object`() {
        val merged = SodiumMobileProfile.merge("""{ "performance": { } }""", cpuCores = 8)
        assertNotNull(merged)
        assertTrue(merged!!.contains("\"chunk_builder_threads\": 3"))
        assertTrue(merged.contains("\"use_fog_occlusion\": true"))
        assertEquals(merged.count { it == '{' }, merged.count { it == '}' })
    }

    @Test
    fun `merge leaves a config without a performance object untouched`() {
        assertNull(SodiumMobileProfile.merge("""{ "quality": { "leaves_quality": "FAST" } }""", 8))
        assertNull(SodiumMobileProfile.merge("not json at all", 8))
    }

    @Test
    fun `seeded config carries the mobile performance profile`() {
        val json = SodiumMobileProfile.seedJson(4)
        assertTrue(json.contains("\"chunk_builder_threads\": 4"))
        assertTrue(json.contains("\"cpu_render_ahead_limit\": 3"))
        assertTrue(json.contains("\"always_defer_chunk_updates\": true"))
        assertEquals(json.count { it == '{' }, json.count { it == '}' })
        // No trailing comma before the closing brace — Sodium's parser is strict.
        assertFalse(json.contains(",\n  }"))
    }

    @Test
    fun `apply only touches instances that actually have Sodium`() {
        val dir = createTempDir()
        try {
            assertEquals(false, SodiumMobileProfile.apply(dir, 8))
            assertFalse(File(dir, "config/sodium-options.json").exists())

            File(dir, "mods").mkdirs()
            File(dir, "mods/sodium-fabric-0.9.2.jar").writeText("jar")
            assertTrue(SodiumMobileProfile.apply(dir, 8))
            val written = File(dir, "config/sodium-options.json").readText()
            assertTrue(written.contains("\"chunk_builder_threads\": 3"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `entry-level silicon caps sodium builders at two threads`() {
        // T606 class: two big cores in total. Three builders plus the
        // render thread and the integrated-server tick oversubscribe
        // them; every mobile pack ships 2 for exactly this silicon.
        assertEquals(2, SodiumMobileProfile.chunkBuilderThreads(8, entryLevelSoc = true))
        assertEquals(2, SodiumMobileProfile.chunkBuilderThreads(4, entryLevelSoc = true))
        // Non-entry 8-core phones keep the previous balance.
        assertEquals(3, SodiumMobileProfile.chunkBuilderThreads(8, entryLevelSoc = false))
        // The merge path carries the same cap into the written config.
        val merged = SodiumMobileProfile.merge(
            "{ \"performance\": { \"chunk_builder_threads\": 8 } }",
            cpuCores = 8,
            entryLevelSoc = true
        )
        assertNotNull(merged)
        assertTrue(merged!!.contains("\"chunk_builder_threads\": 2"))
    }
}
