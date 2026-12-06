package org.lwjgl.glfw;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.Keep;
import com.movtery.zalithlauncher.bridge.LoggerBridge;
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader;
import com.movtery.zalithlauncher.bridge.ZLNativeInvoker;
import dalvik.annotation.optimization.CriticalNative;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Host-side GLFW callback & input bridge required by libpojavexec.so and Android LWJGL 3.x.
 * Adapted from Zalith Launcher 2 / PojavLauncher (GPL-3.0).
 */
@Keep
public final class CallbackBridge {
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static final int CLIPBOARD_COPY = 2000;
    public static final int CLIPBOARD_PASTE = 2001;
    public static final int CLIPBOARD_OPEN = 2002;

    public static final int GLFW_FOCUSED = 0x00020001;

    public static volatile int windowWidth, windowHeight;
    public static volatile int physicalWidth, physicalHeight;
    public static float mouseX, mouseY, deltaX, deltaY;
    public static volatile boolean isGrabbing = false;
    public static volatile boolean holdingAlt, holdingCapslock, holdingCtrl, holdingNumlock, holdingShift;

    public static final ByteBuffer sGamepadButtonBuffer;
    public static final FloatBuffer sGamepadAxisBuffer;
    public static volatile boolean sGamepadDirectInput = false;

    /**
     * Non-null when the native engine failed to load during class init. CallbackBridge
     * initializes fail-soft so that touching the class before any game launch (preview
     * mode, or an activity recreated after its launch config file was deleted) cannot
     * crash the app from View.layout; the input senders swallow the resulting
     * UnsatisfiedLinkError and NativeLibraryLoader.ensureLoaded() keeps reporting the
     * real reason to the launcher.
     */
    public static volatile String sNativeLoadError = null;

    public interface GrabStateListener {
        void onGrabChanged(boolean grabbing);
    }

    public interface GraphicOutputListener {
        void onGraphicOutput();
    }

    public static volatile GrabStateListener sGrabStateListener = null;
    public static volatile GraphicOutputListener sGraphicOutputListener = null;

    public static void setGraphicOutputListener(GraphicOutputListener listener) {
        sGraphicOutputListener = listener;
    }

    public static int getCurrentMods() {
        int mods = 0;
        if (holdingShift) mods |= 0x0001;
        if (holdingCtrl) mods |= 0x0002;
        if (holdingAlt) mods |= 0x0004;
        if (holdingCapslock) mods |= 0x0010;
        if (holdingNumlock) mods |= 0x0020;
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
        sendKeyPress(keyCode, '\u0000', 0, isDown);
    }

