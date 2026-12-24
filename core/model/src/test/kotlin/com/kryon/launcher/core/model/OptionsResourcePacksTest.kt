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
}
