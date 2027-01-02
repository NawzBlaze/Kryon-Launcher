package com.kryon.launcher.core.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MobileGluesConfigTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun values(vendor: String, minecraftVersion: String? = null) =
        Json.parseToJsonElement(MobileGluesConfig.json(vendor, minecraftVersion)).jsonObject
            .mapValues { it.value.jsonPrimitive }

    @Test
    fun `every value is an integer because MobileGlues ignores anything else`() {
        values("ADRENO").forEach { (key, value: JsonPrimitive) ->
            assertNotNull("$key must be an integer, was $value", value.content.toIntOrNull())
            assertTrue("$key must not be a string", !value.isString)
        }
    }

    @Test
    fun `FSR1 is off and the ANGLE and NoError keys use the names MobileGlues reads`() {
        val config = values("ADRENO")
        assertEquals(0, config.getValue("fsr1Setting").int)
        assertEquals(0, config.getValue("enableANGLE").int)
        assertEquals(0, config.getValue("enableNoError").int)
    }

    @Test
    fun `modern MobileGlues uses shader program compatibility only`() {
        for (version in listOf(
            "26.3", "26.3-snapshot-3", "26.3-snapshot-10",
            "26.3-pre-1", "26.3-rc-1", "26.3-rc-3", "26.4.1"
        )) {
            assertEquals(
                "26.3+ must use Level1 shader/program compatibility: $version",
                MobileGluesConfig.SHADER_PROGRAM_COMPATIBILITY,
                values("ADRENO", version).getValue("enableNoError").int
            )
        }
        // Level1 is deliberately not Level2: framebuffer errors stay visible.
        assertEquals(2, values("ADRENO", "26.4.1").getValue("enableNoError").int)
    }

    @Test
    fun `older unknown malformed and pre-compatibility versions keep strict error handling`() {
        for (version in listOf(null, "", "not-a-version", "1.21.11", "26.2", "26.3-snapshot-2")) {
            assertEquals(
                "strict error handling for $version",
                0,
                values("ADRENO", version).getValue("enableNoError").int
            )
        }
    }

    @Test
    fun `weekly snapshot ids are not mistaken for year based releases`() {
        assertEquals(0, values("ADRENO", "26w04a").getValue("enableNoError").int)
        assertEquals(0, values("ADRENO", "26w13a").getValue("enableNoError").int)
    }

    @Test
    fun `write upgrades an existing modern config without dropping player settings`() {
        val dir = tempFolder.newFolder()
        val target = File(dir, MobileGluesConfig.FILE_NAME)
        target.writeText("""{"playerSetting":42,"enableNoError":0}""")

        MobileGluesConfig.write(dir, "ADRENO", "26.4.1")

        val written = Json.parseToJsonElement(target.readText()).jsonObject
        assertEquals(42, written.getValue("playerSetting").jsonPrimitive.int)
        assertEquals(2, written.getValue("enableNoError").jsonPrimitive.int)
    }

    @Test
    fun `timer query follows the GPU family`() {
        for (vendor in listOf("ADRENO", "XCLIPSE", "MALI")) {
            assertEquals(vendor, 1, values(vendor).getValue("enableExtTimerQuery").int)
        }
        assertEquals(0, values("POWERVR").getValue("enableExtTimerQuery").int)
        assertEquals(0, values("").getValue("enableExtTimerQuery").int)
    }

    @Test
    fun `write creates the directory and the config file`() {
        val dir = File(tempFolder.root, "mobileglues")
        MobileGluesConfig.write(dir, "MALI")
        assertEquals(MobileGluesConfig.json("MALI"), File(dir, "config.json").readText())
    }

    @Test
    fun `write merges managed keys and preserves unrelated JSON`() {
        val dir = tempFolder.newFolder()
        val target = File(dir, MobileGluesConfig.FILE_NAME)
        target.writeText(
            """{"playerSetting":42,"enableANGLE":1,"nested":{"keep":true}}"""
        )

        MobileGluesConfig.write(dir, "ADRENO")

        val written = Json.parseToJsonElement(target.readText()).jsonObject
        assertEquals(42, written.getValue("playerSetting").jsonPrimitive.int)
        assertEquals(0, written.getValue("enableANGLE").jsonPrimitive.int)
        assertEquals(1, written.getValue("enableExtTimerQuery").jsonPrimitive.int)
        assertTrue(written.getValue("nested").jsonObject.getValue("keep").jsonPrimitive.boolean)
    }

    @Test
    fun `write is idempotent and leaves invalid JSON untouched`() {
        val dir = tempFolder.newFolder()
        val target = File(dir, MobileGluesConfig.FILE_NAME)
        MobileGluesConfig.write(dir, "MALI")
        val first = target.readText()
        MobileGluesConfig.write(dir, "MALI")
        assertEquals(first, target.readText())

        val invalidDir = tempFolder.newFolder()
        val invalid = File(invalidDir, MobileGluesConfig.FILE_NAME)
        invalid.writeText("{not valid json")
        MobileGluesConfig.write(invalidDir, "MALI")
        assertEquals("{not valid json", invalid.readText())
    }
}
