package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The "why is my FPS low" rules. Each case here is a report the team actually gets: a stale
 * `maxFps`, missing Sodium, GL4ES on a driver that could run MobileGlues, a heap that invites
 * the low-memory killer, a render distance set for a flagship.
 */
class PerformanceDiagnosisTest {

    private fun facts(
        panelHz: Int = 90,
        tier: String = "LOW",
        renderer: String = "MOBILE_GLUES",
        gpuGlEsVersion: Int = 32,
        totalRamMb: Int = 4096,
        heapMb: Int = 1024,
        renderDistance: Int = 6,
        renderScalePercent: Int = 65,
        framePacing: String = "peak",
        modCount: Int = 20,
        hasSodium: Boolean = true,
        hasLithium: Boolean = true,
        maxFpsWritten: Int = 90,
        sustainedFps: Int = 78,
        averageFps: Int = 80,
        worstFps: Int = 55,
        sampleCount: Int = 240
    ) = PerformanceDiagnosis.Facts(
        panelHz = panelHz, tier = tier, renderer = renderer, gpuGlEsVersion = gpuGlEsVersion,
        totalRamMb = totalRamMb, heapMb = heapMb, renderDistance = renderDistance,
        renderScalePercent = renderScalePercent, framePacing = framePacing, modCount = modCount,
        hasSodium = hasSodium, hasLithium = hasLithium, maxFpsWritten = maxFpsWritten,
        sustainedFps = sustainedFps, averageFps = averageFps, worstFps = worstFps,
        sampleCount = sampleCount
    )

    private fun titles(facts: PerformanceDiagnosis.Facts) =
        PerformanceDiagnosis.diagnose(facts).map { it.title }

    @Test
    fun `a maxFps below the panel is the first thing to fix`() {
        val findings = PerformanceDiagnosis.diagnose(facts(maxFpsWritten = 30))
        assertEquals(PerformanceDiagnosis.Severity.BLOCKER, findings.first().severity)
        assertTrue(findings.first().title.contains("caps the game at 30 FPS"))
        assertTrue("the player is told exactly what to do", findings.first().action.contains("Frame cap"))

        // Uncapped writes 260 — that is not a stale cap and must not be reported as one.
        val uncapped = PerformanceDiagnosis.diagnose(facts(framePacing = "uncapped", maxFpsWritten = 260))
        assertFalse(uncapped.any { it.severity == PerformanceDiagnosis.Severity.BLOCKER })
        // A healthy session at the panel rate is reported as such, not as a problem.
        assertTrue(titles(facts(sustainedFps = 78)).any { it.contains("Holding the panel") })
    }

    @Test
    fun `a render-bound session says so with its own numbers`() {
        val forward = PerformanceDiagnosis.diagnose(facts(panelHz = 90, sustainedFps = 41, worstFps = 22))
        val title = forward.first { it.title.startsWith("Sustained") }
        assertTrue(title.title.contains("41 of 90 FPS"))
        assertTrue(title.title.contains("45%"))
        assertTrue(title.detail.contains("worst second 22"))
        assertEquals(PerformanceDiagnosis.Severity.WARNING, title.severity)
    }

    @Test
    fun `an unmeasured profile is told to measure, not given an invented verdict`() {
        val findings = PerformanceDiagnosis.diagnose(facts(sampleCount = 0, sustainedFps = 0, maxFpsWritten = 0))
        val titles = findings.map { it.title }
        assertTrue(titles.any { it.contains("No measured session yet") })
        assertFalse("no FPS verdict without samples", titles.any { it.startsWith("Sustained") })
    }

    @Test
    fun `missing Sodium is a warning, missing Lithium only a note`() {
        val noSodium = PerformanceDiagnosis.diagnose(facts(hasSodium = false))
        assertTrue(noSodium.any {
            it.severity == PerformanceDiagnosis.Severity.WARNING && it.title.contains("Sodium is not installed")
        })

        val noLithium = PerformanceDiagnosis.diagnose(facts(hasLithium = false))
        assertTrue(noLithium.any {
            it.severity == PerformanceDiagnosis.Severity.INFO && it.title.contains("Lithium")
        })
        // A vanilla profile (no mods at all) is not nagged about Sodium.
        val vanillaFindings = PerformanceDiagnosis.diagnose(
            facts(modCount = 0, hasSodium = false, hasLithium = false)
        )
        assertFalse(
            "titles were: " + vanillaFindings.joinToString { it.title },
            vanillaFindings.any { it.title.contains("Sodium") }
        )
    }