    public static void sendKeyPress(int keyCode, char keyChar, int scancode, boolean isDown) {
        if (keyCode == 340 || keyCode == 344) holdingShift = isDown;
        if (keyCode == 341 || keyCode == 345) holdingCtrl = isDown;
        if (keyCode == 342 || keyCode == 346) holdingAlt = isDown;
        if (keyCode == 280 && isDown) holdingCapslock = !holdingCapslock;
        if (keyCode == 282 && isDown) holdingNumlock = !holdingNumlock;

        int mods = getCurrentMods();
        try {
            if (keyCode > 0) {
                nativeSendKey(keyCode, scancode, isDown ? 1 : 0, mods);
            }
            if (isDown && keyChar != '\u0000' && !Character.isISOControl(keyChar)) {
                nativeSendCharMods(keyChar, mods);
                nativeSendChar(keyChar);
            }
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    public static void sendChar(char ch) {
        if (ch == '\u0000' || Character.isISOControl(ch)) return;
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

    public static void sendScroll(double xOffset, double yOffset) {
        try {
            nativeSendScroll(xOffset, yOffset);
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    public static void resetInputState() {
        holdingAlt = false;
        holdingCapslock = false;
        holdingCtrl = false;
        holdingNumlock = false;
        holdingShift = false;
        deltaX = 0f;
        deltaY = 0f;
        try {
            nativeResetInputState();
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
        if (type == CLIPBOARD_OPEN) {
            if (copy != null) {
                ZLNativeInvoker.openLink(copy);
            }
            return null;
        }
        if (type == CLIPBOARD_COPY && handler != null && copy != null) {
            MAIN_HANDLER.post(() -> handler.setClipboardText(copy));
            return null;
        }
        if (type == CLIPBOARD_PASTE && handler != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                return handler.getClipboardText();
            }
            AtomicReference<String> ref = new AtomicReference<>("");
            CountDownLatch latch = new CountDownLatch(1);
            MAIN_HANDLER.post(() -> {
                try {
                    String text = handler.getClipboardText();
                    ref.set(text != null ? text : "");
                } finally {
                    latch.countDown();
                }
            });
            try {
                latch.await(1500, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ref.get();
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
        // Optional cursor shape hint
    }

    @Keep
    private static void onGraphicOutput() {
        GraphicOutputListener listener = sGraphicOutputListener;
        if (listener != null) {
            MAIN_HANDLER.post(listener::onGraphicOutput);
        }
    }

    @Keep @CriticalNative public static native void nativeSetUseInputStackQueue(boolean useInputStackQueue);
    @Keep @CriticalNative private static native boolean nativeSendChar(char codepoint);
    @Keep @CriticalNative private static native boolean nativeSendCharMods(char codepoint, int mods);
    @Keep @CriticalNative private static native void nativeSendKey(int key, int scancode, int action, int mods);
    @Keep @CriticalNative private static native boolean nativeSendCursorPos(float x, float y);
    @Keep @CriticalNative private static native void nativeSendMouseButton(int button, int action, int mods);
    @Keep @CriticalNative public static native void nativeResetInputState();
    @Keep @CriticalNative public static native void nativeSendScroll(double xoffset, double yoffset);
    @Keep @CriticalNative public static native void nativeSendScreenSize(int width, int height);
    @Keep public static native void nativeSetWindowAttrib(int attrib, int value);
    @Keep public static native void nativeSetGrabbing(boolean grab);
    @Keep public static native int getCurrentFps();
    @Keep public static native boolean nativeEnableGamepadDirectInput();

    private static native ByteBuffer nativeCreateGamepadButtonBuffer();
    private static native ByteBuffer nativeCreateGamepadAxisBuffer();

    static {
        try {
            NativeLibraryLoader.loadPojavLib();
        } catch (Throwable t) {
            // Fail soft: GameActivity reads bridge fields from View.layout before any JVM
            // launch, and Android can recreate that activity after the launch config file
            // was already deleted. Throwing UnsatisfiedLinkError from <clinit> there killed
            // the whole app ("Native engine directory is not configured"); recording the
            // reason keeps the class usable and ensureLoaded() still surfaces the error.
            sNativeLoadError = t.getClass().getSimpleName() + ": " + t.getMessage();
            try {
                LoggerBridge.append("CallbackBridge: native engine load failed - " + sNativeLoadError);
            } catch (Throwable ignored) {
                // LoggerBridge itself dlopens the engine; unavailable here is fine.
            }
        }
        ByteBuffer btnBuf = null;
        ByteBuffer axisBuf = null;
        try {
            btnBuf = nativeCreateGamepadButtonBuffer();
            axisBuf = nativeCreateGamepadAxisBuffer();
        } catch (UnsatisfiedLinkError e) {
            LoggerBridge.append("Warning: gamepad buffer JNI unavailable during init: " + e.getMessage());
        }
        if (btnBuf == null || axisBuf == null) {
            LoggerBridge.append("Warning: native gamepad buffers returned null; allocating direct fallback");
            if (btnBuf == null) btnBuf = ByteBuffer.allocateDirect(16);
            if (axisBuf == null) axisBuf = ByteBuffer.allocateDirect(24);
        }
        sGamepadButtonBuffer = btnBuf;
        sGamepadAxisBuffer = axisBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
    }
}
