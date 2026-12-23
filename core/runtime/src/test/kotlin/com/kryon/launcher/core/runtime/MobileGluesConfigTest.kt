package com.kryon.launcher.core.runtime

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MobileGluesConfigTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun values(vendor: String) =
        Json.parseToJsonElement(MobileGluesConfig.json(vendor)).jsonObject
            .mapValues { it.value.jsonPrimitive }

    /** Ordered-choice keys Zalith serializes as ONE comma-joined JSON string. */
    private val ORDERED_CHOICE_KEYS = setOf(
        "multidrawOrder",
        "multidrawOrderArrays",
        "multidrawOrderElements",
        "multidrawOrderElementsBaseVertex",
        "multidrawOrderArraysIndirect",
        "multidrawOrderElementsIndirect"
    )

    @Test
    fun `every knob value is an integer because MobileGlues ignores anything else`() {
        // The multidraw family is the one deliberate exception: Zalith's
        // OrderedChoiceEntry + ConfigScalar.StringValue encoding writes it as a
        // single comma-joined string, and MobileGlues splits it on commas itself.
        values("ADRENO").forEach { (key, value: JsonPrimitive) ->
            if (key in ORDERED_CHOICE_KEYS) {
                assertTrue("$key must be a JSON string (Zalith's encoding)", value.isString)
            } else {
                assertNotNull("$key must be an integer, was $value", value.content.toIntOrNull())
                assertFalse("$key must not be a string", value.isString)
            }
        }
    }

    @Test
    fun `multidraw order is one comma-joined string with Zalith's exact default order`() {
        // The encoding is the load-bearing part: MobileGlues' settings.cpp parses
        // "multidrawOrder, comma separated names, best first" — a JSON array of
        // names would parse as nothing and silently disable the whole win.
        val config = values("ADRENO")
        assertEquals(
            "native,multiindirect,multibasevertex,multiarrays,indirect,basevertex,unroll,compute",
            config.getValue("multidrawOrder").content
        )
        // And it must be the exact order Zalith's ordered choice ships.
        assertEquals(
            MobileGluesConfig.MULTIDRAW_ORDER,
            config.getValue("multidrawOrder").content.split(',')
        )
    }

    @Test
    fun `per-entry-point exception lists stay unwritten by default like Zalith's defaultEnabled false`() {
        // Zalith's OrderedChoiceEntry exceptions carry defaultEnabled = false, and its
        // ResolvedRendererConfig.jsonFields skips `enabled == false` entries — the
        // default config.json never contains them, so MobileGlues' own per-function
        // defaults stay in charge. Kryon must mirror that, not write the lists blind.
        val config = values("ADRENO")
        ORDERED_CHOICE_KEYS.minus("multidrawOrder").forEach { key ->
            assertFalse("$key must be absent by default", key in config)
        }
    }

    @Test
    fun `exception lists carry Zalith's exact default orders when enabled`() {
        val config = Json.parseToJsonElement(
            MobileGluesConfig.json("ADRENO", multidrawExceptionsEnabled = true)
        ).jsonObject.mapValues { it.value.jsonPrimitive }
        assertEquals(
            "multiarrays,multiindirect,unroll",
            config.getValue("multidrawOrderArrays").content
        )
        assertEquals(
            "multiarrays,multiindirect,multibasevertex,indirect,unroll",
            config.getValue("multidrawOrderElements").content
        )
        assertEquals(
            "multibasevertex,multiindirect,indirect,basevertex,unroll,compute",
            config.getValue("multidrawOrderElementsBaseVertex").content
        )
        assertEquals(
            "multiindirect,indirect",
            config.getValue("multidrawOrderArraysIndirect").content
        )
        assertEquals(
            "multiindirect,indirect",
            config.getValue("multidrawOrderElementsIndirect").content
        )
    }

    @Test
    fun `FSR1 is off and the ANGLE and NoError keys use the names MobileGlues reads`() {
        val config = values("ADRENO")
        assertEquals(0, config.getValue("fsr1Setting").int)
        assertEquals(0, config.getValue("enableANGLE").int)
        // enableNoError stays 0 = auto: Zalith's choice table is 0 auto / 1 off /
        // 2 shader / 3 framebuffer, and MobileGlues treats booleans as unset, so
        // the auto value must remain the integer, never true/false.
        assertEquals(0, config.getValue("enableNoError").int)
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
}
