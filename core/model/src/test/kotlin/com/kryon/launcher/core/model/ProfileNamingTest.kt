package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileNamingTest {

    @Test
    fun `a free name is kept exactly as the pack spells it`() {
        assertEquals("Cobblemon Official Modpack", ProfileNaming.unique("Cobblemon Official Modpack", emptyList()))
        assertEquals(
            "Cobbleverse [Fabric] 1.21.1",
            ProfileNaming.unique("Cobbleverse [Fabric] 1.21.1", listOf("Vanilla 1.21.1"))
        )
    }

    @Test
    fun `importing the same pack twice does not make two identical rows`() {
        val existing = mutableListOf("Cobbleverse")
        assertEquals("Cobbleverse (2)", ProfileNaming.unique("Cobbleverse", existing))
        existing += "Cobbleverse (2)"
        assertEquals("Cobbleverse (3)", ProfileNaming.unique("Cobbleverse", existing))
        existing += "Cobbleverse (3)"
        assertEquals("Cobbleverse (4)", ProfileNaming.unique("Cobbleverse", existing))
    }

    @Test
    fun `collisions are case-insensitive and ignore surrounding spaces`() {
        assertEquals("Cobbleverse (2)", ProfileNaming.unique("Cobbleverse", listOf("cobbleverse")))
        assertEquals("Cobbleverse (2)", ProfileNaming.unique("  Cobbleverse  ", listOf("COBBLEVERSE ")))
    }

    @Test
    fun `a name that is only whitespace still produces a usable profile`() {
        assertEquals(ProfileNaming.FALLBACK, ProfileNaming.unique("", emptyList()))
        assertEquals(ProfileNaming.FALLBACK, ProfileNaming.unique("   ", emptyList()))
        assertEquals("${ProfileNaming.FALLBACK} (2)", ProfileNaming.unique("", listOf(ProfileNaming.FALLBACK)))
    }

    @Test
    fun `long pack names are bounded instead of filling the list row`() {
        val long = "A".repeat(200)
        val bounded = ProfileNaming.unique(long, emptyList())
        assertEquals(ProfileNaming.MAX_LENGTH, bounded.length)
        // The suffix still fits: a bounded name can still be made unique.
        assertTrue(ProfileNaming.unique(long, listOf(bounded)).startsWith(bounded))
    }

    @Test
    fun `internal whitespace is collapsed so the row does not wrap`() {
        assertEquals("Cobblemon   Pack".replace("   ", " "), ProfileNaming.base("Cobblemon   Pack"))
        assertEquals("Cobbleverse Fabric", ProfileNaming.base("Cobbleverse\n\tFabric"))
    }
}
