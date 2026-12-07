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
    fun `persists a renamed world profile`() {
        val manager = InstanceManager(tempFolder.newFolder("renamed-instances"))
        val instance = manager.createInstance("Starter", "1.21.1", ModLoader.FABRIC)

        manager.saveInstance(instance.copy(name = "Cozy Survival"))

        val reloaded = manager.listInstances().single()
        assertEquals(instance.id, reloaded.id)
        assertEquals("Cozy Survival", reloaded.name)
    }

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
}
