package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 4 copy-cleanup regression tests.
 *
 * Locks in the professional display names and summaries for [PerformanceTier] and
 * [ThemePreset] so the confusing pre-Phase-4 labels ("Minimal", "Higher game settings",
 * "Obsidian Violet", "AMOLED Potato Black") cannot silently return.
 */
class PerformanceModelsCopyTest {

    // --- PerformanceTier ---

    @Test
    fun `Potato tier display name is Potato not Minimal`() {
        // The enum is POTATO; calling the displayed label "Minimal" mixed metaphors and
        // confused users who saw "Potato" elsewhere (e.g. AMOLED theme). The display name
        // must now match the enum concept.
        assertEquals("Potato", PerformanceTier.POTATO.displayName)
    }

    @Test
    fun `High tier summary does not use the ungrammatical Higher`() {
        // "Higher game settings" was ungrammatical as a tier adjective.
        val summary = PerformanceTier.HIGH.summary
        assertTrue(
            "High tier summary must use 'High' not 'Higher': $summary",
            summary.startsWith("High ")
        )
        assertFalse(
            "High tier summary must not contain 'Higher': $summary",
            summary.contains("Higher")
        )
    }

    @Test
    fun `High tier describes graphics instead of promising high FPS`() {
        assertEquals("High graphics", PerformanceTier.HIGH.displayName)
        assertTrue(
            "High tier must explicitly avoid an FPS guarantee: ${PerformanceTier.HIGH.summary}",
            PerformanceTier.HIGH.summary.contains("not an FPS guarantee")
        )
    }

    @Test
    fun `uncapped profile label does not claim high FPS`() {
        val uncapped = performanceFpsCapLabel(260)
        assertEquals("No FPS cap", uncapped)
        assertFalse(uncapped.contains("High FPS"))
        assertEquals("≤60 FPS", performanceFpsCapLabel(60))
    }

    @Test
    fun `all tier summaries are non-empty and professional`() {
        PerformanceTier.entries.forEach { tier ->
            assertTrue(
                "${tier.name} summary must be non-empty",
                tier.summary.isNotBlank()
            )
            assertTrue(
                "${tier.name} summary must not contain lowercase 'potato' as an adjective: ${tier.summary}",
                !tier.summary.lowercase().startsWith("potato ")
            )
        }
    }

    @Test
    fun `tier display names are distinct`() {
        val names = PerformanceTier.entries.map { it.displayName }
        assertEquals(
            "Tier display names must be unique",
            names.distinct().size,
            names.size
        )
    }

    // --- ThemePreset ---

    @Test
    fun `default dark theme carries the Kryon Signature identity`() {
        assertEquals("Kryon Signature", ThemePreset.CATPPUCCIN_MOCHA.displayName)
        assertTrue(ThemePreset.CATPPUCCIN_MOCHA.description.contains("sage"))
        assertTrue(ThemePreset.CATPPUCCIN_MOCHA.description.contains("amber"))
    }

    @Test
    fun `AMOLED Black is the default theme and is listed first`() {
        // v1.0.23: the picker lists themes in enum order and the launcher defaults to
        // AMOLED, so the default must be the first entry a player sees.
        assertEquals(ThemePreset.AMOLED_POTATO, ThemePreset.entries.first())
        assertTrue(
            "AMOLED description must mention what it is for: ${ThemePreset.AMOLED_POTATO.description}",
            ThemePreset.AMOLED_POTATO.description.contains("OLED", ignoreCase = true)
        )
        assertFalse(ThemePreset.AMOLED_POTATO.isLight)
    }

    @Test
    fun `Catppuccin Latte theme uses its real name not Daylight Crisp`() {
        assertEquals("Catppuccin Latte", ThemePreset.CATPPUCCIN_LATTE.displayName)
    }

    @Test
    fun `AMOLED theme display name does not contain the word Potato`() {
        // "AMOLED Potato Black" mixed a performance tier into a theme name and doubled
        // "Black". The display name must be clean.
        val name = ThemePreset.AMOLED_POTATO.displayName
        assertFalse(
            "AMOLED theme must not contain 'Potato' in its display name: $name",
            name.contains("Potato", ignoreCase = true)
        )
    }

    @Test
    fun `theme display names are distinct`() {
        val names = ThemePreset.entries.map { it.displayName }
        assertEquals(
            "Theme display names must be unique",
            names.distinct().size,
            names.size
        )
    }

    @Test
    fun `exactly one theme is light`() {
        val lightThemes = ThemePreset.entries.filter { it.isLight }
        assertEquals(
            "Exactly one theme must be marked light (Catppuccin Latte)",
            1,
            lightThemes.size
        )
        assertEquals(ThemePreset.CATPPUCCIN_LATTE, lightThemes.first())
    }

    @Test
    fun `all theme descriptions are non-empty professional sentences`() {
        ThemePreset.entries.forEach { theme ->
            assertTrue(
                "${theme.name} description must be non-empty",
                theme.description.isNotBlank()
            )
            assertTrue(
                "${theme.name} description should be a sentence (length > 20): ${theme.description}",
                theme.description.length > 20
            )
        }
    }
}
