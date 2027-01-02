package com.kryon.launcher.core.runtime.sdl;

import android.app.Activity;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;

import com.kryon.launcher.core.runtime.GlfwInputMapper;
import com.kryon.launcher.core.runtime.NativeBridge;

import org.libsdl.app.HIDDeviceManager;
import org.libsdl.app.SDL;
import org.libsdl.app.SDLAudioManager;
import org.libsdl.app.SDLActivity;
import org.libsdl.app.SDLControllerManager;

import java.io.File;

/**
 * Owns the Android-side SDL hand-off for Minecraft 26.x/LWJGL 3.4.1.
 *
 * <p>The order here mirrors the engine contract: load SDL from the Android class loader,
 * register the Activity/audio/controller JNI method tables, initialize their Java callback
 * owners, and publish Kryon's existing Surface. The packed SDL3 binary checks the flag set by
 * {@code SDL_SetMainReady} in {@code SDL_InitSubSystem}; that flag is set explicitly here after
 * the ART load, before the game VM is allowed to finish SDL initialization.</p>
 *
 * <p>This class is used only when {@link #configure} was given a true SDL flag. GLFW-based
 * versions never enter it and retain their existing native library ordering. SDL libraries
 * remain process-loaded across launches; Java-side readiness and host references are reset.</p>
 */
public final class SdlHostBridge {
    private static final String TAG = "KryonSdl";
    private static final Object LOCK = new Object();

    private static final int STATE_DISABLED = 0;
    private static final int STATE_ARMED = 1;
    private static final int STATE_LOADING = 2;
    private static final int STATE_READY = 3;
    private static final int STATE_FAILED = 4;

    private static volatile boolean bridgeEnabled;
    private static int state = STATE_DISABLED;
    private static boolean jniReady;
    private static boolean loading;
    private static boolean javaInitialized;
    private static boolean sdl3Loaded;
    private static boolean sdl2Loaded;
    private static boolean surfaceCreatedAnnounced;
    private static String lastError = "";

    private static String engineDir = "";
    private static String sdl3Path = "";
    private static String sdl2Path = "";
    private static Activity hostActivity;
    private static Surface hostSurface;
    private static int surfaceWidth;
    private static int surfaceHeight;
    private static int deviceWidth;
    private static int deviceHeight;
    private static float density = 1.0f;
    private static float refreshRate = 60.0f;

    private static HIDDeviceManager hidDeviceManager;
    private static TextInputHandler textInputHandler;
    private static volatile MainReadyCallback mainReadyCallback;

    /** Receives the actual result of the ART/native main-ready hand-off. */
    public interface MainReadyCallback {
        void onReady(String libraryPath, String status);
    }

    public interface TextInputHandler {
        void show();
        void hide();
    }

    private SdlHostBridge() {
    }

    /** Set the per-launch diagnostics callback; passing null unregisters it. */
    public static void setMainReadyCallback(MainReadyCallback callback) {
        mainReadyCallback = callback;
    }

    /** Configure the per-launch SDL paths. This method performs no native loading. */
    public static void configure(
            boolean enabled,
            String nativeEngineDir,
            String configuredSdl3Path,
            String configuredSdl2Path
    ) {
        if (!enabled) {
            // A disabled launch must not retain an old Activity callback or readiness flag.
            clearHost();
            synchronized (LOCK) {
                engineDir = nativeEngineDir == null ? "" : nativeEngineDir;
                sdl3Path = configuredSdl3Path == null ? "" : configuredSdl3Path;
                sdl2Path = configuredSdl2Path == null ? "" : configuredSdl2Path;
                state = STATE_DISABLED;
                lastError = "";
            }
            return;
        }
        synchronized (LOCK) {
            bridgeEnabled = true;
            engineDir = nativeEngineDir == null ? "" : nativeEngineDir;
            sdl3Path = configuredSdl3Path == null ? "" : configuredSdl3Path;
            sdl2Path = configuredSdl2Path == null ? "" : configuredSdl2Path;
            if (engineDir.length() > 0) {
                if (sdl3Path.length() == 0) sdl3Path = new File(engineDir, "libSDL3.so").getAbsolutePath();
                if (sdl2Path.length() == 0) sdl2Path = new File(engineDir, "libSDL2.so").getAbsolutePath();
            }
            if (!jniReady && !loading) {
                state = STATE_ARMED;
                lastError = "";
            }
        }
    }

