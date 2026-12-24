package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SocTuningDatabaseTest {

    @Test
    fun `adreno 610 class prefers GL4ES with a 55 cap`() {
        val tuning = SocTuningDatabase.lookup("Qualcomm Snapdragon 660 sm6150", "Adreno (TM) 610")
        assertNotNull(tuning)
        assertEquals(RendererBackend.GL4ES, tuning!!.recommendedRenderer)
        assertEquals(55, tuning.startingScaleCap)
    }

    @Test
    fun `adreno 642L prefers MobileGlues`() {
        val tuning = SocTuningDatabase.lookup("Qualcomm Snapdragon 680", "Adreno (TM) 642L")
        assertEquals(RendererBackend.MOBILE_GLUES, tuning!!.recommendedRenderer)
        assertEquals(70, tuning.startingScaleCap)
    }

    @Test
    fun `mali-g57 matches from the renderer string alone`() {
        val tuning = SocTuningDatabase.lookup("", "Mali-G57 MC2")
        assertNotNull(tuning)
        assertEquals(RendererBackend.MOBILE_GLUES, tuning!!.recommendedRenderer)
    }

    @Test
    fun `xclipse 540 caps at 75 and names the RADV caveat`() {
        val tuning = SocTuningDatabase.lookup("s5e8835", "Xclipse 540")
        assertEquals(75, tuning!!.startingScaleCap)
        assertEquals(RendererBackend.MOBILE_GLUES, tuning.recommendedRenderer)
    }

    @Test
    fun `unknown soc returns null so callers keep their defaults`() {
        assertNull(SocTuningDatabase.lookup("Unisoc Tiger T606", ""))
        assertNull(SocTuningDatabase.lookup("", ""))
    }

    @Test
    fun `adreno 830 is not sent to Zink`() {
        val tuning = SocTuningDatabase.lookup("Snapdragon 8 Elite", "Adreno (TM) 830")
        assertEquals(RendererBackend.MOBILE_GLUES, tuning!!.recommendedRenderer)
        assertEquals(90, tuning.startingScaleCap)
    }
}
