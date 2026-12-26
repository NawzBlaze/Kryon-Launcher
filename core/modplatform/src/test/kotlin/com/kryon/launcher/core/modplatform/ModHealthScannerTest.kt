package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModHealthScannerTest {

    private fun jar(name: String, enabled: Boolean = true) =
        ModHealthScanner.ModJar(name, enabled)

    @Test
    fun `two versions of the same mod are a blocker and the older one is offered for removal`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(
                jar("sodium-fabric-0.6.9+mc1.21.1.jar"),
                jar("sodium-fabric-0.6.13+mc1.21.1.jar"),
                jar("fabric-api-0.115.1+1.21.1.jar"),
                jar("lithium-fabric-0.15.4.jar")
            ),
            loader = ModLoader.FABRIC
        )
        val dup = issues.first { it.severity == ModHealthScanner.Severity.BLOCKER }
        assertTrue(dup.title.contains("Sodium"))
        // The newer jar survives; the older one is the suggestion.
        assertEquals(listOf("sodium-fabric-0.6.9+mc1.21.1.jar"), dup.disableFileNames)
        assertEquals("Disable 1 duplicate(s)", dup.actionLabel)
    }

    @Test
    fun `the newest jar wins even when the minecraft suffix shares digits`() {
        // 0.6.10 must beat 0.6.9 numerically, and the +mc1.21.1 suffix must not
        // leak into the comparison (it used to make both score as 0.6.21).
        val issues = ModHealthScanner.scan(
            mods = listOf(
                jar("sodium-fabric-0.6.9+mc1.21.1.jar"),
                jar("sodium-fabric-0.6.10+mc1.21.1.jar"),
                jar("fabric-api-0.115.1+1.21.1.jar")
            ),
            loader = ModLoader.FABRIC
        )
        val dup = issues.first { it.title.contains("Two copies") }
        assertEquals(listOf("sodium-fabric-0.6.9+mc1.21.1.jar"), dup.disableFileNames)
    }

    @Test
    fun `different mods with version numbers are not treated as duplicates`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(
                jar("sodium-fabric-0.6.13.jar"),
                jar("lithium-fabric-0.15.4.jar"),
                jar("fabric-api-0.115.1.jar"),
                jar("ferritecore-7.0.2-fabric.jar")
            ),
            loader = ModLoader.FABRIC
        )
        assertFalse(issues.any { it.title.contains("Two copies") })
    }

    @Test
    fun `optifine next to sodium is a blocker, alone it is a warning`() {
        val both = ModHealthScanner.scan(
            mods = listOf(jar("sodium-fabric-0.6.13.jar"), jar("OptiFine_1.20.1_HD_U_I6.jar")),
            loader = ModLoader.FABRIC
        )
        assertTrue(both.any { it.severity == ModHealthScanner.Severity.BLOCKER && it.title.contains("OptiFine") })

        val alone = ModHealthScanner.scan(
            mods = listOf(jar("OptiFine_1.20.1_HD_U_I6.jar")),
            loader = ModLoader.FABRIC
        )
        assertTrue(alone.any { it.severity == ModHealthScanner.Severity.WARNING && it.title.contains("OptiFine") })
    }

    @Test
    fun `iris without sodium is a blocker`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(jar("iris-mc1.21-1.8.0.jar"), jar("fabric-api-0.115.1.jar")),
            loader = ModLoader.FABRIC
        )
        assertTrue(issues.any { it.severity == ModHealthScanner.Severity.BLOCKER && it.title.contains("Iris") })
    }

    @Test
    fun `sodium-extra is not mistaken for sodium and does not silence the iris check`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(jar("sodium-extra-0.6.0.jar"), jar("iris-1.8.0.jar"), jar("fabric-api-0.115.jar")),
            loader = ModLoader.FABRIC
        )
        assertTrue(issues.any { it.title.contains("Iris needs Sodium") })
    }

    @Test
    fun `a forge jar inside a fabric profile is flagged and offered for removal`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(
                jar("sodium-fabric-0.6.13.jar"),
                jar("fabric-api-0.115.1.jar"),
                jar("jei-1.20.1-forge-15.2.0.27.jar")
            ),
            loader = ModLoader.FABRIC
        )
        val forge = issues.first { it.title.contains("Forge mod") }
        assertEquals(listOf("jei-1.20.1-forge-15.2.0.27.jar"), forge.disableFileNames)
    }

    @Test
    fun `a disabled sodium is called out as the reason fps is low`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(
                jar("sodium-fabric-0.6.13.jar", enabled = false),
                jar("lithium-fabric-0.15.4.jar"),
                jar("fabric-api-0.115.1.jar")
            ),
            loader = ModLoader.FABRIC
        )
        assertTrue(issues.any { it.title.contains("Sodium is installed but disabled") })
    }

    @Test
    fun `a healthy folder reports nothing`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(
                jar("sodium-fabric-0.6.13.jar"),
                jar("lithium-fabric-0.15.4.jar"),
                jar("ferritecore-7.0.2-fabric.jar"),
                jar("fabric-api-0.115.1.jar"),
                jar("iris-1.8.0.jar")
            ),
            loader = ModLoader.FABRIC
        )
        assertTrue("expected no issues, got $issues", issues.isEmpty())
        assertFalse(ModHealthScanner.hasBlockingIssue(issues))
    }

    @Test
    fun `missing fabric api is reported once and only with dependents`() {
        val issues = ModHealthScanner.scan(
            mods = listOf(jar("sodium-fabric-0.6.13.jar"), jar("lithium-fabric-0.15.4.jar")),
            loader = ModLoader.FABRIC
        )
        assertTrue(issues.any { it.title.contains("Fabric API is missing") })

        val single = ModHealthScanner.scan(
            mods = listOf(jar("sodium-fabric-0.6.13.jar")),
            loader = ModLoader.FABRIC
        )
        assertFalse(single.any { it.title.contains("Fabric API") })
    }

    @Test
    fun `project keys group versions and keep different mods distinct`() {
        // Same mod, two versions → one key.
        assertEquals(
            ModHealthScanner.projectKey("sodium-fabric-0.6.13+mc1.21.1.jar"),
            ModHealthScanner.projectKey("sodium-fabric-0.6.9+mc1.21.1.jar")
        )
        assertEquals(
            ModHealthScanner.projectKey("fabric-api-0.115.1+1.21.1.jar"),
            ModHealthScanner.projectKey("fabric-api-0.90.0+1.21.1.jar")
        )
        // Different mods that share a stem must stay distinct.
        assertFalse(
            ModHealthScanner.projectKey("sodium-fabric-0.6.13.jar") ==
                ModHealthScanner.projectKey("sodium-extra-0.6.0.jar")
        )
        assertFalse(
            ModHealthScanner.projectKey("sodium-fabric-0.6.13.jar") ==
                ModHealthScanner.projectKey("lithium-fabric-0.15.4.jar")
        )
    }

    @Test
    fun `worst first puts a blocker ahead of an earlier warning`() {
        // Scan order is detection order, not severity order: OptiFine alone is a
        // WARNING, an "Iris without Sodium" blocker is appended after it.
        val issues = ModHealthScanner.scan(
            mods = listOf(
                ModHealthScanner.ModJar("optifine-1.20.1.jar", enabled = true),
                ModHealthScanner.ModJar("iris-1.7.0.jar", enabled = true)
            ),
            loader = ModLoader.FABRIC
        )
        assertTrue(issues.first().severity == ModHealthScanner.Severity.WARNING)
        assertTrue(issues.any { it.severity == ModHealthScanner.Severity.BLOCKER })
        assertEquals(ModHealthScanner.Severity.BLOCKER, ModHealthScanner.worstFirst(issues).first().severity)
    }
}
