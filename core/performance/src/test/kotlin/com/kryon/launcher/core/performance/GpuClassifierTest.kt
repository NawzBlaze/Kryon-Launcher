package com.kryon.launcher.core.performance

import com.kryon.launcher.core.model.GpuVendor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpuClassifierTest {

    @Test
    fun `flagship Adreno 8 gets full scale and Vulkan hint`() {
        val c = GpuClassifier.classify(rendererName = "Adreno (TM) 830", esVersion = 32)
        assertEquals(GpuClass.FLAGSHIP, c.gpuClass)
        assertEquals(100, c.maxRecommendedScalePercent)
        assertTrue(c.vulkanCapableHint)
        assertTrue(c.fillRateScore >= 90)
    }

    @Test
    fun `budget Adreno 610 is capped at 55 percent`() {
        val c = GpuClassifier.classify(rendererName = "Adreno (TM) 610", esVersion = 31)
        assertEquals(GpuClass.WEAK, c.gpuClass)
        assertEquals(55, c.maxRecommendedScalePercent)
        assertFalse(c.vulkanCapableHint)
    }

    @Test
    fun `Mali G715 MC10 beats Mali G52 MC2 on score and cap`() {
        val strong = GpuClassifier.classify(rendererName = "Mali-G715 MC10", esVersion = 32)
        val weak = GpuClassifier.classify(rendererName = "Mali-G52 MC2", esVersion = 31)
        assertEquals(GpuClass.STRONG, strong.gpuClass)
        assertEquals(GpuClass.WEAK, weak.gpuClass)
        assertTrue(strong.fillRateScore > weak.fillRateScore)
        assertTrue(strong.maxRecommendedScalePercent > weak.maxRecommendedScalePercent)
    }

    @Test
    fun `SoC hint alone can classify Snapdragon 8 Gen 3`() {
        val c = GpuClassifier.classify(socHint = "SM8650 qcom", vendor = GpuVendor.ADRENO)
        assertEquals(GpuClass.FLAGSHIP, c.gpuClass)
    }

    @Test
    fun `measured GLES 3 0 caps even a strong part`() {
        val c = GpuClassifier.classify(rendererName = "Adreno (TM) 730", esVersion = 30)
        assertEquals(55, c.maxRecommendedScalePercent)
    }

    @Test
    fun `GLES 2 0 is always legacy`() {
        val c = GpuClassifier.classify(rendererName = "Adreno (TM) 830", esVersion = 20)
        assertEquals(GpuClass.LEGACY, c.gpuClass)
        assertEquals(50, c.maxRecommendedScalePercent)
    }

    @Test
    fun `blank input with no probe is unknown and conservative`() {
        val c = GpuClassifier.classify()
        assertEquals(GpuClass.UNKNOWN, c.gpuClass)
        assertEquals(75, c.maxRecommendedScalePercent)
    }

    @Test
    fun `scores stay within 0 to 100`() {
        val c = GpuClassifier.classify(rendererName = "Mali-G720 MC16", esVersion = 32)
        assertTrue(c.fillRateScore in 0..100)
    }
}
