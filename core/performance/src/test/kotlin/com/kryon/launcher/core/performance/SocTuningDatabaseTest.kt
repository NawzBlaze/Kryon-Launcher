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
    fun `unisoc T606 matches MobileGlues with a deep DRS floor`() {
        // Vivo V2031 class: Mali-G52 MC2 on a 1.6 GHz octa-core. The floor
        // is what lets DRS dig out of terrain spikes below the classic 50%.
        val tuning = SocTuningDatabase.lookup("Unisoc Tiger T606", "")
        assertNotNull(tuning)
        assertEquals(RendererBackend.MOBILE_GLUES, tuning!!.recommendedRenderer)
        assertEquals(55, tuning.startingScaleCap)
        assertEquals(35, tuning.drsFloorPercent)
        // The ums9230 chip code and the board codename match too.
        assertEquals(35, SocTuningDatabase.lookup("ums9230", "")!!.drsFloorPercent)
        assertEquals(35, SocTuningDatabase.lookup("sm-t606", "")!!.drsFloorPercent)
    }

    @Test
    fun `mali-g52 mc2 class carries a 40 percent DRS floor`() {
        val tuning = SocTuningDatabase.lookup("", "Mali-G52 MC2")
        assertEquals(RendererBackend.MOBILE_GLUES, tuning!!.recommendedRenderer)
        assertEquals(40, tuning.drsFloorPercent)
    }

    @Test
    fun `unknown soc returns null so callers keep their defaults`() {
        assertNull(SocTuningDatabase.lookup("Generic Unknown Chip", ""))
        assertNull(SocTuningDatabase.lookup("", ""))
    }

    @Test
    fun `adreno 830 is not sent to Zink`() {
        val tuning = SocTuningDatabase.lookup("Snapdragon 8 Elite", "Adreno (TM) 830")
        assertEquals(RendererBackend.MOBILE_GLUES, tuning!!.recommendedRenderer)
        assertEquals(90, tuning.startingScaleCap)
    }
}
