package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SurfaceAndBridgeContractTest {

    @Test
    fun `surface scale helper computes single-pass scaled dimensions and maps coordinates`() {
        val scaled = SurfaceScaleHelper.computeScaledSize(2400, 1080, 50)
        assertEquals(2400, scaled.physicalWidth)
        assertEquals(1080, scaled.physicalHeight)
        assertEquals(1200, scaled.gameWidth)
        assertEquals(540, scaled.gameHeight)

        val (gx, gy) = SurfaceScaleHelper.viewToGameCoords(
            viewX = 1200f,
            viewY = 540f,
            viewWidth = 2400f,
            viewHeight = 1080f,
            gameWidth = scaled.gameWidth,
            gameHeight = scaled.gameHeight
        )
        assertEquals(600f, gx, 0.01f)
        assertEquals(270f, gy, 0.01f)
    }

    @Test
    fun `CriticalNativeTest and Zalith bridge classes expose exact required JNI methods`() {
        val loader = this::class.java.classLoader
        val criticalTestCls = Class.forName("com.movtery.zalithlauncher.game.input.CriticalNativeTest", false, loader)
        assertNotNull(criticalTestCls.getMethod("invokeTest"))
        assertNotNull(criticalTestCls.getMethod("testCriticalNative", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType))

        val cbCls = Class.forName("org.lwjgl.glfw.CallbackBridge", false, loader)
        assertNotNull(cbCls.getDeclaredMethod("accessAndroidClipboard", Int::class.javaPrimitiveType, String::class.java))
        assertNotNull(cbCls.getDeclaredMethod("onGrabStateChanged", Boolean::class.javaPrimitiveType))
        assertNotNull(cbCls.getDeclaredMethod("onGraphicOutput"))
        assertNotNull(cbCls.getDeclaredMethod("onDirectInputEnable"))
        assertNotNull(cbCls.getDeclaredMethod("nativeSendCursorPos", Float::class.javaPrimitiveType, Float::class.javaPrimitiveType))
        assertNotNull(cbCls.getDeclaredMethod("nativeSendScreenSize", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType))

        val zlCls = Class.forName("com.movtery.zalithlauncher.bridge.ZLBridge", false, loader)
        assertNotNull(zlCls.getMethod("initializeGameExitHook"))
        assertNotNull(zlCls.getMethod("setupBridgeWindow", Any::class.java))
        assertNotNull(zlCls.getMethod("setLdLibraryPath", String::class.java))
    }

    @Test
    fun `gamepad deadzone zeroes small noise and clamps range`() {
        assertEquals(0f, GlfwInputMapper.applyDeadzone(0.08f), 0.0001f)
        assertEquals(0.75f, GlfwInputMapper.applyDeadzone(0.75f), 0.0001f)
        assertEquals(-1f, GlfwInputMapper.applyDeadzone(-1.4f), 0.0001f)
    }
}