    /** Attach Kryon's current Surface without initializing SDL or calling native methods. */
    public static void attachSurface(
            Activity activity,
            Surface surface,
            int surfaceW,
            int surfaceH,
            int physicalW,
            int physicalH
    ) {
        DisplayMetrics metrics = displayMetrics(activity);
        float densityValue = metrics.densityDpi > 0 ? metrics.densityDpi / 160.0f : 1.0f;
        float rate = activity != null && activity.getWindowManager() != null
                ? activity.getWindowManager().getDefaultDisplay().getRefreshRate()
                : 60.0f;
        final boolean announce;
        final boolean enabled;
        synchronized (LOCK) {
            boolean newSurface = hostSurface != surface;
            hostActivity = activity;
            hostSurface = surface;
            surfaceWidth = surfaceW;
            surfaceHeight = surfaceH;
            deviceWidth = physicalW > 0 ? physicalW : metrics.widthPixels;
            deviceHeight = physicalH > 0 ? physicalH : metrics.heightPixels;
            density = densityValue;
            refreshRate = rate > 0.0f ? rate : 60.0f;
            if (newSurface) surfaceCreatedAnnounced = false;
            enabled = bridgeEnabled;
            announce = enabled && jniReady && surface != null && surface.isValid();
        }
        if (!enabled) return;
        // SDL.initialize() only resets Java callback owners. It must happen before
        // nativeSetupJNI(), while the Activity context is still available; loading
        // SDL itself remains deferred until LWJGL's notification callback.
        ensureJavaInitialized(activity);
        SDLActivity.attachHost(
                activity, surface, surfaceW, surfaceH, deviceWidth, deviceHeight, density, refreshRate);
        SDL.setContext(activity);
        SDLControllerManager.initializeDeviceListener();
        if (announce) announceSurface();
    }

    /** Update the existing surface after a resize; safe before and after JNI setup. */
    public static void updateSurfaceSize(
            Surface surface,
            int surfaceW,
            int surfaceH,
            int physicalW,
            int physicalH
    ) {
        final boolean announce;
        final boolean enabled;
        synchronized (LOCK) {
            if (surface != hostSurface) return;
            surfaceWidth = surfaceW;
            surfaceHeight = surfaceH;
            deviceWidth = physicalW > 0 ? physicalW : deviceWidth;
            deviceHeight = physicalH > 0 ? physicalH : deviceHeight;
            enabled = bridgeEnabled;
            announce = enabled && jniReady && surface != null && surface.isValid();
        }
        if (!enabled) return;
        SDLActivity.updateSurfaceSize(
                surfaceW, surfaceH, deviceWidth, deviceHeight, density, refreshRate);
        if (announce) announceSurface();
    }

    /** Detach SDL's view of the Surface while retaining the loaded JNI library. */
    public static void detachSurface() {
        final boolean notify;
        final boolean enabled;
        synchronized (LOCK) {
            enabled = bridgeEnabled;
            notify = enabled && jniReady && hostSurface != null && surfaceCreatedAnnounced;
            hostSurface = null;
            surfaceCreatedAnnounced = false;
        }
        if (notify) {
            try {
                SDLActivity.onNativeSurfaceDestroyed();
            } catch (Throwable error) {
                Log.w(TAG, "SDL surface destruction failed", error);
            }
        }
        if (enabled) SDLActivity.clearSurface();
    }

    /** Release Activity references and per-launch Java state when GameActivity is destroyed. */
    public static void clearHost() {
        SDLControllerManager.setDeviceSyncEnabled(false);
        detachSurface();
        final HIDDeviceManager hid;
        final boolean wasEnabled;
        synchronized (LOCK) {
            hid = hidDeviceManager;
            hidDeviceManager = null;
            hostActivity = null;
            textInputHandler = null;
            javaInitialized = false;
            jniReady = false;
            surfaceCreatedAnnounced = false;
            loading = false;
            state = STATE_DISABLED;
            wasEnabled = bridgeEnabled;
            bridgeEnabled = false;
        }
        if (wasEnabled || hid != null) {
            // Unregister before dropping the Context. Otherwise an audio hot-plug
            // callback can outlive GameActivity and retain the old Activity.
            SDLAudioManager.unregisterAudioDeviceCallback();
            if (hid != null) HIDDeviceManager.release(hid);
        }
        SDLControllerManager.shutdown();
        SDLActivity.clearHost();
        SDL.setContext(null);
        // Also clear the audio context when the subsystem mask excluded audio.
        SDLAudioManager.setContext(null);
    }

