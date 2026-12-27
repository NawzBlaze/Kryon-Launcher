package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class HudLabelTest {

    @Test
    fun `multi-clause labels keep their first word`() {
        assertEquals("Attack", HudLabel.short("Attack / Mine"))
        assertEquals("Sneak", HudLabel.short("Sneak (hold)"))
        assertEquals("Sprint", HudLabel.short("Sprint (lock)"))
        assertEquals("Jump", HudLabel.short("Jump"))
    }

    @Test
    fun `real catalogue labels from the HUD come out readable`() {
        // The labels the overlay is actually handed; a button that reads "Attack" is the
        // whole point, and none of these may end up blank.
        listOf(
            "Attack / Mine",
            "Use / Place",
            "Sneak (hold)",
            "Sprint (lock)",
            "Fly up / down",
            "Chat / Command"
        ).forEach { label ->
            val short = HudLabel.short(label)
            assertEquals(label, true, short.isNotBlank())
            assertEquals(label, false, short.contains('/'))
        }
    }

    @Test
    fun `a label that never yields a first clause is returned whole`() {
        // Degenerate input must not produce an empty button.
        assertEquals("(hold)", HudLabel.short("(hold)"))
        assertEquals("/", HudLabel.short("/"))
        assertEquals("", HudLabel.short(""))
        assertEquals("", HudLabel.short("   "))
    }

    @Test
    fun `surrounding whitespace never reaches the button`() {
        assertEquals("Attack", HudLabel.short("  Attack / Mine  "))
        assertEquals("Jump", HudLabel.short("\tJump\n"))
    }
}