    @Test
    fun `GL4ES is a warning only when the driver could run MobileGlues`() {
        val capable = PerformanceDiagnosis.diagnose(facts(renderer = "GL4ES", gpuGlEsVersion = 32))
        val finding = capable.first { it.title.startsWith("Renderer") }
        assertEquals(PerformanceDiagnosis.Severity.WARNING, finding.severity)
        assertTrue(finding.action.contains("MobileGlues"))

        val capped = PerformanceDiagnosis.diagnose(facts(renderer = "GL4ES", gpuGlEsVersion = 30))
        val conservative = capped.first { it.title.startsWith("Renderer") }
        assertEquals(PerformanceDiagnosis.Severity.INFO, conservative.severity)
        assertTrue("nothing to switch to on an ES 3.0 driver", conservative.action.isEmpty())
    }

    @Test
    fun `heap, render distance and scale are judged against the device`() {
        // 3 GB phone with a 3 GB heap: the low-memory killer takes the game.
        assertTrue(titles(facts(totalRamMb = 3072, heapMb = 3072))
            .any { it.contains("is large for") })
        // A modded profile squeezed into 512 MB thrashes instead of running.
        assertTrue(titles(facts(heapMb = 512, modCount = 24)).any { it.contains("512 MB with 24 mods") })
        // 8 chunks on a Potato device is the cheapest trade the player can make.
        assertTrue(titles(facts(tier = "POTATO", renderDistance = 10)).any { it.contains("Render distance 10") })
        // ... and the same numbers on a High-tier device are not flagged.
        val high = titles(facts(tier = "HIGH", renderDistance = 10, renderScalePercent = 100, heapMb = 2560, totalRamMb = 8192))
        assertFalse(high.any { it.contains("Render distance") })
    }

    @Test
    fun `a 60 Hz panel is named as the ceiling it is`() {
        // The Vivo V2031 class: 60 Hz screen. 80-120 FPS is not a tuning problem there, and
        // the card must say so instead of implying a setting is holding it back.
        val findings = PerformanceDiagnosis.diagnose(facts(panelHz = 60, maxFpsWritten = 60, sustainedFps = 58))
        val ceiling = findings.first { it.title.contains("shows at most") }
        assertTrue(ceiling.title.contains("60 FPS"))
        assertTrue(ceiling.detail.contains("not visible"))
        // A 90 Hz panel is not described as a low ceiling.
        assertFalse(titles(facts(panelHz = 90)).any { it.contains("shows at most") })
    }

    @Test
    fun `max speed mode is offered when the profile is still heavier than the preset`() {
        // A 2 GB-class device rendering 65% at 6 chunks and measuring 22 of 60: the preset is
        // the cheapest remaining trade, and the card says so with the real numbers.
        val slow = PerformanceDiagnosis.diagnose(
            facts(panelHz = 60, totalRamMb = 2048, heapMb = 768, renderScalePercent = 65, renderDistance = 6,
                sustainedFps = 22, worstFps = 11, maxFpsWritten = 60)
        )
        val offer = slow.first { it.title.startsWith("Max speed mode") }
        assertEquals(PerformanceDiagnosis.Severity.WARNING, offer.severity)
        assertTrue(offer.title.contains("30% scale"))
        assertTrue(offer.detail.contains("measured 22 of 60 FPS"))

        // Already at the preset: nothing to offer.
        assertFalse(
            PerformanceDiagnosis.diagnose(
                facts(panelHz = 60, totalRamMb = 2048, renderScalePercent = 30, renderDistance = 2, sustainedFps = 22)
            ).any { it.title.startsWith("Max speed mode") }
        )
        // A device holding its panel is not nagged with it either.
        assertFalse(
            PerformanceDiagnosis.diagnose(facts(panelHz = 60, sustainedFps = 58, renderScalePercent = 75))
                .any { it.title.startsWith("Max speed mode") }
        )
    }

    @Test
    fun `findings are ordered with the blockers first and never invented`() {
        val messy = facts(maxFpsWritten = 30, hasSodium = false, renderer = "GL4ES", gpuGlEsVersion = 32)
        val findings = PerformanceDiagnosis.diagnose(messy)
        assertEquals(PerformanceDiagnosis.Severity.BLOCKER, findings.first().severity)
        // Severity is monotonic across the list, which is what the card relies on.
        assertTrue(findings.map { it.severity.ordinal }.zipWithNext().all { (a, b) -> a <= b })
        // A device we know nothing about still gets one honest line, not an empty card.
        assertTrue(PerformanceDiagnosis.diagnose(PerformanceDiagnosis.Facts()).isNotEmpty())
    }
}
