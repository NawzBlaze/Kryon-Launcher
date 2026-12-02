package org.lwjgl.glfw;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.Keep;
import com.movtery.zalithlauncher.bridge.LoggerBridge;
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader;
import com.movtery.zalithlauncher.bridge.ZLNativeInvoker;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import dalvik.annotation.optimization.CriticalNative;

/**
 * Host-side GLFW callback & input bridge required by libpojavexec.so and Android LWJGL 3.3.3.
 * Adapted from Zalith Launcher 2 / PojavLauncher (GPL-3.0).
 */
@Keep
public final class CallbackBridge {
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static final int CLIPBOARD_COPY = 2000;
    public static final int CLIPBOARD_PASTE = 2001;
    public static final int CLIPBOARD_OPEN = 2002;

    public static volatile int windowWidth, windowHeight;
    public static volatile int physicalWidth, physicalHeight;
    public static float mouseX, mouseY, deltaX, deltaY;
    public static volatile boolean isGrabbing = false;
    public static volatile boolean holdingAlt, holdingCapslock, holdingCtrl, holdingNumlock, holdingShift;

    public static final ByteBuffer sGamepadButtonBuffer;
    public static final FloatBuffer sGamepadAxisBuffer;
    public static boolean sGamepadDirectInput = false;

    public interface GrabStateListener {
        void onGrabChanged(boolean grabbing);
    }

    public static volatile GrabStateListener sGrabStateListener = null;

    public static int getCurrentMods() {
        int mods = 0;
        if (holdingAlt) mods |= 0x0004;
        if (holdingCtrl) mods |= 0x0002;
        if (holdingShift) mods |= 0x0001;
        return mods;
    }

    public static void sendCursorPos(float x, float y) {
        mouseX = x;
        mouseY = y;
        deltaX = 0f;
        deltaY = 0f;
        try {
            nativeSendCursorPos(mouseX, mouseY);
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    public static void sendCursorDelta(float dx, float dy) {
        deltaX = dx;
        deltaY = dy;
        mouseX += dx;
        mouseY += dy;
        try {
            nativeSendCursorPos(mouseX, mouseY);
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    public static void sendKeyPress(int keyCode, boolean isDown) {
        if (keyCode == 340) holdingShift = isDown;
        if (keyCode == 341) holdingCtrl = isDown;
        try {
            nativeSendKey(keyCode, 0, isDown ? 1 : 0, getCurrentMods());
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    public static void sendChar(char ch) {
        try {
            int mods = getCurrentMods();
            nativeSendCharMods(ch, mods);
            nativeSendChar(ch);
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    public static void sendMouseButton(int button, boolean isDown) {
        try {
            nativeSendMouseButton(button, isDown ? 1 : 0, getCurrentMods());
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    @Keep
    public static boolean notifyLauncher(int type, int... action) {
        return false;
    }

    @Keep
    public static void nativeNotifyLauncher(int type, int... action) {
        notifyLauncher(type, action);
    }

    @Keep
    private static String accessAndroidClipboard(int type, String copy) {
        ZLNativeInvoker.ClipboardBridgeHandler handler = ZLNativeInvoker.sClipboardHandler;
        if (type == CLIPBOARD_COPY && handler != null && copy != null) {
            MAIN_HANDLER.post(() -> handler.setClipboardText(copy));
        } else if (type == CLIPBOARD_PASTE && handler != null) {
            return handler.getClipboardText();
        }
        return "";
    }

    @Keep
    private static void onDirectInputEnable() {
        sGamepadDirectInput = true;
    }

    @Keep
    private static void onGrabStateChanged(final boolean grabbing) {
        isGrabbing = grabbing;
        deltaX = 0f;
        deltaY = 0f;
        GrabStateListener listener = sGrabStateListener;
        if (listener != null) {
            MAIN_HANDLER.post(() -> listener.onGrabChanged(grabbing));
        }
    }

    @Keep
    private static void onCursorShapeChanged(final int shape) {
        // Optional desktop cursor hint
    }

    @Keep
    private static void onGraphicOutput() {
        // Surface frame output signal
    }

    @Keep @CriticalNative public static native void nativeSetUseInputStackQueue(boolean useInputStackQueue);
    @Keep @CriticalNative private static native boolean nativeSendChar(char codepoint);
    @Keep @CriticalNative private static native boolean nativeSendCharMods(char codepoint, int mods);
    @Keep @CriticalNative private static native void nativeSendKey(int key, int scancode, int action, int mods);
    @Keep @CriticalNative private static native void nativeSendCursorPos(float x, float y);
    @Keep @CriticalNative private static native void nativeSendMouseButton(int button, int action, int mods);
    @Keep @CriticalNative public static native void nativeResetInputState();
    @Keep @CriticalNative public static native void nativeSendScroll(double xoffset, double yoffset);
    @Keep @CriticalNative public static native void nativeSendScreenSize(int width, int height);
    @Keep public static native void nativeSetWindowAttrib(int attrib, int value);
    @Keep public static native void nativeSetGrabbing(boolean grab);
    @Keep public static native int getCurrentFps();

    private static native ByteBuffer nativeCreateGamepadButtonBuffer();
    private static native ByteBuffer nativeCreateGamepadAxisBuffer();

    static {
        NativeLibraryLoader.loadPojavLib();
        ByteBuffer btnBuf;
        ByteBuffer axisBuf;
        try {
            btnBuf = nativeCreateGamepadButtonBuffer();
            axisBuf = nativeCreateGamepadAxisBuffer();
        } catch (Throwable t) {
            LoggerBridge.append("Fallback gamepad buffer init");
            btnBuf = ByteBuffer.allocateDirect(64);
            axisBuf = ByteBuffer.allocateDirect(64);
        }
        sGamepadButtonBuffer = btnBuf;
        sGamepadAxisBuffer = axisBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
    }
}