    /**
     * Initialize only Java-side SDL callback owners and the host context.
     *
     * <p>The reference launcher does this during surface preparation, before
     * {@code SDL.setupJNI()}. None of these calls loads a native library, so doing them here
     * does not reintroduce the Activity-classloader SDL preload that the game VM must avoid.</p>
     */
    private static void ensureJavaInitialized(Activity activity) {
        synchronized (LOCK) {
            if (javaInitialized) return;
            if (activity == null) {
                throw new IllegalStateException("SDL hand-off has no host Activity");
            }
            SDL.initialize();
            SDL.setContext(activity);
            javaInitialized = true;
        }
    }

    /**
     * CallbackBridge entry point. Only SDL notification type 0/action 0 is handled; all
     * other launcher versions and unrelated notifications keep their previous behavior.
     */
    public static boolean notifyLauncher(int type, int... action) {
        if (!bridgeEnabled || type != 0 || action == null || action.length == 0 || action[0] != 0) {
            return false;
        }
        boolean result = false;
        try {
            result = initializeSdl();
            return result;
        } finally {
            // Preserve the real result in crash diagnostics, including an exception
            // escaping initializeSdl before its own catch block can run.
            reportMainReady(result);
        }
    }

    private static void reportMainReady(boolean ready) {
        final MainReadyCallback callback;
        final String libraryPath;
        final String status;
        synchronized (LOCK) {
            callback = mainReadyCallback;
            libraryPath = sdl3Path;
            status = ready ? "returned true" : "returned false"
                    + (lastError.isEmpty() ? "" : ": " + lastError);
        }
        if (callback == null) return;
        try {
            callback.onReady(libraryPath, status);
        } catch (Throwable error) {
            Log.w(TAG, "SDL main-ready diagnostics callback failed", error);
        }
    }

    private static boolean initializeSdl() {
        synchronized (LOCK) {
            if (jniReady) {
                if (hostSurface != null && hostSurface.isValid()) announceSurface();
                return state != STATE_FAILED;
            }
            if (loading || !bridgeEnabled) return false;
            if (hostActivity == null || hostSurface == null || !hostSurface.isValid()) {
                lastError = "SDL hand-off requested without a valid Kryon surface";
                Log.w(TAG, lastError);
                return false;
            }
            if (!isUsableFile(sdl3Path) || !isUsableFile(sdl2Path)) {
                lastError = "SDL engine libraries are missing: " + sdl3Path + ", " + sdl2Path;
                state = STATE_FAILED;
                Log.e(TAG, lastError);
                return false;
            }
            loading = true;
            state = STATE_LOADING;
            SDLControllerManager.setDeviceSyncEnabled(false);
        }

        try {
            synchronized (LOCK) {
                // Re-check after waiting for another hand-off thread.
                if (jniReady) return true;
                // Surface preparation normally performs this already. Keep a fallback for
                // a callback that arrives before attachSurface returns, without moving any
                // native load ahead of the callback.
                ensureJavaInitialized(hostActivity);
                // This load happens only from LWJGL's notification callback, after the
                // game class loader has entered SDL_Init. Do not move it into the
                // prelaunch NativeLibraryLoader path: that path explicitly forbids an
                // Activity-classloader SDL preload because Fabric/Knot uses another
                // class loader. System.load also gives ART the opportunity to invoke
                // SDL's JNI_OnLoad and register the shim method tables.
                if (!sdl3Loaded) {
                    System.load(sdl3Path);
                    sdl3Loaded = true;
                }
                // SDL_InitSubSystem in the packed libSDL3.so rejects initialization until
                // SDL_SetMainReady has set its main-ready flag. nativeSetupJNI() only registers
                // Java callbacks; it does not set that flag. Use PR #151's helper here, after
                // the ART load, so the same library instance is marked ready before SDL.setupJNI.
                if (!NativeBridge.INSTANCE.sdlSetMainReady(sdl3Path)) {
                    throw new IllegalStateException("SDL_SetMainReady failed for " + sdl3Path);
                }
                if (!sdl2Loaded) {
                    System.load(sdl2Path);
                    sdl2Loaded = true;
                }
                SDLActivity.attachHost(
                        hostActivity, hostSurface, surfaceWidth, surfaceHeight,
                        deviceWidth, deviceHeight, density, refreshRate);

                // Register Activity, audio and controller callbacks only after the native
                // library and its main-ready flag are both available.
                SDL.setupJNI();
                SDLControllerManager.setDeviceSyncEnabled(true);

                // Java callback owners and the context were initialized before
                // setupJNI(); do not reset them again after native setup.
                SDL.setContext(hostActivity);

                jniReady = true;
                state = STATE_READY;
                lastError = "";

                // HIDAPI is compiled into the packed engine. Acquire the pinned
                // USB/Bluetooth callback owner after Java initialization, as the
                // reference SDL lifecycle does, so hot-plug and report callbacks have
                // a valid manager instead of missing instance method IDs.
                try {
                    if (SDLActivity.nativeIsHIDAPIEnabled() && hidDeviceManager == null) {
                        hidDeviceManager = HIDDeviceManager.acquire(hostActivity);
                    }
                } catch (Throwable error) {
                    Log.w(TAG, "SDL HID callback unavailable; continuing without HID devices", error);
                }

                // The reference performs one immediate enumeration after JNI setup;
                // Android's throttled native scan can otherwise miss a connected pad.
                try {
                    SDLControllerManager.initializeDeviceListener();
                    SDLControllerManager.pollInputDevicesSafely("jni-setup");
                } catch (Throwable error) {
                    Log.w(TAG, "SDL controller discovery unavailable; continuing", error);
                }
            }
            announceSurface();
            return state != STATE_FAILED;
        } catch (Throwable error) {
            synchronized (LOCK) {
                state = STATE_FAILED;
                lastError = error.getClass().getSimpleName() + ": " + error.getMessage();
            }
            Log.e(TAG, "SDL Android hand-off failed", error);
            return false;
        } finally {
            synchronized (LOCK) {
                loading = false;
            }
        }
    }

