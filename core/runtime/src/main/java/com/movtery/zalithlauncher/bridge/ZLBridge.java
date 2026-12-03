package com.movtery.zalithlauncher.bridge;

import android.content.Context;
import androidx.annotation.Keep;

/**
 * Host JNI bridge into libpojavexec.so and libexithook.so.
 * Adapted from Zalith Launcher 2 (GPL-3.0).
 */
@Keep
public final class ZLBridge {
    public static final int EVENT_TYPE_CHAR = 1000;
    public static final int EVENT_TYPE_CURSOR_POS = 1003;
    public static final int EVENT_TYPE_KEY = 1005;
    public static final int EVENT_TYPE_MOUSE_BUTTON = 1006;

    @Keep public static native void initializeGameExitHook();
    @Keep public static native void setupExitMethod(Context context);

    @Keep public static native void setLdLibraryPath(String ldLibraryPath);
    @Keep public static native boolean dlopen(String libPath);

    @Keep public static native void setupBridgeWindow(Object surface);
    @Keep public static native void releaseBridgeWindow();
    @Keep public static native void moveWindow(int xOffset, int yOffset);
    @Keep public static native int renderAWTScreenFrame(int[] outArray);

    @Keep public static native void sendInputData(int type, int i1, int i2, int i3, int i4);
    @Keep public static native void clipboardReceived(String data, String mimeTypeSub);

    @Keep public static native int chdir(String path);
    @Keep public static native long getJavaVMPointer();
    @Keep public static native String jObjectToString(Object object);

    static {
        NativeLibraryLoader.loadPojavLib();
    }
}
