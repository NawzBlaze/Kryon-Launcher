package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModKeysTest {

    @Test
    fun `a vanilla profile gets no keys at all`() {
        assertTrue(ModKeyCatalog.forInstalled(emptyList()).isEmpty())
        assertTrue(ModKeyCatalog.forInstalled(listOf("sodium-fabric.jar", "iris.jar")).isEmpty())
    }

    @Test
    fun `cobblemon brings exactly the keys its own keybind screen lists`() {
        val keys = ModKeyCatalog.forInstalled(listOf("Cobblemon-fabric-1.8.4.jar")).map { it.label }
        // R send out, M summary, O party overlay, arrows, Alt freelook. (V voice and the
        // rest are not Cobblemon's.)
        assertEquals(listOf("R", "M", "O", "▲", "▼", "Alt"), keys)
    }

    @Test
    fun `a key the HUD already provides is not duplicated`() {
        // Simple Voice Chat uses V, which the voice button already sends.
        val keys = ModKeyCatalog.forInstalled(listOf("voicechat-fabric-1.21.jar"))
        assertTrue("V is already a HUD button", keys.isEmpty())
    }

    @Test
    fun `two mods wanting the same key produce one button`() {
        val keys = ModKeyCatalog.forInstalled(
            listOf("Cobblemon-fabric.jar", "modmenu-11.0.jar")
        )
        // Cobblemon is first in the catalogue and claims M; Mod Menu's M collapses into it.
        assertEquals(1, keys.count { it.glfwKey == 77 })
        assertTrue(keys.any { it.source == "cobblemon" })
    }

    @Test
    fun `deleting the mod deletes its keys and keeps the ones added by hand`() {
        val required = ModKeyCatalog.forInstalled(listOf("Cobblemon-fabric.jar"))
        val manual = ExtraKeyBinding.manual(84) // T
        var layout = ControlLayoutConfig().syncedModKeys(required).withExtraKey(manual)
        assertEquals(required.size + 1, layout.extraKeys.size)

        // The player drags the Cobblemon M button somewhere specific.
        val dragged = layout.extraKeys.first { it.glfwKey == 77 }.id
        layout = layout.copy(
            buttonSlots = layout.buttonSlots + (dragged to HudButtonSlot(offsetX = 120f, offsetY = -40f))
        )
        // Re-sync with no Cobblemon: its keys and their overrides go, T stays put.
        val afterRemoval = layout.syncedModKeys(emptyList())
        assertEquals(listOf(manual.id), afterRemoval.extraKeys.map { it.id })
        assertNotNull(afterRemoval.buttonSlots[manual.id] ?: HudButtonSlot())
        assertNull("the dragged override must not outlive its key", afterRemoval.buttonSlots[dragged])
    }

    @Test
    fun `re-syncing the same mods is idempotent`() {
        val required = ModKeyCatalog.forInstalled(listOf("Cobblemon-fabric.jar"))
        val once = ControlLayoutConfig().syncedModKeys(required)
        val twice = once.syncedModKeys(required)
        assertEquals(once.extraKeys, twice.extraKeys)
        // …and a dragged position survives the second sync.
        val id = once.extraKeys.first().id
        val moved = once.copy(buttonSlots = mapOf(id to HudButtonSlot(offsetX = 64f)))
        assertEquals(64f, moved.syncedModKeys(required).buttonSlots[id]?.offsetX)
    }

    @Test
    fun `every PC key can be added by hand and has a readable name`() {
        assertEquals("M", KeyNames.of(77))
        assertEquals("5", KeyNames.of(53))
        assertEquals("F5", KeyNames.of(294))
        assertEquals("↑", KeyNames.of(265))
        assertEquals("⇧ Shift", KeyNames.of(340))

        val bindings = KeyNames.PICKER_ROWS.flatten().map { cap -> ExtraKeyBinding.manual(cap.glfwKey) }
        assertTrue("the picker has letters, digits and function keys", bindings.size > 60)
        val layout = bindings.fold(ControlLayoutConfig()) { acc, b -> acc.withExtraKey(b) }
        assertEquals(bindings.size, layout.extraKeys.size)
        assertEquals("M", layout.extraKeyFor(77)?.label)
    }
}
