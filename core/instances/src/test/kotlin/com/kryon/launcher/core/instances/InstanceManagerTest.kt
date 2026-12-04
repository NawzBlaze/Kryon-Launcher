package com.kryon.launcher.core.instances

import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ResourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstanceManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `creates instance and toggles mod disabled suffix`() {
        val manager = InstanceManager(tempFolder.newFolder("instances"))
        val instance = manager.createInstance("Survival Potato", "1.21.1", ModLoader.FABRIC)

        val modsDir = manager.resourceDir(instance.id, ResourceKind.MOD)
        File(modsDir, "sodium.jar").writeText("jar")

        val initial = manager.listResources(instance.id, ResourceKind.MOD)
        assertEquals(1, initial.size)
        assertTrue(initial.first().enabled)

        assertTrue(manager.toggleResource(instance.id, ResourceKind.MOD, "sodium.jar"))
        val afterDisable = manager.listResources(instance.id, ResourceKind.MOD)
        assertEquals("sodium.jar.disabled", afterDisable.first().fileName)
        assertFalse(afterDisable.first().enabled)
    }

    @Test
    fun `toggling never overwrites an existing file with the other suffix`() {
        // File.renameTo silently replaces the destination on Linux/Android. If both
        // "sodium.jar" and a stale "sodium.jar.disabled" exist, toggling used to destroy one of
        // them and still report success. The conflict must be refused, with both files intact.
        val manager = InstanceManager(tempFolder.newFolder("instances-2"))
        val instance = manager.createInstance("Conflict", "1.21.1", ModLoader.FABRIC)
        val modsDir = manager.resourceDir(instance.id, ResourceKind.MOD)

        val enabled = File(modsDir, "sodium.jar").apply { writeText("enabled-copy") }
        val disabled = File(modsDir, "sodium.jar.disabled").apply { writeText("disabled-copy") }

        // enabling would overwrite the enabled file; disabling would overwrite the disabled one
        assertFalse("must not clobber the other copy", manager.toggleResource(instance.id, ResourceKind.MOD, "sodium.jar.disabled"))
        assertFalse("must not clobber the other copy", manager.toggleResource(instance.id, ResourceKind.MOD, "sodium.jar"))

        assertEquals("enabled-copy", enabled.readText())
        assertEquals("disabled-copy", disabled.readText())

        // With the conflict gone, the toggle works and really moves the file.
        disabled.delete()
        assertTrue(manager.toggleResource(instance.id, ResourceKind.MOD, "sodium.jar"))
        assertFalse(enabled.exists())
        assertTrue(File(modsDir, "sodium.jar.disabled").isFile)

        // A missing file is a false, not an exception.
        assertFalse(manager.toggleResource(instance.id, ResourceKind.MOD, "not-there.jar"))
    }
}