    private static void announceSurface() {
        final Activity activity;
        final Surface surface;
        final int sw;
        final int sh;
        final int dw;
        final int dh;
        final float densityValue;
        final float rate;
        final boolean create;
        synchronized (LOCK) {
            if (!jniReady || hostActivity == null || hostSurface == null || !hostSurface.isValid()) return;
            activity = hostActivity;
            surface = hostSurface;
            sw = surfaceWidth;
            sh = surfaceHeight;
            dw = deviceWidth;
            dh = deviceHeight;
            densityValue = density;
            rate = refreshRate;
            create = !surfaceCreatedAnnounced;
        }
        try {
            SDLActivity.attachHost(activity, surface, sw, sh, dw, dh, densityValue, rate);
            if (create) {
                SDLActivity.onNativeSurfaceCreated();
                synchronized (LOCK) {
                    surfaceCreatedAnnounced = true;
                }
            }
            SDLActivity.nativeSetScreenResolution(sw, sh, dw, dh, densityValue, rate);
            SDLActivity.onNativeResize();
            SDLActivity.onNativeSurfaceChanged();
            synchronized (LOCK) {
                state = STATE_READY;
                lastError = "";
            }
        } catch (Throwable error) {
            synchronized (LOCK) {
                lastError = error.getClass().getSimpleName() + ": " + error.getMessage();
                state = STATE_FAILED;
            }
            Log.e(TAG, "SDL surface announcement failed", error);
        }
    }

    public static boolean isEnabled() {
        synchronized (LOCK) {
            return bridgeEnabled && jniReady && state != STATE_FAILED
                    && hostSurface != null && hostSurface.isValid();
        }
    }

    public static boolean isJniReady() {
        synchronized (LOCK) {
            return jniReady;
        }
    }

    /** Called by Compose when its text field gains or loses focus. */
    public static void setTextInputActive(boolean active) {
        SDLActivity.setTextInputActive(active);
    }

    /** Forward a GLFW key to SDL's Android key queue and, when appropriate, its text queue. */
    public static void sendKeyInput(
            int glfwKeyCode, char value, int scanCode, int modifiers, boolean down) {
        if (!isEnabled() || glfwKeyCode <= 0) return;
        int androidKeyCode = GlfwInputMapper.mapGlfwKeyToAndroid(glfwKeyCode);
        if (androidKeyCode == KeyEvent.KEYCODE_UNKNOWN) return;
        try {
            if (down) {
                SDLActivity.onNativeKeyDown(androidKeyCode);
                sendTextInput(value, modifiers);
            } else {
                SDLActivity.onNativeKeyUp(androidKeyCode);
            }
        } catch (Throwable error) {
            Log.w(TAG, "SDL key delivery failed", error);
        }
    }

