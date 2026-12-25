package com.kryon.launcher.core.modplatform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ModDependencyResolverTest {

    private fun meta(
        id: String,
        depends: Map<String, String> = emptyMap(),
        provides: Set<String> = emptySet()
    ) = FabricModMetadata(id = id, version = "1.0", depends = depends, provides = provides)

    @Test
    fun `parses a real fabric mod json`() {
        val parsed = FabricModMetadataReader.parse(
            """
            {
              "schemaVersion": 1,
              "id": "moreculling",
              "version": "1.20.1-0.24.6",
              "depends": {
                "fabricloader": ">=0.15.0",
                "minecraft": "~1.20.1",
                "java": ">=17",
                "cloth-config": ">=11.0.99",
                "fabric-api": "*"
              },
              "provides": ["more-culling"]
            }
            """.trimIndent()
        )
        assertEquals("moreculling", parsed!!.id)
        assertEquals("1.20.1-0.24.6", parsed.version)
        assertEquals(">=11.0.99", parsed.depends["cloth-config"])
        assertTrue(parsed.provides.contains("more-culling"))
    }

    @Test
    fun `the field crash is detected as one missing dependency`() {
        // 1.20.1 instance, FPS Boost installed, cloth-config not: exactly the
        // stack that exited with code 1 before the window opened.
        val installed = listOf(
            meta(
                "moreculling",
                depends = mapOf(
                    "fabricloader" to ">=0.15",
                    "minecraft" to "~1.20.1",
                    "java" to ">=17",
                    "cloth-config" to ">=11.0.99",
                    "fabric-api" to "*"
                )
            ),
            meta("sodium", depends = mapOf("minecraft" to "*", "java" to ">=17")),
            meta(
                "fabric-api",
                depends = mapOf("minecraft" to "*"),
                provides = setOf("fabric-rendering-v1", "fabric-api-base", "fabric-loader")
            )
        )
        assertEquals(listOf("cloth-config"), ModDependencyResolver.missing(installed))
    }

    @Test
    fun `provided modules and built-ins are never reported`() {
        val installed = listOf(
            meta(
                "my-mod",
                depends = mapOf(
                    "minecraft" to "*",
                    "java" to ">=21",
                    "fabricloader" to "*",
                    "fabric-rendering-v1" to "*"
                )
            ),
            meta("fabric-api", provides = setOf("fabric-rendering-v1"))
        )
        assertTrue(ModDependencyResolver.missing(installed).isEmpty())
    }

    @Test
    fun `missing dependencies are deduplicated and sorted`() {
        val installed = listOf(
            meta("a", depends = mapOf("cloth-config" to "*", "yacl" to "*")),
            meta("b", depends = mapOf("cloth-config" to "*", "architectury" to "*"))
        )
        assertEquals(
            listOf("architectury", "cloth-config", "yacl"),
            ModDependencyResolver.missing(installed)
        )
    }

    @Test
    fun `fabric modules install the single fabric-api project`() {
        assertEquals("fabric-api", ModDependencyResolver.modrinthSlug("fabric-api"))
        assertEquals("fabric-api", ModDependencyResolver.modrinthSlug("fabric-rendering-v1"))
        assertEquals("fabric-api", ModDependencyResolver.modrinthSlug("fabric-api-base"))
        assertEquals("cloth-config", ModDependencyResolver.modrinthSlug("cloth-config2"))
        assertEquals("cloth-config", ModDependencyResolver.modrinthSlug("cloth-config"))
        assertEquals("architectury", ModDependencyResolver.modrinthSlug("architectury"))
    }

    @Test
    fun `install plan collapses duplicate slugs`() {
        val plan = ModDependencyResolver.installSlugs(
            listOf("fabric-rendering-v1", "fabric-api", "cloth-config2", "cloth-config")
        )
        assertEquals(listOf("fabric-api", "cloth-config"), plan)
    }

    @Test
    fun `reads metadata straight out of a jar and ignores non-fabric jars`() {
        val dir = createTempDir()
        try {
            val modJar = File(dir, "moreculling-1.20.1.jar")
            ZipOutputStream(modJar.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry(FabricModMetadata.ENTRY_NAME))
                zip.write(
                    """{"id":"moreculling","version":"1.20.1-0.24.6",
                       "depends":{"cloth-config":">=11.0.99"}}""".toByteArray()
                )
                zip.closeEntry()
            }
            val forgeJar = File(dir, "jei-forge.jar")
            ZipOutputStream(forgeJar.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/mods.toml"))
                zip.write("modLoader=\"javafml\"".toByteArray())
                zip.closeEntry()
            }
            val found = FabricModMetadataReader.readDirectory(dir)
            assertEquals(1, found.size)
            assertEquals("moreculling", found.first().id)
            assertNull(FabricModMetadataReader.read(forgeJar))
            assertEquals(
                listOf("cloth-config"),
                ModDependencyResolver.missing(found)
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}

/** Field report 2026-12: 1.21.1 profile reported "fabric-api, mixinextras" missing. */
class BuiltInAndFalsePositiveTest {

    @Test
    fun `mixinextras ships inside the loader and is never reported missing`() {
        val installed = listOf(
            FabricModMetadata(
                id = "sodium-extra",
                version = "0.6.0+1.21.1",
                depends = mapOf("minecraft" to "1.21.1", "mixinextras" to ">=0.3.5", "fabric-api" to "*"),
                provides = emptySet()
            )
        )
        // fabric-api really is absent, mixinextras never can be.
        assertEquals(listOf("fabric-api"), ModDependencyResolver.missing(installed))
    }

    @Test
    fun `loader and quilt ids are built in`() {
        val installed = listOf(
            FabricModMetadata(
                id = "some-mod",
                version = "1.0",
                depends = mapOf(
                    "fabricloader" to ">=0.15",
                    "quilt_loader" to "*",
                    "quilted_fabric_loader" to "*",
                    "java" to ">=17"
                ),
                provides = emptySet()
            )
        )
        assertTrue(ModDependencyResolver.missing(installed).isEmpty())
    }

    @Test
    fun `a jar that provides fabric-api satisfies a module dependency`() {
        val installed = listOf(
            FabricModMetadata("fabric-api", "0.115.0", emptyMap(), setOf("fabric-api-base", "fabric-rendering-v1")),
            FabricModMetadata("iris", "1.8.0", mapOf("fabric-rendering-v1" to "*"), emptySet())
        )
        assertTrue(ModDependencyResolver.missing(installed).isEmpty())
    }

    @Test
    fun `install slugs never include a built-in`() {
        val slugs = ModDependencyResolver.installSlugs(listOf("mixinextras", "fabric-api", "cloth-config2"))
        assertEquals(listOf("fabric-api", "cloth-config"), slugs)
    }
}
