package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OptionsResourcePacksTest {

    @Test
    fun `enabling a pack on a fresh instance starts with vanilla`() {
        assertEquals(
            "resourcePacks:[\"vanilla\",\"file/MyPack.zip\"]",
            OptionsResourcePacks.enablePack(null, "MyPack.zip")
        )
    }

    @Test
    fun `enabling a pack keeps the skin pack last so it still overrides`() {
        val line = "resourcePacks:[\"vanilla\",\"file/KryonSkinPack\"]"
        assertEquals(
            "resourcePacks:[\"vanilla\",\"file/MyPack.zip\",\"file/KryonSkinPack\"]",
            OptionsResourcePacks.enablePack(line, "MyPack.zip")
        )
    }

    @Test
    fun `enabling the skin pack itself lands it last`() {
        val line = "resourcePacks:[\"vanilla\",\"file/MyPack.zip\"]"
        assertEquals(
            "resourcePacks:[\"vanilla\",\"file/MyPack.zip\",\"file/KryonSkinPack\"]",
            OptionsResourcePacks.enablePack(line, "KryonSkinPack")
        )
    }

    @Test
    fun `re-enabling never duplicates and never resurrects a removed skin pack`() {
        val line = "resourcePacks:[\"vanilla\",\"file/MyPack.zip\"]"
        assertEquals(line, OptionsResourcePacks.enablePack(line, "MyPack.zip"))
    }

    @Test
    fun `removing the skin pack drops a dangling trailing comma`() {
        assertEquals(
            "resourcePacks:[\"vanilla\"]",
            OptionsResourcePacks.removeSkinPack("resourcePacks:[\"vanilla\",\"file/KryonSkinPack\"]")
        )
        assertEquals(
            "resourcePacks:[\"vanilla\"]",
            OptionsResourcePacks.removeSkinPack("resourcePacks:[\"file/KryonSkinPack\",\"vanilla\"]")
        )
    }

    @Test
    fun `removing the last entry drops the line`() {
        assertNull(OptionsResourcePacks.removeSkinPack("resourcePacks:[\"file/KryonSkinPack\"]"))
    }

    @Test
    fun `a pack name containing a comma stays one entry`() {
        // The value is a JSON string array: commas inside a quoted name are data, not
        // separators. Splitting on ',' used to turn this into two broken entries and the
        // pack silently disappeared from the enabled list.
        val line = "resourcePacks:[\"vanilla\",\"file/a,b.zip\"]"
        assertEquals(listOf("vanilla", "file/a,b.zip"), OptionsResourcePacks.parseEntries(line))
        // Enable/disable round-trips keep it intact.
        val enabled = OptionsResourcePacks.enablePack(line, "Other.zip")
        assertEquals(
            listOf("vanilla", "file/a,b.zip", "file/Other.zip"),
            OptionsResourcePacks.parseEntries(enabled)
        )
        val disabled = OptionsResourcePacks.disablePack(enabled, "a,b.zip")
        assertEquals(listOf("vanilla", "file/Other.zip"), OptionsResourcePacks.parseEntries(disabled!!))
    }

    @Test
    fun `quotes and backslashes in a name are escaped and read back`() {
        val name = "odd\"name.zip"
        val line = OptionsResourcePacks.enablePack(null, name)
        assertEquals(listOf("vanilla", "file/$name"), OptionsResourcePacks.parseEntries(line))
    }

    @Test
    fun `an empty or stripped value parses to no entries`() {
        assertEquals(emptyList<String>(), OptionsResourcePacks.parseEntries("resourcePacks:[]"))
        assertEquals(emptyList<String>(), OptionsResourcePacks.parseEntries("resourcePacks:[ ]"))
        assertEquals(listOf("vanilla"), OptionsResourcePacks.parseEntries("resourcePacks:[\"vanilla\"]"))
    }
}
