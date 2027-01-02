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
    fun `post-1_21_4 releases and future minors sort above older 1_21 patches`() {
        // Regression: unknown 1.21.x patches used to fall back to the minor's launch month
        // (202406), so 1.21.5 sorted BELOW 1.21.2/1.21.4 in version pickers.
        val v1212 = MinecraftVersion.parse("1.21.2")
        val v1214 = MinecraftVersion.parse("1.21.4")
        val v1215 = MinecraftVersion.parse("1.21.5")
        val v12110 = MinecraftVersion.parse("1.21.10")
        val v122 = MinecraftVersion.parse("1.22")

        assertTrue(v1212 < v1214)
        assertTrue(v1214 < v1215)
        assertTrue(v1215 < v12110)
        assertTrue(v12110 < v122)
    }

    @Test
    fun `heap floor rises with each modern Minecraft generation and stays low for old ones`() {
        // The floor is what keeps a Potato-tier 512 MB heap from OOM-aborting modern MC
        // at boot; old versions must keep their small floors so 1 GB devices stay safe.
        assertEquals(384, MinecraftVersion.parse("1.12.2").recommendedHeapFloorMb)
        assertEquals(640, MinecraftVersion.parse("1.16.5").recommendedHeapFloorMb)
        assertEquals(768, MinecraftVersion.parse("1.17.1").recommendedHeapFloorMb)
        assertEquals(960, MinecraftVersion.parse("1.19.4").recommendedHeapFloorMb)
        assertEquals(1152, MinecraftVersion.parse("1.20.5").recommendedHeapFloorMb)
        assertEquals(960, MinecraftVersion.parse("1.20.4").recommendedHeapFloorMb)
        assertEquals(1400, MinecraftVersion.parse("1.21.1").recommendedHeapFloorMb)
        assertEquals(1400, MinecraftVersion.parse("26.3").recommendedHeapFloorMb)
        // 1.18 worldgen rewrite still lands in the 1.17 bucket.
        assertEquals(768, MinecraftVersion.parse("1.18.2").recommendedHeapFloorMb)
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
        // Latest of the traditional line stays on Java 21...
        assertEquals(21, MinecraftVersion.parse("1.21.11").requiredJavaMajor)
        // ...while the snapshot rules move with the calendar year.
        assertEquals(25, MinecraftVersion.parse("26w01a").requiredJavaMajor)
        assertEquals(21, MinecraftVersion.parse("25w31a").requiredJavaMajor)
    }

    @Test
    fun `blocks LWJGL 2 versions below 1_13 and selects LWJGL 3_4_1 for 26_x`() {
        val v1122 = MinecraftVersion.parse("1.12.2")
        assertFalse(v1122.isSupported)
        val reason = v1122.unsupportedReason()
        assertNotNull(reason)
        // The refusal has to name the cause (LWJGL 2) and a way forward (1.13+),
        // not just say "unsupported".
        assertTrue(reason!!.contains("LWJGL 2"))
        assertTrue(reason.contains("1.13"))

        val v113 = MinecraftVersion.parse("1.13")
        assertTrue(v113.isSupported)
        assertEquals("3.3.3", v113.lwjglComponentVersion)
        // These FPS-sensitive launches must stay on the existing GLFW path.
        assertEquals("3.3.3", MinecraftVersion.parse("1.20.1").lwjglComponentVersion)
        assertEquals("3.3.3", MinecraftVersion.parse("1.21.1").lwjglComponentVersion)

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
    fun `snapshots interleave chronologically with releases on a unified year-month scale`() {
        // The pre-fix comparator returned (1, minor, patch) for 1.x releases and
        // (2023, 45, 0) for 23w45a, so EVERY snapshot sorted above EVERY 1.x release.
        // 23w45a is a 1.20.3 snapshot from November 2023; 1.21.4 was released December 2024.
        // 1.21.4 MUST sort above 23w45a.
        val snapshot23w45a = MinecraftVersion.parse("23w45a")
        assertNotNull(snapshot23w45a)
        assertFalse(snapshot23w45a!!.isYearBased)

        val v1214 = MinecraftVersion.parse("1.21.4")
        assertTrue(
            "1.21.4 (Dec 2024) must sort above 23w45a (Nov 2023), got ${v1214.compareTo(snapshot23w45a)}",
            v1214 > snapshot23w45a
        )

        // 23w45a is a snapshot of 1.20.3 (Dec 2023), so it sorts above 1.20.1 (Jun 2023).
        val v1201 = MinecraftVersion.parse("1.20.1")
        assertTrue(
            "23w45a (Nov 2023) must sort above 1.20.1 (Jun 2023), got ${snapshot23w45a.compareTo(v1201)}",
            snapshot23w45a > v1201
        )

        // But 23w45a (Nov 2023) sorts below 1.20.4 (Dec 2023) — same year, later month.
        val v1204 = MinecraftVersion.parse("1.20.4")
        assertTrue(
            "1.20.4 (Dec 2023) must sort above 23w45a (Nov 2023), got ${v1204.compareTo(snapshot23w45a)}",
            v1204 > snapshot23w45a
        )

        // Year-based 26.1 is newer than everything in the 1.x and 2023 snapshot era.
        val v261 = MinecraftVersion.parse("26.1")
        assertTrue(snapshot23w45a < v261)
        assertTrue(v1214 < v261)

        // 23w45a predates 1.20.5, so it still runs on Java 17.
        assertEquals(17, snapshot23w45a.requiredJavaMajor)
        assertEquals("3.3.3", snapshot23w45a.lwjglComponentVersion)
        assertTrue(snapshot23w45a.usesModernVideoOptions)
        assertTrue(snapshot23w45a.supportsSimulationDistance)
        // Snapshots before the 1.16.2 / 1.18 eras must not receive modern keys.
        val snapshot18w32a = MinecraftVersion.parse("18w32a")
        assertFalse(snapshot18w32a.usesModernVideoOptions)
        assertFalse(snapshot18w32a.supportsSimulationDistance)
    }

    @Test
    fun `old snapshots sort below recent releases`() {
        // 13w01a is from January 2013 — it must NOT sort above 1.21.4 (December 2024).
        // This was the most severe symptom of the pre-fix bug: the comparator returned
        // (2013, 1, 0) for 13w01a and (1, 21, 4) for 1.21.4, so 2013 > 1 meant the
        // 2013 snapshot "won" over the 2024 release.
        val oldSnapshot = MinecraftVersion.parse("13w01a")
        assertNotNull(oldSnapshot)
        val recentRelease = MinecraftVersion.parse("1.21.4")
        assertTrue(
            "13w01a (Jan 2013) must sort below 1.21.4 (Dec 2024), got ${oldSnapshot!!.compareTo(recentRelease)}",
            oldSnapshot < recentRelease
        )
    }

    @Test
    fun `snapshots from the same year sort by week`() {
        val w10 = MinecraftVersion.parse("23w10a")
        val w20 = MinecraftVersion.parse("23w20a")
        val w45 = MinecraftVersion.parse("23w45a")
        assertNotNull(w10)
        assertNotNull(w20)
        assertNotNull(w45)
        assertTrue(w10!! < w20!!)
        assertTrue(w20 < w45!!)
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

    @Test
    fun `pre-1_13 fallback months stay monotonic so version gates do not misfire`() {
        // The fallback epoch-month table for pre-1.13 releases must order the minors
        // monotonically; clumping them into one month let the patch tiebreak rank
        // 1.10.2 above 1.11, which wrongly opened version-gated features (autoJump).
        val v108 = MinecraftVersion.parse("1.8")
        val v19 = MinecraftVersion.parse("1.9")
        val v1102 = MinecraftVersion.parse("1.10.2")
        val v111 = MinecraftVersion.parse("1.11")
        val v112 = MinecraftVersion.parse("1.12")
        val v113 = MinecraftVersion.parse("1.13")

        assertTrue("1.8 < 1.9", v108 < v19)
        assertTrue("1.9 < 1.10.2", v19 < v1102)
        assertTrue("1.10.2 < 1.11", v1102 < v111)
        assertTrue("1.11 < 1.12", v111 < v112)
        assertTrue("1.12 < 1.13", v112 < v113)

        // The gate that caught the bug: autoJump requires 1.11+.
        assertFalse(MinecraftVersion.isAtLeast("1.10.2", "1.11"))
        assertTrue(MinecraftVersion.isAtLeast("1.11", "1.11"))
        assertTrue(MinecraftVersion.isAtLeast("1.12", "1.11"))
    }
}
