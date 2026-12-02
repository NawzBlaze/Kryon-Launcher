package com.movtery.zalithlauncher.bridge;

import androidx.annotation.Keep;
import java.io.File;

/**
 * Loads the extracted GPL-3.0 Android JVM/GL native engine shared libraries in topological order.
 * Adapted from Zalith Launcher 2 / PojavLauncher (GPL-3.0).
 */
@Keep
public final class NativeLibraryLoader {
    private static volatile String sEngineDir = "";
    private static volatile boolean sLoaded = false;

    private NativeLibraryLoader() {
    }

    public static void configureEngineDir(String engineDir) {
        if (engineDir != null) {
            sEngineDir = engineDir;
        }
    }

    public static synchronized boolean ensureLoaded() {
        if (sLoaded) return true;
        String dir = sEngineDir;
        if (dir == null || dir.isEmpty()) {
            return false;
        }
        try {
            loadOptional(dir, "libbytehook.so");
            loadOptional(dir, "libdriver_helper.so");
            File pojav = new File(dir, "libpojavexec.so");
            if (!pojav.exists()) {
                return false;
            }
            System.load(pojav.getAbsolutePath());
            loadOptional(dir, "libexithook.so");
            loadOptional(dir, "libpojavexec_awt.so");
            sLoaded = true;
            return true;
        } catch (Throwable t) {
            t.printStackTrace();
            return false;
        }
    }

    private static void loadOptional(String dir, String fileName) {
        File file = new File(dir, fileName);
        if (file.exists()) {
            try {
                System.load(file.getAbsolutePath());
            } catch (Throwable ignored) {
            }
        }
    }

    public static void loadPojavLib() {
        ensureLoaded();
    }

    public static void loadExitHookLib() {
        ensureLoaded();
    }

    public static void loadPojavAWTLib() {
        ensureLoaded();
    }
}
