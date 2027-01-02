package org.libsdl.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.LocaleList;
import android.os.ParcelFileDescriptor;
import android.view.InputDevice;
import android.view.Surface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Keep;

import com.kryon.launcher.core.runtime.sdl.SdlHostBridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

/**
 * The small, host-owned part of SDL's Android JNI contract.
 *
 * <p>The engine's libSDL3.so registers native methods on this exact class name. It also
 * resolves the Java callbacks below while {@code nativeSetupJNI()} runs. Kryon deliberately
 * does not ship SDLActivity's Activity/View implementation: GameActivity already owns the
 * SurfaceView, EGL window and input UI. This class only supplies the static contracts SDL
 * needs and delegates the few UI requests to {@link SdlHostBridge}.</p>
 *
 * <p>Keep the native declarations in sync with the SDL binary used by the engine pack. In
 * particular, do not replace these with SDL 3.4.x's generic signatures: the 26.x engine uses
 * a newer Android contract (including the five-float pinch callbacks and HID methods).</p>
 */
@Keep
public final class SDLActivity {
    private static volatile Activity hostActivity;
    private static volatile Surface nativeSurface;
    private static volatile int surfaceWidth;
    private static volatile int surfaceHeight;
    private static volatile int deviceWidth;
    private static volatile int deviceHeight;
    private static volatile float density = 1.0f;
    private static volatile float refreshRate = 60.0f;
    private static volatile boolean backButtonTrapEnabled;
    private static volatile boolean relativeMouseEnabled;
    private static volatile boolean textInputActive;
    private static final Map<Integer, int[]> CUSTOM_CURSORS = new HashMap<>();
    private static int nextCursorId = 1;

    private SDLActivity() {
    }

    /** Reset Java-side SDL state without discarding the host Surface owned by GameActivity. */
    public static synchronized void initialize() {
        textInputActive = false;
        backButtonTrapEnabled = false;
        relativeMouseEnabled = false;
        synchronized (CUSTOM_CURSORS) {
            CUSTOM_CURSORS.clear();
            nextCursorId = 1;
        }
    }

    /** Called by Kryon before SDL is loaded; this method must not call into native code. */
    public static synchronized void attachHost(
            Activity activity,
            Surface surface,
            int surfaceW,
            int surfaceH,
            int deviceW,
            int deviceH,
            float densityValue,
            float rate
    ) {
        hostActivity = activity;
        nativeSurface = surface;
        surfaceWidth = surfaceW;
        surfaceHeight = surfaceH;
        deviceWidth = deviceW;
        deviceHeight = deviceH;
        density = densityValue > 0.0f ? densityValue : 1.0f;
        refreshRate = rate > 0.0f ? rate : 60.0f;
    }

    public static synchronized void updateSurfaceSize(
            int surfaceW,
            int surfaceH,
            int deviceW,
            int deviceH,
            float densityValue,
            float rate
    ) {
        surfaceWidth = surfaceW;
        surfaceHeight = surfaceH;
        deviceWidth = deviceW;
        deviceHeight = deviceH;
        density = densityValue > 0.0f ? densityValue : 1.0f;
        refreshRate = rate > 0.0f ? rate : 60.0f;
    }

    public static synchronized void clearSurface() {
        nativeSurface = null;
        textInputActive = false;
    }

    public static synchronized void clearHost() {
        hostActivity = null;
        nativeSurface = null;
        textInputActive = false;
        synchronized (CUSTOM_CURSORS) {
            CUSTOM_CURSORS.clear();
        }
    }

    // ---- Java callbacks resolved by SDL's nativeSetupJNI() ----

    public static Activity getContext() {
        return hostActivity;
    }

    public static String getDeviceFormFactor() {
        if (isAndroidTV()) return "tv";
        if (isTablet()) return "tablet";
        return "phone";
    }

    public static boolean getManifestEnvironmentVariables() {
        Activity activity = hostActivity;
        if (activity == null) return false;
        try {
            PackageManager pm = activity.getPackageManager();
            Bundle meta = pm.getApplicationInfo(activity.getPackageName(), PackageManager.GET_META_DATA).metaData;
            if (meta == null) return false;
            boolean found = false;
            for (String key : meta.keySet()) {
                if (!key.startsWith("SDL_ENV.")) continue;
                Object value = meta.get(key);
                if (value == null) continue;
                nativeSetenv(key.substring("SDL_ENV.".length()), value.toString());
                found = true;
            }
            return found;
        } catch (Throwable ignored) {
            // Environment metadata is optional. A missing metadata entry must not prevent
            // SDL's video/audio initialization from completing.
            return false;
        }
    }

