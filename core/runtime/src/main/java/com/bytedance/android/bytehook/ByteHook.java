package com.bytedance.android.bytehook;

import androidx.annotation.Keep;

/**
 * Minimal JNI host class required by ByteHook's libbytehook.so JNI_OnLoad.
 * ByteHook registers these native methods via RegisterNatives when libbytehook.so loads.
 */
@Keep
public final class ByteHook {
    private ByteHook() {
    }

    @Keep
    private static native String nativeGetVersion();

    @Keep
    private static native int nativeInit(int mode, boolean debug);

    @Keep
    private static native int nativeAddIgnore(String libName);

    @Keep
    private static native int nativeGetMode();

    @Keep
    private static native boolean nativeGetDebug();

    @Keep
    private static native void nativeSetDebug(boolean debug);

    @Keep
    private static native boolean nativeGetRecordable();

    @Keep
    private static native void nativeSetRecordable(boolean recordable);

    @Keep
    private static native String nativeGetRecords(int itemFlags);

    @Keep
    private static native String nativeGetArch();
}
