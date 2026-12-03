package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MinecraftVersionTest {

    @Test
    fun `parses and orders traditional and year-based versions accurately`() {
        val v1165 = MinecraftVersion.parse("1.16.5")
        val v1204 = MinecraftVersion.parse("1.20.4")
        val v1205 = MinecraftVersion.parse("1.20.5")
        val v1214 = MinecraftVersion.parse("1.21.4")
        val v261 = MinecraftVersion.parse("26.1")
        val v263 = MinecraftVersion.parse("26.3")

        assertTrue(v1165 < v1204)
        assertTrue(v1204 < v1205)
        assertTrue(v1205 < v1214)
        assertTrue(v1214 < v261)
        assertTrue(v261 < v263)
        assertTrue(v261.isYearBased)
        assertTrue(v263.isYearBased)
    }

    @Test
    fun `maps exact required Java major including Java 25 for 26_x`() {
        assertEquals(8, MinecraftVersion.parse("1.16.5").requiredJavaMajor)
        assertEquals(17, MinecraftVersion.parse("1.17.1").requiredJavaMajor)
        assertEquals(17, MinecraftVersion.parse("1.20.4").requiredJavaMajor)
        assertEquals(21, MinecraftVersion.parse("1.20.5").requiredJavaMajor)
        assertEquals(21, MinecraftVersion.parse("1.21.4").requiredJavaMajor)
        assertEquals(25, MinecraftVersion.parse("26.1").requiredJavaMajor)
        assertEquals(25, MinecraftVersion.parse("26.3").requiredJavaMajor)
    }

    @Test
    fun `blocks LWJGL 2 versions below 1_13 and selects LWJGL 3_4_1 for 26_x`() {
        val v1122 = MinecraftVersion.parse("1.12.2")
        assertFalse(v1122.isSupported)
        assertNotNull(v1122.unsupportedReason())

        val v113 = MinecraftVersion.parse("1.13")
        assertTrue(v113.isSupported)
        assertEquals("3.3.3", v113.lwjglComponentVersion)

        val v263 = MinecraftVersion.parse("26.3")
        assertTrue(v263.isSupported)
        assertEquals("3.4.1", v263.lwjglComponentVersion)
        assertTrue(v263.usesModernVideoOptions)
        assertTrue(v263.supportsSimulationDistance)
    }

    @Test
    fun `rejects malformed version strings instead of silently defaulting to modern`() {
        assertNull(MinecraftVersion.parseOrNull(""))
        assertNull(MinecraftVersion.parseOrNull("   "))
        assertNull(MinecraftVersion.parseOrNull("latest"))
        // Pre-release suffixes are meaningful for pre-releases and must keep the base version.
        val pre = MinecraftVersion.parseOrNull("1.21.1-pre1")
        assertNotNull(pre)
        assertEquals(21, pre!!.requiredJavaMajor)
        assertTrue(MinecraftVersion.parse("1.21.1-pre1") < MinecraftVersion.parse("1.21.1"))
        assertNotNull(MinecraftVersion.parseOrNull("1.21"))
        assertNotNull(MinecraftVersion.parseOrNull(" 1.21.1 "))
        assertEquals(21, MinecraftVersion.parseOrNull("1.21")!!.requiredJavaMajor)
        assertEquals(8, MinecraftVersion.parseOrNull("1.12.2")!!.requiredJavaMajor)
    }

    @Test
    fun `pre-releases sort below their release and year snapshots sort inside the right year`() {
        val release = MinecraftVersion.parse("1.21.1")
        val pre1 = MinecraftVersion.parse("1.21.1-pre1")
        val pre2 = MinecraftVersion.parse("1.21.1-pre2")
        val rc1 = MinecraftVersion.parse("1.21.1-rc1")

        assertTrue(release > pre1)
        assertTrue(pre2 > pre1)
        assertTrue(rc1 > pre2)
        assertTrue(release > rc1)
        assertFalse(MinecraftVersion.isAtLeast("1.21.1-pre1", "1.21.1"))

        val snapshot = MinecraftVersion.parse("23w45a")
        assertNotNull(snapshot)
        assertFalse(snapshot!!.isYearBased)
        assertTrue(snapshot > MinecraftVersion.parse("1.21.4"))
        assertTrue(snapshot < MinecraftVersion.parse("26.1"))
        // 23w45a predates 1.20.5, so it still runs on Java 17.
        assertEquals(17, snapshot.requiredJavaMajor)
        assertEquals("3.3.3", snapshot.lwjglComponentVersion)
        assertTrue(snapshot.usesModernVideoOptions)
        assertTrue(snapshot.supportsSimulationDistance)
    }

    @Test
    fun `pre-release tags are case-insensitive and ordered snapshot pre rc release`() {
        // Mojang publishes lower case, but manifests/users can carry any case. Two spellings of the
        // same release must compare equal, otherwise version pickers and "is this newer?" checks
        // disagree for the same build.
        assertEquals(0, MinecraftVersion.parse("1.21.4-rc1").compareTo(MinecraftVersion.parse("1.21.4-RC1")))
        assertEquals(0, MinecraftVersion.parse("1.21.4-Pre2").compareTo(MinecraftVersion.parse("1.21.4-pre2")))

        // Documented stage order within one base version.
        val ordered = listOf(
            "1.21.4-pre1", "1.21.4-pre2", "1.21.4-pre10", "1.21.4-rc1", "1.21.4-rc2", "1.21.4"
        ).map { MinecraftVersion.parse(it) }
        assertEquals(ordered, ordered.sorted())
        ordered.zipWithNext().forEach { (older, newer) ->
            assertTrue("$older should sort before $newer", older < newer)
        }
    }
}
