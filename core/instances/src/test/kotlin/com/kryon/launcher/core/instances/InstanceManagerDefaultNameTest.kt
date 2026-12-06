package com.kryon.launcher.core.instances

import com.kryon.launcher.core.model.ModLoader
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Regression test for the first-run instance naming bug.
 *
 * Before the fix, [KryonViewModel.bootstrap] hard-coded `name = "Survival <version>"` when
 * auto-creating the first instance, which bypassed the model-layer default in
 * [InstanceManager.createInstance] and produced a misleading name (the instance is the game
 * itself, not a Survival world).
 *
 * These tests lock in the model-layer contract: a blank or whitespace-only name MUST default
 * to "Minecraft <version>" so that any caller passing an empty string (as the bootstrap path
 * now does) gets the neutral, professional default instead of a stale hard-coded label.
 */
class InstanceManagerDefaultNameTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newManager(): InstanceManager =
        InstanceManager(tempFolder.newFolder("instances"))

    @Test
    fun `createInstance with blank name defaults to Minecraft version`() {
        val manager = newManager()
        val instance = manager.createInstance(
            name = "",
            minecraftVersion = "1.21.4",
            modLoader = ModLoader.FABRIC
        )
        assertEquals("Minecraft 1.21.4", instance.name)
    }

    @Test
    fun `createInstance with whitespace-only name defaults to Minecraft version`() {
        val manager = newManager()
        val instance = manager.createInstance(
            name = "   \t  ",
            minecraftVersion = "1.20.1",
            modLoader = ModLoader.VANILLA
        )
        assertEquals("Minecraft 1.20.1", instance.name)
    }

    @Test
    fun `createInstance preserves a user-supplied non-blank name`() {
        val manager = newManager()
        val instance = manager.createInstance(
            name = "My Survival World",
            minecraftVersion = "1.21.4",
            modLoader = ModLoader.FABRIC
        )
        assertEquals("My Survival World", instance.name)
    }

    @Test
    fun `createInstance with blank name for year-based version defaults correctly`() {
        val manager = newManager()
        val instance = manager.createInstance(
            name = "",
            minecraftVersion = "26.1",
            modLoader = ModLoader.FABRIC
        )
        assertEquals("Minecraft 26.1", instance.name)
    }

    @Test
    fun `persisted instance round-trips the default name unchanged`() {
        val manager = newManager()
        val created = manager.createInstance(
            name = "",
            minecraftVersion = "1.19.4",
            modLoader = ModLoader.VANILLA
        )
        val reloaded = manager.listInstances().first()
        assertEquals(created.name, reloaded.name)
        assertEquals("Minecraft 1.19.4", reloaded.name)
    }
}
