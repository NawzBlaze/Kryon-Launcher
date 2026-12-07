package com.movtery.zalithlauncher.bridge;

import androidx.annotation.Keep;

/**
 * Host logger bridge expected by libpojavexec.so.
 * Adapted from Zalith Launcher 2 / PojavLauncher (GPL-3.0).
 */
@Keep
public final class LoggerBridge {
    @Keep public static native void start(String filePath);
    @Keep public static native void append(String log);
    @Keep public static native void setListener(EventLogListener listener);

    @Keep
    public interface EventLogListener {
        @Keep
        void onEventLogged(String text);
    }

    public static void appendTitle(String title) {
        append("==================== " + title + " ====================");
    }

    public static void appendInfo(String info) {
        append("▷ " + info);
    }

    static {
        try {
            NativeLibraryLoader.loadPojavLib();
        } catch (UnsatisfiedLinkError e) {
            // Callers (GameActivity) gate LoggerBridge.start behind a successful engine
            // load; stay load-tolerant so a stray early reference cannot crash the process
            // with an ExceptionInInitializerError when no engine pack is installed.
            android.util.Log.w("KryonBridge", "Native engine unavailable during LoggerBridge init: " + e.getMessage());
        }
    }
}
