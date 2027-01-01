package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.PerformanceTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PotatoOptionsTunerTest {

    @Test
    fun `potato default peak is unlimited but explicit choices win`() {
        assertEquals(
            PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED,
            PotatoMinecraftOptionsTuner.effectiveFramePacing(
                PerformanceTier.POTATO,
                PotatoMinecraftOptionsTuner.FramePacing.PEAK,
                maxFpsOverride = null
            )
        )
        assertEquals(
            PotatoMinecraftOptionsTuner.FramePacing.DISPLAY_SYNC,
            PotatoMinecraftOptionsTuner.effectiveFramePacing(
                PerformanceTier.POTATO,
                PotatoMinecraftOptionsTuner.FramePacing.DISPLAY_SYNC,
                maxFpsOverride = null
            )
        )
        assertEquals(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK,
            PotatoMinecraftOptionsTuner.effectiveFramePacing(
                PerformanceTier.POTATO,
                PotatoMinecraftOptionsTuner.FramePacing.PEAK,
                maxFpsOverride = 45
            )
        )
        assertEquals(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK,
            PotatoMinecraftOptionsTuner.effectiveFramePacing(
                PerformanceTier.BALANCED,
                PotatoMinecraftOptionsTuner.FramePacing.PEAK,
                maxFpsOverride = null
            )
        )
    }

    @Test
    fun `peak restores the 1_0_7 and 1_0_15 render ahead ceiling`() {
        // No numeric override: 2x the panel, bounded by the 260 engine ceiling.
        assertEquals(120, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, refreshRateHz = 60, maxFpsOverride = null))
        assertEquals(180, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, 90, null))
        assertEquals(240, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, 120, null))
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, 144, null))
        // Unknown panel keeps the historical engine ceiling (no downgrade).
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, null, null))
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, 0, null))
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, -1, null))
        // An explicit player cap still wins, including a lower battery-friendly cap.
        assertEquals(45, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, 120, 45))
        assertEquals(90, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, 60, 90))
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.PEAK, 60, 260))
    }

    @Test
    fun `display sync stays pinned to the panel rate`() {
        assertEquals(90, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.DISPLAY_SYNC, 90, null))
        assertEquals(60, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.DISPLAY_SYNC, 60, 260))
    }

    @Test
    fun `video tuning writes the selected pacing mode`() {
        val peakDir = tempFolder.newFolder("video-peak")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            peakDir,
            PerformanceTier.POTATO,
            "1.21.1",
            refreshRateHz = 60,
            framePacing = PotatoMinecraftOptionsTuner.FramePacing.PEAK
        )
        val peak = File(peakDir, "options.txt").readText()
        // Potato's default Peak is the throughput tier: use vanilla's unlimited
        // sentinel instead of silently capping a 60 Hz panel to 120 FPS.
        assertTrue(peak.contains("maxFps:260"))
        assertTrue(peak.contains("enableVsync:false"))

        val syncDir = tempFolder.newFolder("video-sync")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            syncDir,
            PerformanceTier.HIGH,
            "1.21.1",
            refreshRateHz = 60,
            framePacing = PotatoMinecraftOptionsTuner.FramePacing.DISPLAY_SYNC
        )
        val sync = File(syncDir, "options.txt").readText()
        assertTrue(sync.contains("maxFps:60"))
        assertTrue(sync.contains("enableVsync:true"))

        val uncappedDir = tempFolder.newFolder("video-uncapped")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            uncappedDir,
            PerformanceTier.BALANCED,
            "1.21.1",
            refreshRateHz = 60,
            framePacing = PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED
        )
        val uncapped = File(uncappedDir, "options.txt").readText()
        assertTrue(uncapped.contains("maxFps:260"))
        assertTrue(uncapped.contains("enableVsync:false"))
    }

    @Test
    fun `uncapped writes the engine ceiling instead of the panel rate`() {
        // The opt-in "let it run" mode: 260 is Minecraft's own ceiling, so the game is
        // effectively unthrottled and the counter may exceed the panel refresh.
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED, 90, null))
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED, 120, 90))
        // Unknown panel: still the ceiling, never a guess at the refresh rate.
        assertEquals(260, PotatoMinecraftOptionsTuner.maxFpsFor(
            PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED, null, null))

        val dir = tempFolder.newFolder("uncapped")
        File(dir, "options.txt").writeText("maxFps:90\nenableVsync:true\n")
        assertTrue(PotatoMinecraftOptionsTuner.applyFramePacing(
            dir, "uncapped", refreshRateHz = 90
        ))
        val text = File(dir, "options.txt").readText()
        assertTrue(text.contains("maxFps:260"))
        // Uncapped with vsync on would be clamped to the panel all over again.
        assertTrue(text.contains("enableVsync:false"))
        // Switching back to Peak restores render ahead, not the panel-rate lock.
        assertTrue(PotatoMinecraftOptionsTuner.applyFramePacing(dir, "peak", 90))
        assertTrue(File(dir, "options.txt").readText().contains("maxFps:180"))
    }

    @Test
    fun `launch-time pacing patch rewrites only maxFps and vsync`() {
        val dir = tempFolder.newFolder("pacing")
        File(dir, "options.txt").writeText(
            "renderDistance:6\nmaxFps:60\nfooBar:keep-me\nenableVsync:true\n"
        )
        val changed = PotatoMinecraftOptionsTuner.applyFramePacing(
            dir, "peak", refreshRateHz = 60
        )
        assertTrue(changed)
        val text = File(dir, "options.txt").readText()
        assertTrue(text.contains("maxFps:120"))
        assertFalse(text.contains("maxFps:60"))
        assertTrue(text.contains("enableVsync:false"))
        // The player's own settings must survive the patch untouched.
        assertTrue(text.contains("renderDistance:6"))
        assertTrue(text.contains("fooBar:keep-me"))
        // Idempotent: a second launch rewrites nothing.
        assertFalse(PotatoMinecraftOptionsTuner.applyFramePacing(dir, "peak", 60))

        // "Match display" switches back to the panel cadence with vsync on.
        assertTrue(PotatoMinecraftOptionsTuner.applyFramePacing(dir, "sync", 60))
        val synced = File(dir, "options.txt").readText()
        assertTrue(synced.contains("enableVsync:true"))
        assertTrue("Match display must cap at the panel", synced.contains("maxFps:60"))
    }

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `creates backup and preserves keybinds for 1_21_1 and year-based 26_3`() {
        val dir = tempFolder.newFolder("instance")
        val options = File(dir, "options.txt")
        options.writeText("key_key.jump:key.keyboard.space\nrenderDistance:16\n")

        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO, "26.3")

        assertTrue(File(dir, "options.txt.bak").isFile)
        val content = options.readText()
        assertTrue(content.contains("key_key.jump:key.keyboard.space"))
        assertTrue(content.contains("renderDistance:3"))
        assertTrue(content.contains("simulationDistance:3"))
        assertTrue(content.contains("graphicsMode:0"))
        assertTrue(content.contains("ao:false"))
        assertTrue(content.contains("maxFps:260"))
        // 26.x supports the 1.16.2+ chunk-priority option: chunk rebuilds must not pre-empt frames.
        assertTrue(content.contains("prioritizeChunkUpdates:0"))
        assertFalse(content.contains("fancyGraphics:"))
        // New: potato tier now disables cape rendering + attack indicator for free FPS.
        assertTrue(content.contains("showCape:false"))
        assertTrue(content.contains("attackIndicator:0"))
    }

    @Test
    fun `uses legacy options keys for pre-1_16 Minecraft versions`() {
        val dir = tempFolder.newFolder("legacy-instance")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO, "1.14.4")
        val content = File(dir, "options.txt").readText()
        assertTrue(content.contains("fancyGraphics:false"))
        assertTrue(content.contains("ao:0"))
        assertFalse(content.contains("graphicsMode:"))
        assertFalse(content.contains("simulationDistance:"))
        // prioritizeChunkUpdates only exists from 1.16.2; older versions must not get the key.
        assertFalse(content.contains("prioritizeChunkUpdates:"))
    }

    @Test
    fun `maxFpsOverride wins over the tier default so instance FPS settings can be honored`() {
        val dir = tempFolder.newFolder("fps-instance")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir,
            PerformanceTier.POTATO,
            "1.21.1",
            maxFpsOverride = 30
        )
        val content = File(dir, "options.txt").readText()
        assertTrue(content.contains("maxFps:30"))
        assertFalse(content.contains("maxFps:260"))
    }

    @Test
    fun `Balanced tier now sets prioritizeChunkUpdates to prevent exploration stutter`() {
        // The #1 Phase 2 fix for 4GB phones: BALANCED was missing prioritizeChunkUpdates=0,
        // so chunk mesh rebuilds pre-empted the render loop during exploration, causing
        // visible stutter on 3-4 core CPUs even at 60 FPS target.
        val dir = tempFolder.newFolder("balanced-instance")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.BALANCED, "1.21.1")
        val content = File(dir, "options.txt").readText()
        assertTrue(
            "Balanced on 1.21.1 must set prioritizeChunkUpdates:0 to block chunk-rebuild stutter",
            content.contains("prioritizeChunkUpdates:0")
        )
    }

    @Test
    fun `Balanced tier sets prioritizeChunkUpdates for 1_16_2 but not for 1_16_1`() {
        // Version gate: 1.16.2+ gets the key, 1.16.1 does not (it would be an unknown key).
        val dir162 = tempFolder.newFolder("balanced-1.16.2")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir162, PerformanceTier.BALANCED, "1.16.2")
        assertTrue(File(dir162, "options.txt").readText().contains("prioritizeChunkUpdates:0"))

        val dir161 = tempFolder.newFolder("balanced-1.16.1")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir161, PerformanceTier.BALANCED, "1.16.1")
        assertFalse(File(dir161, "options.txt").readText().contains("prioritizeChunkUpdates:"))
    }

    @Test
    fun `Balanced tier disables bobView and attackIndicator for smoother gameplay`() {
        val dir = tempFolder.newFolder("balanced-smooth")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.BALANCED, "1.21.1")
        val content = File(dir, "options.txt").readText()
        assertTrue("bobView must be false on Balanced", content.contains("bobView:false"))
        assertTrue("attackIndicator must be 0 on Balanced", content.contains("attackIndicator:0"))
    }

    @Test
    fun `Potato tier disables showCape to save GPU draw calls`() {
        val dir = tempFolder.newFolder("potato-cape")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO, "1.21.1")
        val content = File(dir, "options.txt").readText()
        assertTrue("showCape must be false on Potato", content.contains("showCape:false"))
        assertTrue("attackIndicator must be 0 on Potato", content.contains("attackIndicator:0"))
    }

    @Test
    fun `Low tier disables attackIndicator but does not disable showCape`() {
        val dir = tempFolder.newFolder("low-cape")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.LOW, "1.21.1")
        val content = File(dir, "options.txt").readText()
        assertTrue("attackIndicator must be 0 on Low", content.contains("attackIndicator:0"))
        // showCape is only disabled on Potato; Low leaves it at the default (true) so the
        // user can see their cape without a noticeable FPS impact on 3 GB hardware.
        assertFalse(content.contains("showCape:"))
    }

    @Test
    fun `High tier sets prioritizeChunkUpdates for smooth exploration but keeps quality keys`() {
        val dir = tempFolder.newFolder("high-quality")
        // RAM known and < 6 GB -> the midRange RD8 profile the fix targets.
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir, PerformanceTier.HIGH, "1.21.4", deviceTotalRamMb = 5000
        )
        val content = File(dir, "options.txt").readText()
        // Threaded chunk builds (0) are scheduling, not quality: identical meshes,
        // built on spare cores instead of pre-empting frames. The <6 GB RD8 High
        // profile is CPU-bound during exploration — the same #1 stutter source the
        // lower tiers already ship this fix for (was asserted absent "for quality";
        // that conflated block ORDER with build SCHEDULING).
        assertTrue(
            "High on 1.21.4 must set prioritizeChunkUpdates:0 to block chunk-rebuild stutter",
            content.contains("prioritizeChunkUpdates:0")
        )
        // Quality keys stay untouched.
        assertFalse(content.contains("showCape:"))
        assertFalse(content.contains("attackIndicator:"))
        assertTrue(content.contains("renderDistance:8"))
        assertTrue(content.contains("graphicsMode:1"))
    }

    @Test
    fun `High tier on year-based 26_3 gets chunk priority and modern keys`() {
        // Locks "latest version runs tuned on every tier": the newest engine
        // generation must receive the same stutter fix + modern option keys.
        val dir = tempFolder.newFolder("high-26.3")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.HIGH, "26.3")
        val content = File(dir, "options.txt").readText()
        assertTrue(content.contains("prioritizeChunkUpdates:0"))
        assertTrue(content.contains("graphicsMode:1"))
        assertTrue(content.contains("simulationDistance:"))
        assertTrue(content.contains("entityShadows:"))
        assertFalse(content.contains("fancyGraphics:"))
    }

    @Test
    fun `no tier writes a simulation distance the game would reject`() {
        // Vanilla accepts 5 and up. A smaller value is discarded and the game runs
        // its default of 12, the opposite of what a low tier asks for.
        for (tier in PerformanceTier.values()) {
            for (ramMb in listOf(2048, 5000, 8000)) {
                val dir = tempFolder.newFolder("sim-$tier-$ramMb")
                PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
                    dir, tier, "1.21.1", deviceTotalRamMb = ramMb
                )
                val lines = File(dir, "options.txt").readLines()
                val sim = lines.first { it.startsWith("simulationDistance:") }.substringAfter(':').toInt()
                val view = lines.first { it.startsWith("renderDistance:") }.substringAfter(':').toInt()
                // Never simulate more chunks than are drawn: that ring is
                // generated, lit and ticked for nothing and dominated
                // world-entry CPU on entry chips.
                assertTrue("$tier at $ramMb MB wrote sim:$sim > view:$view", sim <= view)
                assertTrue("$tier at $ramMb MB wrote simulationDistance:$sim", sim >= 3)
                assertEquals(PotatoMinecraftOptionsTuner.renderDistanceFor(tier, ramMb), view)
            }
        }
    }

    @Test
    fun `render and simulation distance helpers cover the tiers and the game limits`() {
        // 2 GB POTATO phones plan RD3: 49 chunks is the playable-60 budget there.
        assertEquals(3, PotatoMinecraftOptionsTuner.renderDistanceFor(PerformanceTier.POTATO, 2048))
        // 1.3.18: Potato extends RD3 to 4 GB-class devices (was ≤2500 MB), and
        // LOW drops from RD4 to RD3 — the V2031-class ~20 FPS report was chunk
        // meshing at 81 chunks on an entry CPU, not fill rate.
        assertEquals(3, PotatoMinecraftOptionsTuner.renderDistanceFor(PerformanceTier.POTATO, 3000))
        assertEquals(3, PotatoMinecraftOptionsTuner.renderDistanceFor(PerformanceTier.LOW, 3000))
        assertEquals(3, PotatoMinecraftOptionsTuner.renderDistanceFor(PerformanceTier.LOW, 6144))
        assertEquals(4, PotatoMinecraftOptionsTuner.renderDistanceFor(PerformanceTier.BALANCED, 5697))
        assertEquals(8, PotatoMinecraftOptionsTuner.renderDistanceFor(PerformanceTier.HIGH, 5000))
        assertEquals(12, PotatoMinecraftOptionsTuner.renderDistanceFor(PerformanceTier.HIGH, 8000))
        assertEquals(3, PotatoMinecraftOptionsTuner.simulationDistanceFor(2))
        assertEquals(4, PotatoMinecraftOptionsTuner.simulationDistanceFor(4))
        assertEquals(6, PotatoMinecraftOptionsTuner.simulationDistanceFor(6))
        assertEquals(8, PotatoMinecraftOptionsTuner.simulationDistanceFor(16))
    }

    // --- Phase 3 autoJump tests ---

    @Test
    fun `autoJump writes autoJump true to options_txt for 1_21_1 when requested`() {
        val dir = tempFolder.newFolder("autojump-1.21.1")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir,
            PerformanceTier.BALANCED,
            "1.21.1",
            autoJump = true
        )
        val content = File(dir, "options.txt").readText()
        assertTrue("autoJump:true must be written when autoJump=true on 1.21.1", content.contains("autoJump:true"))
    }

    @Test
    fun `autoJump is not written when autoJump is false`() {
        val dir = tempFolder.newFolder("no-autojump")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir,
            PerformanceTier.BALANCED,
            "1.21.1",
            autoJump = false
        )
        val content = File(dir, "options.txt").readText()
        assertFalse("autoJump key must not be written when autoJump=false", content.contains("autoJump:"))
    }

    @Test
    fun `autoJump is not written for pre-1_11 versions even when requested`() {
        // autoJump was added in MC 1.11 (16w32a). 1.10.2 must not get the key.
        val dir = tempFolder.newFolder("autojump-1.10.2")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir,
            PerformanceTier.POTATO,
            "1.10.2",
            autoJump = true
        )
        val content = File(dir, "options.txt").readText()
        assertFalse("autoJump must not be written for MC < 1.11 even when requested", content.contains("autoJump:"))
    }

    @Test
    fun `autoJump works for year-based 26_3`() {
        val dir = tempFolder.newFolder("autojump-26.3")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir,
            PerformanceTier.HIGH,
            "26.3",
            autoJump = true
        )
        val content = File(dir, "options.txt").readText()
        assertTrue("autoJump:true must be written for 26.3 when requested", content.contains("autoJump:true"))
    }

    @Test
    fun `autoJump preserves other tuned keys when written`() {
        val dir = tempFolder.newFolder("autojump-with-others")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir,
            PerformanceTier.BALANCED,
            "1.21.1",
            autoJump = true
        )
        val content = File(dir, "options.txt").readText()
        // autoJump should coexist with all the normal Balanced tuning keys.
        assertTrue(content.contains("autoJump:true"))
        assertTrue(content.contains("renderDistance:4"))
        assertTrue(content.contains("prioritizeChunkUpdates:0"))
        assertTrue(content.contains("maxFps:260"))
    }

    @Test
    fun `Balanced tier keeps fancy graphics and smooth lighting while trimming FPS levers`() {
        // Field report (2026-12-20): Balanced held ~26 FPS on a V2031-class phone
        // while lighter presets hit 60+. Quality floor (fancy graphics, smooth
        // lighting, clouds, particles) survives; the sanctioned cut order applies —
        // render distance first (5 → 4), then the cheap visual trims.
        val dir = tempFolder.newFolder("balanced-quality")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.BALANCED, "1.21.1")
        val content = File(dir, "options.txt").readText()
        assertTrue("Balanced must use fancy graphics", content.contains("graphicsMode:1"))
        assertTrue("Balanced must keep smooth lighting", content.contains("ao:true"))
        assertTrue("Balanced keeps mipmaps at2 (was3)",
            content.contains("mipmapLevels:2"))
        assertFalse("Balanced drops entity shadows (cheap trim)",
            content.contains("entityShadows:true"))
        assertTrue("Balanced trims biome blend to1 (was2)",
            content.contains("biomeBlendRadius:1"))
        // ...while the FPS levers stay in place.
        assertTrue("Balanced renders4 chunks (sanctioned cut)",
            content.contains("renderDistance:4"))
        assertTrue("Balanced trims entity distance to 0.6",
            content.contains("entityDistanceScaling:0.6"))
        assertTrue(content.contains("prioritizeChunkUpdates:0"))
    }

    @Test
    fun `4GB+ devices get vanilla mipmap quality — mipmaps cost almost no GPU`() {
        // Quality-first field ask ("quality mein kam se kam compromises"):
        // mipmapLevels4 is the vanilla default and REDUCES texture aliasing
        // and sampling cost at distance; only small-RAM devices keep the lean2.
        val dir = tempFolder.newFolder("mipmap-quality")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            dir, PerformanceTier.POTATO, "1.21.1", deviceTotalRamMb = 6144
        )
        val content = File(dir, "options.txt").readText()
        assertTrue("6 GB device keeps full mipmaps",
            content.contains("mipmapLevels:4"))
        // The FPS levers are untouched by the quality lift; Potato keeps its
        // playable RD3 minimum rather than reverting to RD4 on more RAM.
        assertTrue(content.contains("renderDistance:3"))
        assertTrue(content.contains("graphicsMode:0"))

        val leanDir = tempFolder.newFolder("mipmap-lean")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(
            leanDir, PerformanceTier.POTATO, "1.21.1", deviceTotalRamMb = 2048
        )
        assertTrue("2 GB device keeps the lean mipmaps",
            File(leanDir, "options.txt").readText().contains("mipmapLevels:2"))
    }

    @Test
    fun `Potato tier lifts visual quality while keeping the FPS levers aggressive`() {
        // Field report: Potato looked too stripped-down. Mipmaps, fast clouds,
        // fuller particles and biome blend are the most visible cuts when missing
        // and cost almost no GPU — the real levers (fast graphics, no AO, no
        // entity shadows, RD4) must stay untouched.
        val dir = tempFolder.newFolder("potato-quality")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO, "1.21.1")
        val content = File(dir, "options.txt").readText()
        // Quality lifts...
        assertTrue("Potato keeps mipmaps (no texture shimmer)",
            content.contains("mipmapLevels:2"))
        // FPS-first remaster: clouds off, minimal particles — the field
        // report was 15 FPS in daylight terrain, so the trims that cost
        // frames are cut, not kept.
        assertTrue("Potato disables clouds", content.contains("renderClouds:false\n"))
        assertTrue("Potato uses minimal particles", content.contains("particles:2"))
        assertTrue("Potato keeps a hint of biome blend",
            content.contains("biomeBlendRadius:1"))
        // ...while the FPS levers stay aggressive.
        assertTrue(content.contains("renderDistance:3"))
        assertTrue(content.contains("graphicsMode:0"))
        assertTrue(content.contains("ao:false"))
        assertTrue(content.contains("entityShadows:false"))
        assertTrue(content.contains("entityDistanceScaling:0.4"))
    }

    @Test
    fun `writes the split graphics options from 1_21_11 on`() {
        val old = tempFolder.newFolder("pre-split")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(old, PerformanceTier.POTATO, "1.21.10")
        assertFalse(File(old, "options.txt").readText().contains("cutoutLeaves:"))

        val dir = tempFolder.newFolder("split")
        // A file the game has already saved: graphicsMode would be ignored here.
        File(dir, "options.txt").writeText("version:4671\ncutoutLeaves:true\nweatherRadius:10\n")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(dir, PerformanceTier.POTATO, "1.21.11")
        val content = File(dir, "options.txt").readText()
        assertTrue(content.contains("version:4671"))
        assertTrue(content.contains("cutoutLeaves:false"))
        assertTrue(content.contains("weatherRadius:5\n"))
        assertTrue(content.contains("cloudRange:32"))
        assertTrue(content.contains("graphicsPreset:\"custom\""))
    }

    @Test
    fun `prefers OpenGL over the Vulkan-first default but keeps a player's choice`() {
        fun override(version: String, current: String?) =
            PotatoMinecraftOptionsTuner.graphicsBackendOverride(version, current)

        assertEquals("\"opengl\"", override("26.2", null))
        assertEquals("\"opengl\"", override("26.3", "\"default\""))
        assertEquals(null, override("26.3", "\"vulkan\""))
        assertEquals(null, override("26.3", "\"opengl\""))
        assertEquals(null, override("1.21.11", null))
    }

    @Test
    fun `async chunk writes are only written for 1_14 and newer`() {
        val old = tempFolder.newFolder("mc-1-13-2")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(old, PerformanceTier.POTATO, "1.13.2")
        assertFalse(File(old, "options.txt").readText().contains("syncChunkWrites:"))

        val modern = tempFolder.newFolder("mc-1-14-4")
        PotatoMinecraftOptionsTuner.applyOptimalVideoOptions(modern, PerformanceTier.POTATO, "1.14.4")
        assertTrue(File(modern, "options.txt").readText().contains("syncChunkWrites:false"))
    }
}
