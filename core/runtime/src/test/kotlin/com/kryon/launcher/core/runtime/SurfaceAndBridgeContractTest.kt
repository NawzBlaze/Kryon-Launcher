package com.kryon.launcher.core.runtime

import android.app.Activity
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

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
    fun `surface floor never silently raises a deliberate low scale on small panels`() {
        // 854x480 landscape at 30%: the old 480x270 floor forced a 56% surface
        // (480px wide) no matter what the profile asked for. The 256x144 floor
        // lets the requested scale through: 256x144.
        val small = SurfaceScaleHelper.computeScaledSize(854, 480, 30)
        assertEquals(256, small.gameWidth)
        assertEquals(144, small.gameHeight)

        // Aspect-preserving path agrees on the same panel.
        val preserved = SurfaceScaleHelper.computeScaledSizePreserveAspect(854, 480, 30)
        assertEquals(256, preserved.gameWidth)
        assertEquals(144, preserved.gameHeight)

        // 720p-class panels are untouched by the floor at 30% (480x216).
        val phone = SurfaceScaleHelper.computeScaledSizePreserveAspect(1600, 720, 30)
        assertEquals(480, phone.gameWidth)
        assertEquals(216, phone.gameHeight)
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
        // This is the ART class. LWJGL's separate game-VM class in the pinned
        // merged-modules jar declares native boolean (I[I)Z; do not merge the
        // two class-loader contracts into one Android method signature.
        val artForwarder = cbCls.getDeclaredMethod(
            "nativeNotifyLauncher", Int::class.javaPrimitiveType, IntArray::class.java
        )
        assertEquals(java.lang.Void.TYPE, artForwarder.returnType)
        assertFalse(Modifier.isNative(artForwarder.modifiers))
        assertEquals(
            java.lang.Boolean.TYPE,
            cbCls.getDeclaredMethod(
                "notifyLauncher", Int::class.javaPrimitiveType, IntArray::class.java
            ).returnType
        )

        val zlCls = Class.forName("com.movtery.zalithlauncher.bridge.ZLBridge", false, loader)
        assertNotNull(zlCls.getMethod("initializeGameExitHook"))
        assertNotNull(zlCls.getMethod("setupBridgeWindow", Any::class.java))
        assertNotNull(zlCls.getMethod("setLdLibraryPath", String::class.java))
    }

    @Test
    fun `SDL message box helper keeps the host-aware JNI signature`() {
        val sdlCls = Class.forName("org.libsdl.app.SDLActivity", false, this::class.java.classLoader)
        val method = sdlCls.getDeclaredMethod(
            "messageboxShowMessageBox",
            Activity::class.java,
            Int::class.javaPrimitiveType,
            String::class.java,
            String::class.java,
            IntArray::class.java,
            IntArray::class.java,
            Array<String>::class.java,
            IntArray::class.java
        )
        assertEquals(Int::class.javaPrimitiveType, method.returnType)
        assertTrue(Modifier.isStatic(method.modifiers))
    }

    @Test
    fun `gamepad deadzone zeroes small noise and clamps range`() {
        assertEquals(0f, GlfwInputMapper.applyDeadzone(0.08f), 0.0001f)
        assertEquals(0.75f, GlfwInputMapper.applyDeadzone(0.75f), 0.0001f)
        assertEquals(-1f, GlfwInputMapper.applyDeadzone(-1.4f), 0.0001f)
    }

    @Test
    fun `SDL reverse key mapping reuses GLFW aliases and prefers SDL keycodes`() {
        assertEquals(256, GlfwInputMapper.mapAndroidKeyToGlfw(KeyEvent.KEYCODE_BACK))
        assertEquals(268, GlfwInputMapper.mapAndroidKeyToGlfw(KeyEvent.KEYCODE_HOME))
        assertEquals(348, GlfwInputMapper.mapAndroidKeyToGlfw(KeyEvent.KEYCODE_MENU))
        assertEquals(50, GlfwInputMapper.mapAndroidKeyToGlfw(KeyEvent.KEYCODE_AT))
        assertEquals(51, GlfwInputMapper.mapAndroidKeyToGlfw(KeyEvent.KEYCODE_POUND))
        assertEquals(334, GlfwInputMapper.mapAndroidKeyToGlfw(KeyEvent.KEYCODE_PLUS))
        assertEquals(44, GlfwInputMapper.mapAndroidKeyToGlfw(KeyEvent.KEYCODE_NUMPAD_COMMA))

        assertEquals(KeyEvent.KEYCODE_A, GlfwInputMapper.mapGlfwKeyToAndroid(65))
        assertEquals(KeyEvent.KEYCODE_ESCAPE, GlfwInputMapper.mapGlfwKeyToAndroid(256))
        assertEquals(KeyEvent.KEYCODE_MOVE_HOME, GlfwInputMapper.mapGlfwKeyToAndroid(268))
        assertEquals(KeyEvent.KEYCODE_FORWARD_DEL, GlfwInputMapper.mapGlfwKeyToAndroid(261))
        assertEquals(KeyEvent.KEYCODE_NUMPAD_ADD, GlfwInputMapper.mapGlfwKeyToAndroid(334))
        assertEquals(KeyEvent.KEYCODE_MENU, GlfwInputMapper.mapGlfwKeyToAndroid(348))
        assertEquals(KeyEvent.KEYCODE_UNKNOWN, GlfwInputMapper.mapGlfwKeyToAndroid(-1))
    }
}
