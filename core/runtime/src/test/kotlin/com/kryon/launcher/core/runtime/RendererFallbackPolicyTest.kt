package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.RendererBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererFallbackPolicyTest {

    @Test
    fun `a GL4ES death never flips upward to a backend that needs more GPU`() {
        // The regression: the old self-heal answered "the other one", so the safest
        // backend in the pack (GL4ES, GLES 2.0-capable) was replaced by MobileGlues
        // (needs GLES 3.2) after it failed — guaranteeing the next crash on exactly
        // the weak phones the wrapper exists for.
        assertNull(RendererFallbackPolicy.nextAfter(RendererBackend.GL4ES, setOf(), 3, 2))
        assertNull(RendererFallbackPolicy.nextAfter(RendererBackend.GL4ES, setOf(RendererBackend.GL4ES), 3, 2))
        assertTrue(RendererFallbackPolicy.chainFor(RendererBackend.GL4ES).isEmpty())
    }

    @Test
    fun `modern backends step down to the compatibility wrapper`() {
        assertEquals(
            RendererBackend.GL4ES,
            RendererFallbackPolicy.nextAfter(RendererBackend.MOBILE_GLUES, emptySet(), 3, 2)
        )
        assertEquals(
            RendererBackend.GL4ES,
            RendererFallbackPolicy.nextAfter(RendererBackend.NG_GL4ES, emptySet(), 3, 2)
        )
        // Zink (experimental Vulkan) -> MobileGlues only when the stack is proven,
        // otherwise straight to the wrapper.
        assertEquals(
            RendererBackend.MOBILE_GLUES,
            RendererFallbackPolicy.nextAfter(RendererBackend.ZINK, setOf(RendererBackend.ZINK), 3, 2)
        )
        assertEquals(
            RendererBackend.GL4ES,
            RendererFallbackPolicy.nextAfter(RendererBackend.ZINK, setOf(RendererBackend.ZINK), 3, 0)
        )
    }

    @Test
    fun `an already-failed backend is never retried`() {
        // Second crash: MobileGlues failed, GL4ES already burned -> nothing left.
        assertNull(
            RendererFallbackPolicy.nextAfter(
                RendererBackend.MOBILE_GLUES,
                setOf(RendererBackend.MOBILE_GLUES, RendererBackend.GL4ES),
                3, 2
            )
        )
        // Zink -> MobileGlues already tried -> fall through to the wrapper.
        assertEquals(
            RendererBackend.GL4ES,
            RendererFallbackPolicy.nextAfter(
                RendererBackend.ZINK,
                setOf(RendererBackend.ZINK, RendererBackend.MOBILE_GLUES),
                3, 2
            )
        )
    }

    @Test
    fun `an unprobed stack is never assumed to support MobileGlues`() {
        // Probe not run (0/0): the fallback path is the worst moment to guess, so a
        // Zink death lands on the wrapper instead of "up" onto MobileGlues.
        assertFalse(RendererFallbackPolicy.isSupportedByProbe(RendererBackend.MOBILE_GLUES, 0, 0))
        assertEquals(
            RendererBackend.GL4ES,
            RendererFallbackPolicy.nextAfter(RendererBackend.ZINK, setOf(RendererBackend.ZINK), 0, 0)
        )
        // GL4ES runs on anything, so it is always available as the last rung.
        assertTrue(RendererFallbackPolicy.isSupportedByProbe(RendererBackend.GL4ES, 0, 0))
        // GLES 3.1 is still below what MobileGlues needs.
        assertFalse(RendererFallbackPolicy.isSupportedByProbe(RendererBackend.MOBILE_GLUES, 3, 1))
        assertTrue(RendererFallbackPolicy.isSupportedByProbe(RendererBackend.MOBILE_GLUES, 3, 2))
    }
}
