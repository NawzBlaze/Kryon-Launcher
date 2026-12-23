package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModVersionSelectorTest {

    private fun version(id: String, game: List<String>, loaders: List<String>) = ModVersion(
        id = id, projectId = "p", name = id, versionNumber = id,
        gameVersions = game, loaders = loaders, files = emptyList()
    )

    @Test
    fun `pickBest returns newest compatible build`() {
        val versions = listOf(
            version("newest-forgery", listOf("1.21.1"), listOf("forge")),
            version("newest-fabric", listOf("1.21.1"), listOf("fabric")),
            version("older-fabric", listOf("1.20.1"), listOf("fabric"))
        )
        assertEquals("newest-fabric", ModVersionSelector.pickBest(versions, "1.21.1", ModLoader.FABRIC)?.id)
    }

    @Test
    fun `no compatible version returns null`() {
        val versions = listOf(version("quilt-only", listOf("1.21.1"), listOf("quilt")))
        assertNull(ModVersionSelector.pickBest(versions, "1.21.1", ModLoader.FABRIC))
    }

    @Test
    fun `compatibility is case insensitive and vanilla skips loader check`() {
        val v = version("v", listOf("1.21.1"), listOf("FABRIC"))
        assertEquals(true, ModVersionSelector.isCompatible(v, "1.21.1", ModLoader.FABRIC))
        assertEquals(true, ModVersionSelector.isCompatible(v, "1.21.1", ModLoader.VANILLA))
        assertEquals(false, ModVersionSelector.isCompatible(v, "1.20.1", ModLoader.FABRIC))
    }
}
