package org.lwjgl.glfw;

import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import androidx.annotation.Keep;
import com.movtery.zalithlauncher.bridge.LoggerBridge;
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader;
import com.movtery.zalithlauncher.bridge.ZLNativeInvoker;
import com.kryon.launcher.core.runtime.sdl.SdlHostBridge;
import dalvik.annotation.optimization.CriticalNative;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Host-side GLFW callback &amp; input bridge required by libpojavexec.so and Android LWJGL 3.x.
 * Adapted from Zalith Launcher 2 / PojavLauncher (GPL-3.0).
 */
@Keep
public final class CallbackBridge {
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static final int CLIPBOARD_COPY = 2000;
    public static final int CLIPBOARD_PASTE = 2001;
    public static final int CLIPBOARD_OPEN = 2002;

    // ABI-compatible names used by LWJGL 3.4.1's SDLInit binding. Kryon
    // coordinates ART-side SDL setup through SdlHostBridge; Android surface
    // ownership stays with GameActivity and the existing engine window bridge.
    public static final int NOTIF_TYPE_SDL = 0;
    public static final int ACTION_INIT_LAUNCHER_INTEGRATION = 0;
    public static final int SDL = NOTIF_TYPE_SDL;
    public static final int INIT = ACTION_INIT_LAUNCHER_INTEGRATION;

    public static final int GLFW_FOCUSED = 0x00020001;

    public static volatile int windowWidth, windowHeight;
    public static volatile int physicalWidth, physicalHeight;
    public static float mouseX, mouseY, deltaX, deltaY;
    public static volatile boolean isGrabbing = false;
    public static volatile boolean holdingAlt, holdingCapslock, holdingCtrl, holdingNumlock, holdingShift;
    /** Last GLFW cursor shape requested by the game (e.g. I-beam over a text field). */
    public static volatile int sCursorShape = 0;

    public static final ByteBuffer sGamepadButtonBuffer;
    public static final FloatBuffer sGamepadAxisBuffer;
    public static volatile boolean sGamepadDirectInput = false;
    private static int sMouseButtonState;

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
        SdlHostBridge.sendCursorPos(mouseX, mouseY, false);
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
        SdlHostBridge.sendCursorPos(dx, dy, true);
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
        // Keep the existing GLFW path and mirror the key/text events into SDL only
        // when the ART-side SDL hand-off is ready.
        SdlHostBridge.sendKeyInput(keyCode, keyChar, scancode, mods, isDown);
    }

    public static void sendChar(char ch) {
        if (ch == '\u0000' || Character.isISOControl(ch)) return;
        int mods = getCurrentMods();
        try {
            nativeSendCharMods(ch, mods);
            nativeSendChar(ch);
        } catch (UnsatisfiedLinkError ignored) {
        }
        SdlHostBridge.sendTextInput(ch, mods);
    }

    public static void sendMouseButton(int button, boolean isDown) {
        try {
            nativeSendMouseButton(button, isDown ? 1 : 0, getCurrentMods());
        } catch (UnsatisfiedLinkError ignored) {
        }

        int androidButton;
        switch (button) {
            case 0: androidButton = MotionEvent.BUTTON_PRIMARY; break;
            case 1: androidButton = MotionEvent.BUTTON_SECONDARY; break;
            case 2: androidButton = MotionEvent.BUTTON_TERTIARY; break;
            case 3: androidButton = MotionEvent.BUTTON_FORWARD; break;
            case 4: androidButton = MotionEvent.BUTTON_BACK; break;
            default: androidButton = 0; break;
        }
        if (androidButton == 0) return;
        if (isDown) sMouseButtonState |= androidButton;
        else sMouseButtonState &= ~androidButton;
        SdlHostBridge.sendMouseButton(
                sMouseButtonState,
                isDown ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP,
                mouseX,
                mouseY
        );
    }

    public static void sendScroll(double xOffset, double yOffset) {
        try {
            nativeSendScroll(xOffset, yOffset);
        } catch (UnsatisfiedLinkError ignored) {
        }
        SdlHostBridge.sendScroll((float) xOffset, (float) yOffset);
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
        if (sMouseButtonState != 0) {
            SdlHostBridge.sendMouseButton(0, MotionEvent.ACTION_UP, mouseX, mouseY);
            sMouseButtonState = 0;
        }
    }

    @Keep
    public static boolean notifyLauncher(int type, int... action) {
        // LWJGL's native NotifyLauncher callback expects a boolean success result.
        // GameActivity arms SdlHostBridge only for an explicit SDL3 launch; other
        // versions and unrelated notifications retain the previous false result.
        try {
            return SdlHostBridge.notifyLauncher(type, action);
        } catch (Throwable error) {
            android.util.Log.w("CallbackBridge", "SDL launcher notification failed", error);
            return false;
        }
    }

    /**
     * ART-side forwarder used by the reference launcher. The embedded game VM
     * loads its own CallbackBridge class from LWJGL's merged-modules jar, where
     * nativeNotifyLauncher is declared as native boolean (I[I)Z. Those classes
     * have different defining class loaders, so this ART method must retain the
     * reference launcher's void descriptor rather than replacing it with the
     * game-VM declaration.
     */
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
        // Minecraft sets an I-beam cursor when hovering text fields. Expose it so the
        // launcher can open its keyboard bar automatically when a field is focused.
        sCursorShape = shape;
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
    @Keep @CriticalNative private static native void nativeSendCursorPos(float x, float y);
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
        // engineReady is initialized to false up front: a final local variable
        // assigned in BOTH the try and the catch blocks is rejected by javac's
        // definite-assignment analysis ("variable engineReady might already have
        // been assigned"), which broke the entire build. A plain boolean keeps
        // the exact same runtime behaviour.
        boolean engineReady = false;
        try {
            NativeLibraryLoader.loadPojavLib();
            engineReady = true;
        } catch (UnsatisfiedLinkError e) {
            // Never poison this class with an ExceptionInInitializerError: the touch controls
            // editor runs in this process before any engine pack exists, and every input
            // entry point below already tolerates a missing engine. Log through
            // android.util.Log because LoggerBridge.append is itself a native method that
            // would throw UnsatisfiedLinkError here and crash the static initializer.
            android.util.Log.w("KryonBridge", "Native engine unavailable during CallbackBridge init: " + e.getMessage());
        }
        ByteBuffer btnBuf = null;
        ByteBuffer axisBuf = null;
        try {
            btnBuf = nativeCreateGamepadButtonBuffer();
            axisBuf = nativeCreateGamepadAxisBuffer();
        } catch (UnsatisfiedLinkError e) {
            if (engineReady) {
                LoggerBridge.append("Warning: gamepad buffer JNI unavailable during init: " + e.getMessage());
            } else {
                android.util.Log.w("KryonBridge", "Gamepad buffer JNI unavailable (engine not loaded)");
            }
        }
        if (btnBuf == null || axisBuf == null) {
            if (engineReady) {
                LoggerBridge.append("Warning: native gamepad buffers returned null; allocating direct fallback");
            } else {
                android.util.Log.w("KryonBridge", "Engine not loaded; allocating direct gamepad buffer fallback");
            }
            if (btnBuf == null) btnBuf = ByteBuffer.allocateDirect(16);
            if (axisBuf == null) axisBuf = ByteBuffer.allocateDirect(24);
        }
        sGamepadButtonBuffer = btnBuf;
        sGamepadAxisBuffer = axisBuf.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
    }
}
