package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.PerformanceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The detail profile is the half of the frame budget that resolution cannot buy back.
 *
 * These cases are the field reports: a profile that "renders at 60%" and still sits at
 * 30-50 FPS because options.txt had Fancy graphics, clouds and full mipmaps; and an
 * explicit player choice that must never be overwritten by the tier default.
 */
class VideoDetailProfileTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `auto follows the tier`() {
        assertEquals(VideoDetailProfile.Quality.PERFORMANCE, VideoDetailProfile.resolve("auto", PerformanceTier.POTATO))
        assertEquals(VideoDetailProfile.Quality.PERFORMANCE, VideoDetailProfile.resolve("auto", PerformanceTier.LOW))
        assertEquals(VideoDetailProfile.Quality.BALANCED, VideoDetailProfile.resolve("auto", PerformanceTier.BALANCED))
        assertEquals(VideoDetailProfile.Quality.QUALITY, VideoDetailProfile.resolve("auto", PerformanceTier.HIGH))
    }

    @Test
    fun `an explicit choice always wins over the tier`() {
        assertEquals(VideoDetailProfile.Quality.QUALITY, VideoDetailProfile.resolve("quality", PerformanceTier.POTATO))
        assertEquals(VideoDetailProfile.Quality.PERFORMANCE, VideoDetailProfile.resolve("PERFORMANCE", PerformanceTier.HIGH))
        // Junk falls back to auto, never to an accidental "quality".
        assertEquals(VideoDetailProfile.Quality.PERFORMANCE, VideoDetailProfile.resolve("ultra", PerformanceTier.LOW))
    }

    @Test
    fun `performance turns the expensive detail off`() {
        val keys = VideoDetailProfile.keysFor(VideoDetailProfile.Quality.PERFORMANCE, "1.21.1", 4096)
        assertEquals("0", keys["graphicsMode"])
        assertEquals("false", keys["ao"])
        assertEquals("false", keys["renderClouds"])
        assertEquals("2", keys["particles"])
        assertEquals("false", keys["entityShadows"])
        assertEquals("0.4", keys["entityDistanceScaling"])
        // 1.3.18: view-bobbing and full-strength screen/FOV effects are re-asserted
        // on Performance (were creation-time only, lost on any options rewrite).
        assertEquals("false", keys["bobView"])
        assertEquals("0.0", keys["screenEffectScale"])
        assertEquals("0.0", keys["fovEffectScale"])
        assertEquals("0.0", keys["glintStrength"])
        // Mipmaps stay: they cut sampling cost at distance. Only sub-3 GB loses them.
        assertEquals("2", keys["mipmapLevels"])
        assertEquals("0", VideoDetailProfile.keysFor(VideoDetailProfile.Quality.PERFORMANCE, "1.21.1", 2048)["mipmapLevels"])
        // Threaded chunk updates: rebuilds stay off the render loop (1.16.2+).
        assertEquals("0", keys["prioritizeChunkUpdates"])
        assertEquals(
            "0",
            VideoDetailProfile.keysFor(VideoDetailProfile.Quality.BALANCED, "1.21.1", 4096)["prioritizeChunkUpdates"]
        )
    }

    @Test
    fun `tier-aware final pass does not undo the optimizer`() {
        val high = VideoDetailProfile.keysFor(
            VideoDetailProfile.Quality.QUALITY,
            "1.21.1",
            deviceTotalRamMb = 5000,
            tier = PerformanceTier.HIGH
        )
        assertEquals("3", high["mipmapLevels"])

        val potato = VideoDetailProfile.keysFor(
            VideoDetailProfile.Quality.PERFORMANCE,
            "1.21.1",
            deviceTotalRamMb = 4096,
            tier = PerformanceTier.POTATO
        )
        assertEquals("1", potato["biomeBlendRadius"])
        assertEquals("0.4", potato["entityDistanceScaling"])

        val low = VideoDetailProfile.keysFor(
            VideoDetailProfile.Quality.PERFORMANCE,
            "1.21.1",
            deviceTotalRamMb = 4096,
            tier = PerformanceTier.LOW
        )
        assertEquals("0", low["biomeBlendRadius"])
        assertEquals("0.6", low["entityDistanceScaling"])
    }

    @Test
    fun `quality keeps vanilla detail`() {
        val keys = VideoDetailProfile.keysFor(VideoDetailProfile.Quality.QUALITY, "1.21.1", 8192)
        assertEquals("1", keys["graphicsMode"])
        assertEquals("true", keys["ao"])
        assertEquals("true", keys["renderClouds"])
        assertEquals("0", keys["particles"])
        assertEquals("true", keys["entityShadows"])
        assertEquals("4", keys["mipmapLevels"])
        // Quality does not manage chunk-update scheduling.
        assertFalse(keys.containsKey("prioritizeChunkUpdates"))
    }

    @Test
    fun `keys are version gated`() {
        // 1.13 has no mipmap-independent graphics switch split, no biomeBlendRadius or
        // entityDistanceScaling; it uses fancyGraphics and ao:0..2.
        val old = VideoDetailProfile.keysFor(VideoDetailProfile.Quality.PERFORMANCE, "1.13.2", 4096)
        assertEquals("false", old["fancyGraphics"])
        assertFalse(old.containsKey("graphicsMode"))
        assertFalse(old.containsKey("entityDistanceScaling"))
        assertFalse(old.containsKey("biomeBlendRadius"))
        // syncChunkWrites arrived in 1.14.
        assertFalse(old.containsKey("syncChunkWrites"))
        // prioritizeChunkUpdates arrived in 1.16.2.
        assertFalse(old.containsKey("prioritizeChunkUpdates"))
        assertFalse(
            VideoDetailProfile.keysFor(VideoDetailProfile.Quality.PERFORMANCE, "1.16.1", 4096)
                .containsKey("prioritizeChunkUpdates")
        )
        assertTrue(VideoDetailProfile.keysFor(VideoDetailProfile.Quality.PERFORMANCE, "1.14.4")["syncChunkWrites"] == "false")
    }

    @Test
    fun `apply is idempotent and only rewrites when a value differs`() {
        val dir = temp.newFolder("profile")
        val file = java.io.File(dir, "options.txt")
        file.writeText("renderDistance:4\nmaxFps:60\ngraphicsMode:1\n")

        // First call changes graphicsMode and adds the rest.
        assertTrue(VideoDetailProfile.apply(dir, VideoDetailProfile.Quality.PERFORMANCE, "1.21.1", 4096))
        val afterFirst = file.readText()
        assertTrue(afterFirst.contains("graphicsMode:0"))
        assertTrue(afterFirst.contains("renderClouds:false"))
        // Keys this object does not own are preserved.
        assertTrue(afterFirst.contains("renderDistance:4"))
        assertTrue(afterFirst.contains("maxFps:60"))

        // Second call has nothing to do: no write, no backup churn.
        assertFalse(VideoDetailProfile.apply(dir, VideoDetailProfile.Quality.PERFORMANCE, "1.21.1", 4096))
        assertEquals(afterFirst, file.readText())
    }
}
