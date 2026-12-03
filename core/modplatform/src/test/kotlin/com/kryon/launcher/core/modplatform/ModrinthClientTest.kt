package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModDependency
import com.kryon.launcher.core.model.ModFileArtifact
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ModSearchQuery
import com.kryon.launcher.core.model.ModVersion
import com.kryon.launcher.core.model.ResourceKind
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ModrinthClientTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `builds expected Modrinth facets for Fabric 1_21_1 mod search`() {
        val client = ModrinthClient()
        val facets = client.buildFacetsJson(
            ModSearchQuery(
                query = "sodium",
                resourceKind = ResourceKind.MOD,
                minecraftVersion = "1.21.1",
                modLoader = ModLoader.FABRIC
            )
        )

        assertTrue(facets.contains("project_type:mod"))
        assertTrue(facets.contains("versions:1.21.1"))
        assertTrue(facets.contains("categories:fabric"))
    }

    @Test
    fun `coordinator does not report an existing mod ready when a required dependency is unavailable`() = runBlocking {
        val modsDir = tempFolder.newFolder("missing-dependency")
        val existingParent = File(modsDir, "parent-1.0.jar").apply { writeText("jar") }
        val fakeApi = object : ModrinthApi {
            override suspend fun getProject(projectIdOrSlug: String): Result<ModProject> =
                Result.success(ModProject(projectIdOrSlug, projectIdOrSlug, projectIdOrSlug, ""))

            override suspend fun getCompatibleVersions(
                projectIdOrSlug: String,
                minecraftVersion: String?,
                modLoader: ModLoader?,
                resourceKind: ResourceKind
            ): Result<List<ModVersion>> = when (projectIdOrSlug) {
                "parent" -> Result.success(
                    listOf(
                        ModVersion(
                            id = "parent-v1",
                            projectId = "parent-id",
                            name = "1.0",
                            versionNumber = "1.0",
                            gameVersions = listOf("1.21.1"),
                            loaders = listOf("fabric"),
                            files = listOf(ModFileArtifact("https://example/parent.jar", existingParent.name, 10)),
                            dependencies = listOf(ModDependency("missing-dep-id", null, "required"))
                        )
                    )
                )
                "missing-dep-id" -> Result.success(emptyList())
                else -> Result.failure(IllegalArgumentException("Unexpected project"))
            }

            override suspend fun downloadArtifact(artifact: ModFileArtifact, destinationDir: File): Result<File> =
                Result.failure(AssertionError("Should not download when a required dependency is unavailable"))
        }

        val outcome = ModInstallCoordinator(fakeApi).installBatch(
            targets = listOf("parent" to "Parent Mod"),
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            resourceKind = ResourceKind.MOD,
            destinationDir = modsDir,
            existingByProjectOrSlug = mapOf("parent-id" to existingParent.name, "parent" to existingParent.name)
        )

        assertTrue(outcome.installed.isEmpty())
        assertTrue(outcome.failed.any { it.first == "Parent Mod" && it.second.contains("missing-dep-id") })
        assertTrue(outcome.skipped.any { it.first == "missing-dep-id" })
        assertTrue(existingParent.isFile)
    }

    @Test
    fun `coordinator deduplicates existing mods, installs required dependencies, and skips incompatible mods`() = runBlocking {
        val modsDir = tempFolder.newFolder("mods")
        val existingSodium = File(modsDir, "sodium-fabric-0.6.0.jar").apply { writeText("jar") }

        val fakeApi = object : ModrinthApi {
            override suspend fun getProject(projectIdOrSlug: String): Result<ModProject> =
                Result.success(ModProject(projectIdOrSlug, projectIdOrSlug, projectIdOrSlug, ""))

            override suspend fun getCompatibleVersions(
                projectIdOrSlug: String,
                minecraftVersion: String?,
                modLoader: ModLoader?,
                resourceKind: ResourceKind
            ): Result<List<ModVersion>> = when (projectIdOrSlug) {
                "sodium" -> Result.success(
                    listOf(
                        ModVersion(
                            id = "v1",
                            projectId = "proj-sodium",
                            name = "0.6.0",
                            versionNumber = "0.6.0",
                            gameVersions = listOf("1.21.1"),
                            loaders = listOf("fabric"),
                            files = listOf(ModFileArtifact("https://example/s.jar", "sodium-fabric-0.6.0.jar", 10))
                        )
                    )
                )
                "sodium-extra" -> Result.success(
                    listOf(
                        ModVersion(
                            id = "v2",
                            projectId = "proj-extra",
                            name = "0.6.0",
                            versionNumber = "0.6.0",
                            gameVersions = listOf("1.21.1"),
                            loaders = listOf("fabric"),
                            files = listOf(ModFileArtifact("https://example/e.jar", "sodium-extra-0.6.0.jar", 10)),
                            dependencies = listOf(ModDependency("proj-dep", null, "required"))
                        )
                    )
                )
                "proj-dep" -> Result.success(
                    listOf(
                        ModVersion(
                            id = "v3",
                            projectId = "proj-dep",
                            name = "1.0.0",
                            versionNumber = "1.0.0",
                            gameVersions = listOf("1.21.1"),
                            loaders = listOf("fabric"),
                            files = listOf(ModFileArtifact("https://example/d.jar", "fabric-api-1.0.0.jar", 10))
                        )
                    )
                )
                "conflict-mod" -> Result.success(
                    listOf(
                        ModVersion(
                            id = "v4",
                            projectId = "proj-conflict",
                            name = "1.0.0",
                            versionNumber = "1.0.0",
                            gameVersions = listOf("1.21.1"),
                            loaders = listOf("fabric"),
                            files = listOf(ModFileArtifact("https://example/c.jar", "conflict.jar", 10)),
                            dependencies = listOf(ModDependency("proj-sodium", null, "incompatible"))
                        )
                    )
                )
                else -> Result.success(emptyList())
            }

            override suspend fun downloadArtifact(artifact: ModFileArtifact, destinationDir: File): Result<File> {
                val f = File(destinationDir, artifact.fileName)
                f.writeText("downloaded")
                return Result.success(f)
            }
        }

        val coordinator = ModInstallCoordinator(fakeApi)
        val outcome = coordinator.installBatch(
            targets = listOf(
                "sodium" to "Sodium",
                "sodium-extra" to "Sodium Extra",
                "conflict-mod" to "Conflict Mod",
                "missing-mod" to "Missing Mod"
            ),
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            resourceKind = ResourceKind.MOD,
            destinationDir = modsDir,
            existingByProjectOrSlug = mapOf("proj-sodium" to existingSodium.name, "sodium" to existingSodium.name)
        )

        // Installed: fabric-api (required dep) + sodium-extra = 2
        assertEquals(2, outcome.installed.size)
        // Skipped: sodium (already installed), conflict-mod (incompatible), missing-mod (no release) = 3
        assertEquals(3, outcome.skipped.size)
        assertTrue(outcome.failed.isEmpty())
        assertTrue(File(modsDir, "sodium-extra-0.6.0.jar").isFile)
        assertTrue(File(modsDir, "fabric-api-1.0.0.jar").isFile)
        assertFalse(File(modsDir, "conflict.jar").exists())
    }
}
