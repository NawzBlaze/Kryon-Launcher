package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadChunksAndFallbackTest {

    @Test
    fun `chunks cover the file exactly once`() {
        val ranges = DownloadChunks.plan(1_000_000L, 4)
        assertEquals(4, ranges.size)
        var expectedStart = 0L
        for ((start, end) in ranges) {
            assertEquals(expectedStart, start)
            assertTrue(end >= start)
            expectedStart = end + 1
        }
        assertEquals(1_000_000L, expectedStart)
    }

    @Test
    fun `small files get fewer chunks than requested`() {
        assertEquals(listOf(0L to 0L, 1L to 1L), DownloadChunks.plan(2L, 4))
        assertTrue(DownloadChunks.plan(0L, 4).isEmpty())
        assertTrue(DownloadChunks.plan(10L, 0).isEmpty())
    }

    private fun version(id: String, vararg gameVersions: String) = ModVersion(
        id = id,
        projectId = "p1",
        name = id,
        versionNumber = id,
        gameVersions = gameVersions.toList(),
        loaders = emptyList(),
        files = emptyList(),
        dependencies = emptyList()
    )

    @Test
    fun `fallback never picks a release built for a newer game version`() {
        val versions = listOf(
            version("newest", "1.21.6"), // newer than the 1.21.4 target
            version("exact", "1.21.4"),
            version("older", "1.21.1")
        )
        val picked = ModVersionSelector.pickFallback(versions, "1.21.4")
        assertEquals(listOf("exact", "older"), picked.map { it.id })
    }

    @Test
    fun `fallback prefers the closest supported version below the target`() {
        val versions = listOf(
            version("old", "1.20.6"),
            version("near", "1.21.3"),
            version("future", "1.21.5")
        )
        val picked = ModVersionSelector.pickFallback(versions, "1.21.4")
        assertEquals(listOf("near", "old"), picked.map { it.id })
    }

    @Test
    fun `fallback returns nothing when only newer releases exist`() {
        val versions = listOf(version("future", "1.21.5"), version("future2", "1.21.6"))
        assertTrue(ModVersionSelector.pickFallback(versions, "1.21.4").isEmpty())
    }
}