    /** Forward a gamepad key without taking ownership of Kryon's GLFW button buffer. */
    public static boolean sendGamepadKey(KeyEvent event) {
        if (!isEnabled() || event == null) return false;
        try {
            return SDLControllerManager.handleKeyEvent(event);
        } catch (Throwable error) {
            Log.w(TAG, "SDL gamepad key delivery failed", error);
            return false;
        }
    }

    /** Forward normalized Android joystick ranges to SDL's controller backend. */
    public static boolean sendGamepadMotion(MotionEvent event) {
        if (!isEnabled() || event == null) return false;
        try {
            return SDLControllerManager.handleJoystickMotionEvent(event);
        } catch (Throwable error) {
            Log.w(TAG, "SDL gamepad motion delivery failed", error);
            return false;
        }
    }

    /** Forward absolute or captured-pointer motion to SDL. */
    public static void sendCursorPos(float x, float y, boolean relative) {
        if (!isEnabled()) return;
        try {
            SDLActivity.onNativeMouse(0, MotionEvent.ACTION_MOVE, x, y, relative);
        } catch (Throwable error) {
            Log.w(TAG, "SDL cursor delivery failed", error);
        }
    }

    /** Forward the accumulated Android mouse button state to SDL. */
    public static void sendMouseButton(int buttonState, int action, float x, float y) {
        if (!isEnabled()) return;
        try {
            SDLActivity.onNativeMouse(buttonState, action, x, y, false);
        } catch (Throwable error) {
            Log.w(TAG, "SDL mouse-button delivery failed", error);
        }
    }

    /** Forward a scroll delta to SDL's mouse event queue. */
    public static void sendScroll(float x, float y) {
        if (!isEnabled()) return;
        try {
            SDLActivity.onNativeMouse(0, MotionEvent.ACTION_SCROLL, x, y, false);
        } catch (Throwable error) {
            Log.w(TAG, "SDL scroll delivery failed", error);
        }
    }

    /**
     * Forward one printable character to SDL only when its text channel is active.
     * GLFW delivery remains in CallbackBridge; this method never synthesizes a key event.
     */
    public static void sendTextInput(char value, int modifiers) {
        final int glfwModControl = 0x0002;
        if (value == 0 || Character.isISOControl(value) || (modifiers & glfwModControl) != 0) return;
        if (!isEnabled() || !SDLActivity.isSDLTextInputActive()) return;
        SDLActivity.onNativeTextInput(String.valueOf(value));
    }

    public static String getLastError() {
        synchronized (LOCK) {
            return lastError;
        }
    }

    public static String getStatus() {
        synchronized (LOCK) {
            switch (state) {
                case STATE_ARMED: return "armed (waiting for SDL notification)";
                case STATE_LOADING: return "loading Android SDL JNI";
                case STATE_READY: return "ready";
                case STATE_FAILED: return "failed: " + lastError;
                default: return bridgeEnabled ? "armed" : "disabled (GLFW path)";
            }
        }
    }

    public static void setTextInputHandler(TextInputHandler handler) {
        synchronized (LOCK) {
            textInputHandler = handler;
        }
    }

    public static boolean showTextInput(int inputType, int x, int y, int width, int height) {
        final TextInputHandler handler;
        synchronized (LOCK) {
            handler = textInputHandler;
        }
        if (handler == null) return false;
        runOnMainThread(handler::show);
        return true;
    }

    public static void hideTextInput() {
        final TextInputHandler handler;
        synchronized (LOCK) {
            handler = textInputHandler;
        }
        if (handler != null) runOnMainThread(handler::hide);
    }

    private static void runOnMainThread(Runnable runnable) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            runnable.run();
        } else {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(runnable);
        }
    }

    private static boolean isUsableFile(String path) {
        if (path == null || path.length() == 0) return false;
        File file = new File(path);
        return file.isFile() && file.length() > 0L;
    }

    private static DisplayMetrics displayMetrics(Activity activity) {
        DisplayMetrics metrics = new DisplayMetrics();
        if (activity != null && activity.getWindowManager() != null) {
            activity.getWindowManager().getDefaultDisplay().getRealMetrics(metrics);
        }
        return metrics;
    }
}
