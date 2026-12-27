package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModDependency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModDependencyPlannerTest {

    private fun dep(id: String?, type: String = "required", versionId: String? = null) =
        ModDependency(projectId = id, versionId = versionId, dependencyType = type)

    @Test
    fun `only required dependencies are offered`() {
        val offers = ModDependencyPlanner.required(
            listOf(
                dep("fabric-api"),
                dep("geckolib", type = "optional"),
                dep("sodium", type = "incompatible"),
                dep("some-lib", type = "embedded")
            ),
            installedKeys = emptySet()
        )
        assertEquals(listOf("fabric-api"), offers.map { it.projectId })
    }

    @Test
    fun `what is already installed is not offered again`() {
        val offers = ModDependencyPlanner.required(
            listOf(dep("fabric-api"), dep("geckolib"), dep("cloth-config2")),
            // Mixed case and separators must still match: the mods folder writes
            // whatever the jar called itself.
            installedKeys = setOf("Fabric-API", "cloth_config")
        )
        assertEquals(listOf("geckolib"), offers.map { it.projectId })
    }

    @Test
    fun `loader and game ids are never downloads`() {
        val offers = ModDependencyPlanner.required(
            listOf(dep("minecraft"), dep("java"), dep("fabricloader"), dep("mixinextras"), dep("forge")),
            installedKeys = emptySet()
        )
        assertTrue("nothing installable in that list", offers.isEmpty())
    }

    @Test
    fun `duplicates collapse and the mod's own order is kept`() {
        val offers = ModDependencyPlanner.required(
            listOf(dep("geckolib"), dep("fabric-api"), dep("geckolib"), dep("FABRIC-API")),
            installedKeys = emptySet()
        )
        assertEquals(listOf("geckolib", "fabric-api"), offers.map { it.projectId })
    }

    @Test
    fun `a pinned version is carried through and described`() {
        val offers = ModDependencyPlanner.required(
            listOf(dep("fabric-api", versionId = "abc123")),
            installedKeys = emptySet()
        )
        assertEquals("abc123", offers.single().versionId)
        val described = ModDependencyPlanner.describe(offers.single().copy(label = "Fabric API"))
        assertTrue(described, described.contains("Fabric API"))
        assertTrue(described, described.contains("pinned"))
    }

    @Test
    fun `a dependency with no project id is skipped rather than guessed`() {
        val offers = ModDependencyPlanner.required(
            listOf(dep(null), dep("  "), dep("fabric-api", versionId = "v1")),
            installedKeys = emptySet()
        )
        assertEquals(listOf("fabric-api"), offers.map { it.projectId })
    }
}
