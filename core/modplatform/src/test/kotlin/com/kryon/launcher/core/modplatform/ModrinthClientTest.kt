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
    fun `modpack search facets as project_type modpack without a version or loader filter`() {
        val client = ModrinthClient()
        val facets = client.buildFacetsJson(
            ModSearchQuery(query = "fabulously optimised", resourceKind = ResourceKind.MODPACK)
        )

        assertTrue(facets.contains("project_type:modpack"))
        // The pack brings its own Minecraft version — no versions:/categories: facets.
        assertFalse(facets.contains("versions:"))
        assertFalse(facets.contains("categories:"))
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

    @Test
    fun `coordinator never installs a build for the wrong Minecraft version or loader`() = runBlocking {
        val modsDir = tempFolder.newFolder("wrong-version")
        val fakeApi = object : ModrinthApi {
            override suspend fun getProject(projectIdOrSlug: String): Result<ModProject> =
                Result.success(ModProject(projectIdOrSlug, projectIdOrSlug, projectIdOrSlug, ""))

            override suspend fun getCompatibleVersions(
                projectIdOrSlug: String,
                minecraftVersion: String?,
                modLoader: ModLoader?,
                resourceKind: ResourceKind
            ): Result<List<ModVersion>> = Result.success(
                listOf(
                    // Returned despite the 1.21.1/Fabric filter: 1.20.1 Forge build must be rejected.
                    ModVersion(
                        id = "wrong",
                        projectId = "proj-wrong",
                        name = "1.0",
                        versionNumber = "1.0",
                        gameVersions = listOf("1.20.1"),
                        loaders = listOf("forge"),
                        files = listOf(ModFileArtifact("https://example/w.jar", "wrong.jar", 10))
                    ),
                    ModVersion(
                        id = "right",
                        projectId = "proj-right",
                        name = "2.0",
                        versionNumber = "2.0",
                        gameVersions = listOf("1.21.1"),
                        loaders = listOf("fabric"),
                        files = listOf(ModFileArtifact("https://example/r.jar", "right.jar", 10))
                    )
                )
            )

            override suspend fun downloadArtifact(artifact: ModFileArtifact, destinationDir: File): Result<File> {
                assertFalse(artifact.fileName == "wrong.jar")
                val f = File(destinationDir, artifact.fileName).apply { writeText("ok") }
                return Result.success(f)
            }
        }

        val outcome = ModInstallCoordinator(fakeApi).installBatch(
            targets = listOf("any" to "Any Mod"),
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            resourceKind = ResourceKind.MOD,
            destinationDir = modsDir,
            existingByProjectOrSlug = emptyMap()
        )

        assertEquals(1, outcome.installed.size)
        assertEquals("right.jar", outcome.installed.single().fileName)
        assertFalse(File(modsDir, "wrong.jar").exists())
        assertTrue(File(modsDir, "right.jar").isFile)
    }

    @Test
    fun `coordinator installs the explicitly selected compatible mod version instead of the newest one`() = runBlocking {
        val modsDir = tempFolder.newFolder("selected-version")
        val previous = File(modsDir, "selected-1.0.jar").apply { writeText("old") }
        val fakeApi = object : ModrinthApi {
            override suspend fun getProject(projectIdOrSlug: String): Result<ModProject> =
                Result.success(ModProject("project-id", "selected", "Selected Mod", ""))

            override suspend fun getCompatibleVersions(
                projectIdOrSlug: String,
                minecraftVersion: String?,
                modLoader: ModLoader?,
                resourceKind: ResourceKind
            ): Result<List<ModVersion>> = Result.success(
                listOf(
                    ModVersion(
                        id = "newest",
                        projectId = "project-id",
                        name = "2.0",
                        versionNumber = "2.0",
                        gameVersions = listOf("1.21.1"),
                        loaders = listOf("fabric"),
                        files = listOf(ModFileArtifact("https://example/newest.jar", "selected-2.0.jar", 10))
                    ),
                    ModVersion(
                        id = "selected-older",
                        projectId = "project-id",
                        name = "1.5",
                        versionNumber = "1.5",
                        gameVersions = listOf("1.21.1"),
                        loaders = listOf("fabric"),
                        files = listOf(ModFileArtifact("https://example/selected.jar", "selected-1.5.jar", 10))
                    )
                )
            )

            override suspend fun downloadArtifact(artifact: ModFileArtifact, destinationDir: File): Result<File> {
                val downloaded = File(destinationDir, artifact.fileName).apply { writeText("selected") }
                return Result.success(downloaded)
            }
        }

        val outcome = ModInstallCoordinator(fakeApi).installBatch(
            targets = listOf("project-id" to "Selected Mod"),
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            resourceKind = ResourceKind.MOD,
            destinationDir = modsDir,
            existingByProjectOrSlug = mapOf("project-id" to previous.name),
            selectedVersionIds = mapOf("project-id" to "selected-older")
        )

        assertEquals(1, outcome.installed.size)
        assertEquals("1.5", outcome.installed.single().versionNumber)
        assertEquals("selected-1.5.jar", outcome.installed.single().fileName)
        assertTrue(File(modsDir, "selected-1.5.jar").isFile)
        assertFalse(previous.exists())
        assertTrue(outcome.failed.isEmpty())
    }

    @Test
    fun `depth-limited nested dependency is reported as a limit, not as a mystery failure`() = runBlocking {
        val modsDir = tempFolder.newFolder("depth-limit")
        val fakeApi = object : ModrinthApi {
            override suspend fun getProject(projectIdOrSlug: String): Result<ModProject> =
                Result.success(ModProject(projectIdOrSlug, projectIdOrSlug, projectIdOrSlug, ""))

            override suspend fun getCompatibleVersions(
                projectIdOrSlug: String,
                minecraftVersion: String?,
                modLoader: ModLoader?,
                resourceKind: ResourceKind
            ): Result<List<ModVersion>> = Result.success(
                listOf(
                    ModVersion(
                        id = projectIdOrSlug,
                        projectId = projectIdOrSlug,
                        name = "1.0",
                        versionNumber = "1.0",
                        gameVersions = listOf("1.21.1"),
                        loaders = listOf("fabric"),
                        files = listOf(ModFileArtifact("https://example/$projectIdOrSlug.jar", "$projectIdOrSlug.jar", 10)),
                        dependencies = listOf(ModDependency("dep-$projectIdOrSlug", null, "required"))
                    )
                )
            )

            override suspend fun downloadArtifact(artifact: ModFileArtifact, destinationDir: File): Result<File> {
                val f = File(destinationDir, artifact.fileName).apply { writeText("ok") }
                return Result.success(f)
            }
        }

        val outcome = ModInstallCoordinator(fakeApi).installBatch(
            targets = listOf("root" to "Root"),
            minecraftVersion = "1.21.1",
            modLoader = ModLoader.FABRIC,
            resourceKind = ResourceKind.MOD,
            destinationDir = modsDir,
            existingByProjectOrSlug = emptyMap(),
            maxDepth = 1
        )

        assertTrue(outcome.failed.any { it.second.contains("install limit") })
    }

    @Test
    fun `download refuses a body larger than the declared artifact size`() {
        val oversized = 8L * 1024 * 1024
        // OkHttp 4.12-compatible fake: short-circuit the request with an interceptor instead of
        // subclassing OkHttpClient/newCall (the previous stub used OkHttp 5 APIs that do not
        // exist here: ResponseBody.byteStream is final and Call.withResponse is unresolved),
        // and implement the three abstract ResponseBody members instead of byteStream().
        val fakeResponse = okhttp3.Response.Builder()
            .request(okhttp3.Request.Builder().url("https://cdn.example/mod.jar").build())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(object : okhttp3.ResponseBody() {
                override fun contentType(): okhttp3.MediaType? = null
                // Unknown length (-1) on purpose: the size guard must catch the overrun by
                // counting bytes, not by trusting the response header.
                override fun contentLength(): Long = -1L
                override fun source(): okio.BufferedSource =
                    okio.Buffer().write(ByteArray(oversized.toInt()))
            })
            .build()
        val fakeClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { _ -> fakeResponse }
            .build()
        val client = ModrinthClient(fakeClient)
        val artifact = ModFileArtifact(
            url = "https://cdn.example/mod.jar",
            fileName = "mod.jar",
            sizeBytes = 1024L,
            sha1 = null
        )
        val dest = tempFolder.newFolder("downloads")
        val result = runBlocking { client.downloadArtifact(artifact, dest) }
        assertTrue("an oversized body must fail, not fill the device", result.isFailure)
        assertFalse("the partial file must not be left behind", File(dest, "mod.jar").exists())
        assertFalse("the temp file must be cleaned up", File(dest, "mod.jar.tmp").exists())
    }
}
