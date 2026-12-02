package com.movtery.zalithlauncher.bridge;

import androidx.annotation.Keep;

/**
 * Host callbacks invoked by libpojavexec.so / exithook.
 * Adapted from Zalith Launcher 2 (GPL-3.0).
 */
@Keep
public final class ZLNativeInvoker {
    public interface ExitListener {
        void onJvmExit(int exitCode, boolean isSignal);
    }

    public interface ClipboardBridgeHandler {
        String getClipboardText();
        void setClipboardText(String text);
    }

    public static volatile ExitListener sExitListener = null;
    public static volatile ClipboardBridgeHandler sClipboardHandler = null;

    private ZLNativeInvoker() {
    }

    @Keep
    public static void openLink(String link) {
        // Handled cleanly on UI side when needed
    }

    @Keep
    public static void querySystemClipboard() {
        ClipboardBridgeHandler handler = sClipboardHandler;
        String text = handler != null ? handler.getClipboardText() : null;
        try {
            ZLBridge.clipboardReceived(text, text != null ? "plain" : null);
        } catch (Throwable ignored) {
        }
    }

    @Keep
    public static void putClipboardData(String data, String mimeType) {
        ClipboardBridgeHandler handler = sClipboardHandler;
        if (handler != null && data != null) {
            handler.setClipboardText(data);
        }
    }

    @Keep
    public static void jvmExit(int exitCode, boolean isSignal) {
        ExitListener listener = sExitListener;
        if (listener != null) {
            listener.onJvmExit(exitCode, isSignal);
        }
    }
}
