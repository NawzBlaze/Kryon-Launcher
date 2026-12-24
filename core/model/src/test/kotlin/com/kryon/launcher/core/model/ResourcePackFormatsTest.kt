package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourcePackFormatsTest {

    @Test
    fun `year-based 26 formats match the wiki table`() {
        assertEquals(PackFormat(84), ResourcePackFormats.forVersion("26.1"))
        assertEquals(PackFormat(84), ResourcePackFormats.forVersion("26.1.2"))
        assertEquals(PackFormat(88), ResourcePackFormats.forVersion("26.2"))
        assertEquals(PackFormat(97, 1), ResourcePackFormats.forVersion("26.3"))
        assertEquals(PackFormat(104), ResourcePackFormats.forVersion("26.4"))
        assertEquals(PackFormat(104), ResourcePackFormats.forVersion("26.4.1"))
    }

    @Test
    fun `1_21 formats match the wiki table`() {
        assertEquals(PackFormat(34), ResourcePackFormats.forVersion("1.21"))
        assertEquals(PackFormat(42), ResourcePackFormats.forVersion("1.21.3"))
        assertEquals(PackFormat(46), ResourcePackFormats.forVersion("1.21.4"))
        assertEquals(PackFormat(55), ResourcePackFormats.forVersion("1.21.5"))
        assertEquals(PackFormat(63), ResourcePackFormats.forVersion("1.21.6"))
        assertEquals(PackFormat(64), ResourcePackFormats.forVersion("1.21.8"))
        assertEquals(PackFormat(69), ResourcePackFormats.forVersion("1.21.9"))
        assertEquals(PackFormat(69), ResourcePackFormats.forVersion("1.21.10"))
        assertEquals(PackFormat(75), ResourcePackFormats.forVersion("1.21.11"))
    }

    @Test
    fun `older releases keep their historical formats`() {
        assertEquals(PackFormat(32), ResourcePackFormats.forVersion("1.20.6"))
        assertEquals(PackFormat(22), ResourcePackFormats.forVersion("1.20.4"))
        assertEquals(PackFormat(13), ResourcePackFormats.forVersion("1.19.4"))
        assertEquals(PackFormat(10), ResourcePackFormats.forVersion("1.19.2"))
        assertEquals(PackFormat(9), ResourcePackFormats.forVersion("1.18.2"))
        assertEquals(PackFormat(6), ResourcePackFormats.forVersion("1.16.5"))
        assertEquals(PackFormat(4), ResourcePackFormats.forVersion("1.13.2"))
        assertEquals(PackFormat(4), ResourcePackFormats.forVersion("not-a-version"))
    }

    @Test
    fun `future versions fall back to the newest known format`() {
        assertEquals(PackFormat(104), ResourcePackFormats.forVersion("26.5"))
        assertEquals(PackFormat(104), ResourcePackFormats.forVersion("27.1"))
    }

    @Test
    fun `modern mcmeta uses min and max format`() {
        val json = ResourcePackFormats.packMcmetaJson("26.3", "Kryon Active Skin")
        assertTrue(json.contains("\"pack_format\":97.1"))
        assertTrue(json.contains("\"min_format\":97.1"))
        assertTrue(json.contains("\"max_format\":97.1"))
        assertFalse(json.contains("supported_formats"))
        assertTrue(ResourcePackFormats.usesMinMaxFormat("26.4.1"))
        assertFalse(ResourcePackFormats.usesMinMaxFormat("1.21.8"))
    }

    @Test
    fun `legacy mcmeta uses supported formats range`() {
        val json = ResourcePackFormats.packMcmetaJson("1.21.4", "Kryon Active Skin")
        assertTrue(json.contains("\"pack_format\":46"))
        assertTrue(json.contains("\"supported_formats\":{\"min_inclusive\":4,\"max_inclusive\":46}"))
        assertFalse(json.contains("min_format"))
        assertTrue(ResourcePackFormats.usesSupportedFormats("1.21.4"))
        assertFalse(ResourcePackFormats.usesSupportedFormats("1.20.1"))
        assertFalse(ResourcePackFormats.usesSupportedFormats("1.21.9"))
    }

    @Test
    fun `pre-1_20_2 mcmeta is pack format only`() {
        val json = ResourcePackFormats.packMcmetaJson("1.19.4", "Kryon Active Skin")
        assertTrue(json.contains("\"pack_format\":13"))
        assertFalse(json.contains("supported_formats"))
        assertFalse(json.contains("min_format"))
    }
}
