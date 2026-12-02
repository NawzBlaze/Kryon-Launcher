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
        NativeLibraryLoader.loadPojavLib();
    }
}