    public static boolean isAndroidTV() {
        Activity activity = hostActivity;
        if (activity == null) return false;
        try {
            android.app.UiModeManager manager =
                    (android.app.UiModeManager) activity.getSystemService(Context.UI_MODE_SERVICE);
            return manager != null
                    && manager.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isChromebook() {
        Activity activity = hostActivity;
        if (activity == null) return false;
        try {
            PackageManager pm = activity.getPackageManager();
            return pm.hasSystemFeature("org.chromium.arc")
                    || pm.hasSystemFeature("org.chromium.arc.device_management");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isDeXMode() {
        // Samsung DeX is not used by Kryon's fixed game surface. Returning false is safer
        // than asking SDL to create a second desktop-style window.
        return false;
    }

    public static boolean isTablet() {
        Activity activity = hostActivity;
        if (activity == null) return false;
        try {
            return activity.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean openURL(String url) {
        Activity activity = hostActivity;
        if (activity == null || url == null) return false;
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void requestPermission(String permission, int requestCode) {
        Activity activity = hostActivity;
        if (activity == null || permission == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 23
                    && activity.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(new String[]{permission}, requestCode);
            } else {
                nativePermissionResult(requestCode, true);
            }
        } catch (Throwable ignored) {
            // Permission requests are best-effort for optional SDL features.
        }
    }

    public static boolean showToast(String message, int duration, int gravity, int xOffset, int yOffset) {
        Activity activity = hostActivity;
        if (activity == null || message == null) return false;
        runOnUiThread(() -> {
            try {
                Toast toast = Toast.makeText(activity, message, duration);
                toast.setGravity(gravity, xOffset, yOffset);
                toast.show();
            } catch (Throwable ignored) {
            }
        });
        return true;
    }

    public static boolean sendMessage(int command, int param) {
        // Kryon owns window commands. SDL can still query them without taking ownership of
        // GameActivity's layout or SurfaceView.
        return hostActivity != null;
    }

    public static int openFileDescriptor(String uri, String mode) {
        Activity activity = hostActivity;
        if (activity == null || uri == null) return -1;
        ParcelFileDescriptor descriptor = null;
        try {
            descriptor = activity.getContentResolver().openFileDescriptor(Uri.parse(uri), mode);
            return descriptor == null ? -1 : descriptor.detachFd();
        } catch (Throwable ignored) {
            if (descriptor != null) {
                try {
                    descriptor.close();
                } catch (Throwable ignoredClose) {
                }
            }
            return -1;
        }
    }

    public static void manualBackButton() {
        Activity activity = hostActivity;
        if (activity == null) return;
        runOnUiThread(() -> {
            try {
                activity.onBackPressed();
            } catch (Throwable ignored) {
            }
        });
    }

    public static boolean showFileDialog(
            String[] filters,
            boolean allowMultiple,
            int type,
            String title,
            int requestCode
    ) {
        // File dialogs are intentionally left to the launcher UI. Returning false tells SDL
        // that this optional feature is unavailable instead of creating an unowned Activity.
        return false;
    }

    /**
     * Host-activity counterpart of SDL's message-box callback. SDL looks this method up on
     * the runtime class returned by {@link #getContext()}, which is GameActivity in Kryon.
     * GameActivity forwards its seven-argument instance method here.
     */
    public static int messageboxShowMessageBox(
            final Activity host,
            final int flags,
            final String title,
            final String message,
            final int[] buttonFlags,
            final int[] buttonIds,
            final String[] buttonTexts,
            final int[] colors
    ) {
        if (host == null || host.isFinishing() || host.isDestroyed()) return -1;
        if (buttonFlags == null || buttonIds == null || buttonTexts == null
                || buttonFlags.length != buttonIds.length
                || buttonIds.length != buttonTexts.length
                || buttonIds.length == 0) {
            return -1;
        }

        final int[] selection = {-1};
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            host.runOnUiThread(() -> {
                try {
                    AlertDialog.Builder builder = new AlertDialog.Builder(host).setCancelable(false);
                    if (title != null) builder.setTitle(title);

                    final ArrayList<Button> extraButtons = new ArrayList<>();
                    if (buttonIds.length > 3) {
                        LinearLayout customView = new LinearLayout(host);
                        customView.setOrientation(LinearLayout.VERTICAL);
                        if (message != null) {
                            ScrollView messageScroll = new ScrollView(host);
                            TextView messageView = new TextView(host);
                            messageView.setText(message);
                            messageScroll.addView(messageView);
                            customView.addView(messageScroll);
                        }
                        for (int i = 3; i < buttonIds.length; ++i) {
                            Button button = new Button(host);
                            button.setText(buttonTexts[i]);
                            customView.addView(button);
                            extraButtons.add(button);
                        }
                        builder.setView(customView);
                    } else if (message != null) {
                        builder.setMessage(message);
                    }

                    final int slotCount = Math.min(buttonIds.length, 3);
                    for (int i = 0; i < slotCount; ++i) {
                        final int id = buttonIds[i];
                        DialogInterface.OnClickListener listener = (dialog, which) -> {
                            selection[0] = id;
                            dialog.dismiss();
                        };
                        if (i == slotCount - 1) {
                            builder.setPositiveButton(buttonTexts[i], listener);
                        } else if (i == 0 && slotCount == 3) {
                            builder.setNeutralButton(buttonTexts[i], listener);
                        } else {
                            builder.setNegativeButton(buttonTexts[i], listener);
                        }
                    }

                    final AlertDialog dialog = builder.create();
                    dialog.setOnDismissListener(unused -> latch.countDown());
                    for (int i = 3; i < buttonIds.length; ++i) {
                        final int id = buttonIds[i];
                        extraButtons.get(i - 3).setOnClickListener(view -> {
                            selection[0] = id;
                            dialog.dismiss();
                        });
                    }
                    dialog.show();
                } catch (Throwable error) {
                    android.util.Log.w("SDLActivity", "Failed to show SDL message box", error);
                    latch.countDown();
                }
            });
        } catch (Throwable error) {
            latch.countDown();
        }

        try {
            latch.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        return selection[0];
    }

    public static String getPreferredLocales() {
        try {
            LocaleList locales = LocaleList.getDefault();
            return locales == null || locales.isEmpty()
                    ? Locale.getDefault().toString()
                    : locales.toLanguageTags();
        } catch (Throwable ignored) {
            return Locale.getDefault().toString();
        }
    }

    public static void setBackButtonTrapEnabled(boolean enabled) {
        backButtonTrapEnabled = enabled;
    }

    public static String clipboardGetText() {
        Activity activity = hostActivity;
        if (activity == null) return "";
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null || !clipboard.hasPrimaryClip()) return "";
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "";
            CharSequence text = clip.getItemAt(0).getText();
            return text == null ? "" : text.toString();
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean clipboardHasText() {
        return !clipboardGetText().isEmpty();
    }

    public static void clipboardSetText(String text) {
        Activity activity = hostActivity;
        if (activity == null || text == null) return;
        runOnUiThread(() -> {
            try {
                ClipboardManager clipboard =
                        (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Kryon", text));
                }
            } catch (Throwable ignored) {
            }
        });
    }

    public static int createCustomCursor(
            int[] colors, int width, int height, int hotSpotX, int hotSpotY) {
        synchronized (CUSTOM_CURSORS) {
            int id = nextCursorId++;
            CUSTOM_CURSORS.put(id, colors == null ? null : colors.clone());
            return id;
        }
    }

    public static void destroyCustomCursor(int cursorID) {
        synchronized (CUSTOM_CURSORS) {
            CUSTOM_CURSORS.remove(cursorID);
        }
    }

    public static Surface getNativeSurface() {
        Surface surface = nativeSurface;
        return surface != null && surface.isValid() ? surface : null;
    }

    /** Host view used by SDL's optional pointer-capture helpers. */
    public static View getContentView() {
        Activity activity = hostActivity;
        return activity == null ? null : activity.findViewById(android.R.id.content);
    }

    public static void initTouch() {
        try {
            for (int id : InputDevice.getDeviceIds()) {
                InputDevice device = InputDevice.getDevice(id);
                if (device == null) continue;
                if ((device.getSources() & InputDevice.SOURCE_TOUCHSCREEN) == InputDevice.SOURCE_TOUCHSCREEN
                        || device.isVirtual()) {
                    try {
                        nativeAddTouch(device.getId(), device.getName());
                    } catch (Throwable ignored) {
                        // A device can disappear between enumeration and JNI delivery.
                    }
                }
            }
        } catch (Throwable ignored) {
            // InputDevice is optional on a few vendor ROMs.
        }
    }

    public static void minimizeWindow() {
        Activity activity = hostActivity;
        if (activity != null) {
            try {
                activity.moveTaskToBack(true);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean setActivityTitle(String title) {
        Activity activity = hostActivity;
        if (activity == null) return false;
        runOnUiThread(() -> activity.setTitle(title));
        return true;
    }

    public static boolean setCustomCursor(int cursorID) {
        synchronized (CUSTOM_CURSORS) {
            return CUSTOM_CURSORS.containsKey(cursorID);
        }
    }

    public static void setDesiredHDRHeadroom(float headroom) {
        // HDR is owned by the existing renderer/surface, not by this JNI shim.
    }

    public static void setOrientation(int width, int height, boolean resizable, String hint) {
        // Keep GameActivity's requested orientation and fixed-size surface unchanged.
    }

    public static boolean setRelativeMouseEnabled(boolean enabled) {
        relativeMouseEnabled = enabled;
        return enabled && supportsRelativeMouse();
    }

    public static boolean setSystemCursor(int cursorID) {
        return true;
    }

    public static void setWindowStyle(boolean fullscreen) {
        // GameActivity already owns immersive/full-screen window flags.
    }

    public static boolean shouldMinimizeOnFocusLoss() {
        return false;
    }

    public static boolean showTextInput(int inputType, int x, int y, int width, int height) {
        boolean shown = SdlHostBridge.showTextInput(inputType, x, y, width, height);
        textInputActive = shown;
        return shown;
    }

    public static boolean supportsRelativeMouse() {
        // Relative motion continues through Kryon's existing GLFW/input bridge.
        return false;
    }

    public static boolean isSDLTextInputActive() {
        return textInputActive;
    }

    /** Mirror the launcher's Compose text-field focus into SDL's text-input state. */
    public static void setTextInputActive(boolean active) {
        textInputActive = active;
    }

    /** Forward launcher/IME text to SDL's native text-input queue. */
    public static void onNativeTextInput(String text) {
        if (!SdlHostBridge.isEnabled() || text == null || text.isEmpty()) return;
        try {
            SDLInputConnection.nativeCommitText(text, 1);
        } catch (UnsatisfiedLinkError ignored) {
            // SDL may still be initializing, or this preview may not have loaded it.
        }
    }

    public static boolean isUsingSDLTextEdit() {
        return textInputActive;
    }

    public static void notifyTextInputHidden() {
        textInputActive = false;
    }

    private static void runOnUiThread(Runnable runnable) {
        Activity activity = hostActivity;
        if (activity == null) return;
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run();
        } else {
            new Handler(Looper.getMainLooper()).post(runnable);
        }
    }

    // ---- Native methods registered by libSDL3.so ----

    public static native String nativeGetVersion();
    public static native void nativeSetupJNI();
    public static native int nativeGetCompiledSubsystems();
    public static native boolean nativeIsHIDAPIEnabled();
    public static native void nativeInitMainThread();
    public static native void nativeCleanupMainThread();
    public static native int nativeRunMain(String library, String function, Object arguments);
    public static native void nativeLowMemory();
    public static native void onNativeLocaleChanged();
    public static native void onNativeDarkModeChanged(boolean enabled);
    public static native void nativeSendQuit();
    public static native void nativeQuit();
    public static native void nativePause();
    public static native void nativeResume();
    public static native void nativeFocusChanged(boolean hasFocus);
    public static native String nativeGetHint(String name);
    public static native boolean nativeGetHintBoolean(String name, boolean defaultValue);
    public static native void nativeSetenv(String name, String value);
    public static native void nativePermissionResult(int requestCode, boolean result);
    public static native boolean nativeAllowRecreateActivity();
    public static native int nativeCheckSDLThreadCounter();
    public static native void onNativeFileDialog(int requestCode, String[] fileList, int filter);
    public static native void onNativeDropFile(String filename);
    public static native void nativeSetScreenResolution(
            int surfaceWidth, int surfaceHeight, int deviceWidth, int deviceHeight,
            float density, float rate);
    public static native void nativeSetScreenHDRHeadroom(float headroom);
    public static native void onNativeResize();
    public static native void nativeSetNaturalOrientation(int orientation);
    public static native void onNativeRotationChanged(int rotation);
    public static native void onNativeInsetsChanged(int left, int right, int top, int bottom);
    public static native void nativeAddTouch(int touchId, String name);
    public static native void onNativeSurfaceCreated();
    public static native void onNativeSurfaceChanged();
    public static native void onNativeSurfaceDestroyed();
    public static native void onNativeScreenKeyboardShown();
    public static native void onNativeScreenKeyboardHidden();
    public static native void onNativeKeyDown(int keycode);
    public static native void onNativeKeyUp(int keycode);
    public static native boolean onNativeSoftReturnKey();
    public static native void onNativeKeyboardFocusLost();
    public static native void onNativeTouch(
            int touchDevId, int pointerFingerId, int action, float x, float y, float pressure);
    public static native void onNativePinchStart(float spanX, float spanY, float focusX, float focusY);
    public static native void onNativePinchUpdate(
            float scale, float spanX, float spanY, float focusX, float focusY);
    public static native void onNativePinchEnd();
    public static native void onNativeMouse(int button, int action, float x, float y, boolean relative);
    public static native void onNativePen(
            int penId, int deviceType, int button, int action, float x, float y, float pressure);
    public static native void onNativeClipboardChanged();
}
