package com.kryon.launcher.core.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderSafetyTest {

    @Test
    fun `a healthy iris launch is not a shader failure`() {
        val log = """
            [main/INFO] Loading Minecraft 1.21.1 with Fabric Loader 0.16.9
            [main/INFO] [iris] Iris 1.8.8 starting
            [main/INFO] [iris] Shaderpack loaded: ComplementaryReimagined_r5.5.zip
            [main/INFO] [iris] Shader programs compiled in 4213 ms
            [Render thread/INFO] Loaded 812 recipes
        """.trimIndent()
        assertEquals(ShaderSafety.Failure.NONE, ShaderSafety.diagnose(log).failure)
        // The words "iris", "shaderpack" and "compiled" must never decide anything.
        assertFalse(ShaderSafety.diagnose(log).isShaderFailure)
    }

    @Test
    fun `glsl compile failures are recognised with their evidence line`() {
        val log = """
            [Render thread/ERROR] Shader compilation failed for pack Complementary
            /shaders/world0/gbuffers_terrain.fsh 0:41(12): error: 0(41) : error C0000: syntax error
        """.trimIndent()
        val d = ShaderSafety.diagnose(log)
        assertEquals(ShaderSafety.Failure.COMPILE_ERROR, d.failure)
        assertTrue("evidence should quote the log", d.evidence.isNotBlank())
        assertTrue(d.evidence.length <= 240)
    }

    @Test
    fun `link and out-of-memory failures are told apart from compile errors`() {
        assertEquals(
            ShaderSafety.Failure.LINK_ERROR,
            ShaderSafety.diagnose("Failed to link program shadowcomp (GL_LINK_STATUS)").failure
        )
        assertEquals(
            ShaderSafety.Failure.OUT_OF_MEMORY,
            ShaderSafety.diagnose("glGetError: GL_OUT_OF_MEMORY while creating shadow targets").failure
        )
        // Out-of-memory wins when both appear: the fix is a smaller budget, not a new pack.
        assertEquals(
            ShaderSafety.Failure.OUT_OF_MEMORY,
            ShaderSafety.diagnose(
                "GL_OUT_OF_MEMORY\nShader compilation failed for pack X".trimIndent()
            ).failure
        )
    }

    @Test
    fun `an incompatible pack is named as such`() {
        assertEquals(
            ShaderSafety.Failure.PACK_INCOMPATIBLE,
            ShaderSafety.diagnose("Failed to load shaderpack: no shaders/ folder").failure
        )
        assertEquals(
            ShaderSafety.Failure.PACK_INCOMPATIBLE,
            ShaderSafety.diagnose("[iris] Could not find shaders/ in the selected pack").failure
        )
    }

    @Test
    fun `every failure explains itself and none claims certainty it does not have`() {
        ShaderSafety.Failure.entries.forEach { failure ->
            val text = ShaderSafety.explain(failure)
            assertTrue("$failure needs a sentence", text.length > 40)
            if (failure != ShaderSafety.Failure.NONE) {
                assertTrue("$failure must say Kryon turned shaders off", "turned shaders off" in text)
            }
        }
        assertTrue("NONE must not claim a failure", "No shader-pipeline failure" in ShaderSafety.explain(ShaderSafety.Failure.NONE))
    }

    @Test
    fun `packs are classified by name without keyword guessing`() {
        assertEquals(ShaderSafety.RuntimeClass.PATH_TRACED, ShaderSafety.classifyPack("SEUS PTGI HRR 3.zip"))
        assertEquals(ShaderSafety.RuntimeClass.PATH_TRACED, ShaderSafety.classifyPack("Continuum RT.zip"))
        assertEquals(ShaderSafety.RuntimeClass.VOXEL_GI, ShaderSafety.classifyPack("Rethinking Voxels v0.5.zip"))
        assertEquals(ShaderSafety.RuntimeClass.DEFERRED, ShaderSafety.classifyPack("ComplementaryReimagined_r5.5.zip"))
        assertEquals(ShaderSafety.RuntimeClass.DEFERRED, ShaderSafety.classifyPack("MakeUp-UltraFast-9.5.zip"))
        // An unknown pack is unknown — the GPU class decides, not a guess.
        assertEquals(ShaderSafety.RuntimeClass.UNKNOWN, ShaderSafety.classifyPack("SomeNewPack.zip"))
    }

    @Test
    fun `path-traced packs are refused on entry GPUs and only warned about on mid`() {
        val weak = ShaderSafety.verdict(ShaderSafety.RuntimeClass.PATH_TRACED, GpuClass.WEAK)
        assertFalse("an Adreno 610 cannot path-trace", weak.runs)
        assertTrue(weak.detail.contains("hardware ray-tracing"))

        val mid = ShaderSafety.verdict(ShaderSafety.RuntimeClass.PATH_TRACED, GpuClass.MID)
        assertTrue("mid-range may try, with honest guidance", mid.runs)
        assertTrue(mid.headline.contains("Very heavy"))
    }

    @Test
    fun `verdict copy never promises an unmeasured frame rate`() {
        ShaderSafety.RuntimeClass.entries.forEach { packClass ->
            GpuClass.entries.forEach { gpu ->
                val verdict = ShaderSafety.verdict(packClass, gpu)
                assertFalse(
                    "no FPS promise for $packClass on $gpu: ${verdict.detail}",
                    verdict.detail.contains("FPS", ignoreCase = true)
                )
            }
        }
        // Ordinary packs remain applicable everywhere; only path tracing and
        // voxel GI are refused on the weakest GPU class.
        GpuClass.entries.forEach { gpu ->
            assertTrue(ShaderSafety.verdict(ShaderSafety.RuntimeClass.DEFERRED, gpu).runs)
        }
        assertFalse(ShaderSafety.verdict(ShaderSafety.RuntimeClass.VOXEL_GI, GpuClass.LEGACY).runs)
        assertTrue(ShaderSafety.verdict(ShaderSafety.RuntimeClass.VOXEL_GI, GpuClass.STRONG).runs)
    }

    @Test
    fun `the launcher's own zero-frame marker is a shader failure but the weakest one`() {
        // Written by GameActivity's 20 s fail-safe before it aborts a session.
        val marker = "[Kryon] ${ShaderSafety.ZERO_FRAME_MARKER} no frames for 20s while focused (fps=0)"
        val d = ShaderSafety.diagnose("Loading 812 recipes\n$marker")
        assertEquals(ShaderSafety.Failure.NO_FRAMES, d.failure)
        assertTrue(d.isShaderFailure)
        assertTrue(ShaderSafety.explain(d.failure).contains("never drew a frame"))

        // A real compile error outranks it: that is the story, the marker is the symptom.
        val both = "Shader compilation failed for pack X\n$marker"
        assertEquals(ShaderSafety.Failure.COMPILE_ERROR, ShaderSafety.diagnose(both).failure)

        // And a clean log is still clean.
        assertEquals(ShaderSafety.Failure.NONE, ShaderSafety.diagnose("Loading 812 recipes").failure)
    }
}
