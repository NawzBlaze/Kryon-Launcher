package com.movtery.zalithlauncher.bridge;

import androidx.annotation.Keep;
import java.io.File;

/**
 * Loads the extracted GPL-3.0 Android JVM/GL native engine shared libraries in topological order.
 * Required libraries are never silently skipped; any failure records a diagnostic reason.
 */
@Keep
public final class NativeLibraryLoader {
    private static volatile String sEngineDir = "";
    private static volatile boolean sLoaded = false;
    private static volatile String sLastError = null;
    private static final ThreadLocal<Boolean> sLoadingOnCurrentThread = new ThreadLocal<>();

    private static final String[] REQUIRED_IN_ORDER = {
        "libbytehook.so",
        "libdriver_helper.so",
        "libpojavexec.so",
        "libexithook.so",
        "libpojavexec_awt.so",
        // Do not preload SDL3/SDL2 from the Android Activity classloader.
        // Minecraft loads LWJGL from Fabric/Knot's game classloader; preloading
        // SDL3 here can make LWJGL fail with a native-library classloader conflict.
        // Keep both files in RendererPackManager's verified engine pack instead.
    };

    private NativeLibraryLoader() {
    }

    public static void configureEngineDir(String engineDir) {
        if (engineDir != null && !engineDir.equals(sEngineDir)) {
            sEngineDir = engineDir;
            sLoaded = false;
            sLastError = null;
        }
    }

    public static String getLastError() {
        return sLastError;
    }

    public static boolean isLoaded() {
        return sLoaded;
    }

    public static synchronized boolean ensureLoaded() {
        if (sLoaded) return true;
        if (Boolean.TRUE.equals(sLoadingOnCurrentThread.get())) {
            // Re-entered from CallbackBridge.<clinit>() while libpojavexec.so JNI_OnLoad is running.
            return true;
        }
        String dir = sEngineDir;
        if (dir == null || dir.isEmpty()) {
            sLastError = "Native engine directory is not configured.";
            return false;
        }
        File dirFile = new File(dir);
        if (!dirFile.isDirectory()) {
            sLastError = "Native engine directory does not exist: " + dir;
            return false;
        }

        sLoadingOnCurrentThread.set(Boolean.TRUE);
        try {
            // Load optional C++ runtime first if present (needed by shaderconv/some renderers)
            File cppShared = new File(dirFile, "libc++_shared.so");
            if (cppShared.isFile()) {
                try {
                    System.load(cppShared.getAbsolutePath());
                } catch (Throwable t) {
                    sLastError = "Failed to load libc++_shared.so: " + t.getMessage();
                    return false;
                }
            }

            for (String libName : REQUIRED_IN_ORDER) {
                File libFile = new File(dirFile, libName);
                if (!libFile.isFile() || libFile.length() == 0L) {
                    sLastError = "Missing required native engine library: " + libFile.getAbsolutePath();
                    return false;
                }
                try {
                    System.load(libFile.getAbsolutePath());
                } catch (Throwable t) {
                    sLastError = "Failed to load " + libName + ": " + t.getClass().getSimpleName() + ": " + t.getMessage();
                    return false;
                }
            }

            sLastError = null;
            sLoaded = true;
            return true;
        } finally {
            sLoadingOnCurrentThread.remove();
        }
    }

    public static void loadPojavLib() {
        if (!ensureLoaded()) {
            throw new UnsatisfiedLinkError(sLastError != null ? sLastError : "Failed to load libpojavexec.so");
        }
    }

    public static void loadExitHookLib() {
        if (!ensureLoaded()) {
            throw new UnsatisfiedLinkError(sLastError != null ? sLastError : "Failed to load libexithook.so");
        }
    }

    public static void loadPojavAWTLib() {
        if (!ensureLoaded()) {
            throw new UnsatisfiedLinkError(sLastError != null ? sLastError : "Failed to load libpojavexec_awt.so");
        }
    }
}
