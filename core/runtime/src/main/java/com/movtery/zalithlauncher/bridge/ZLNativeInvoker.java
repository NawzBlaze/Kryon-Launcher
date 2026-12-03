package com.movtery.zalithlauncher.bridge;

import android.os.Handler;
import android.os.Looper;
import androidx.annotation.Keep;

/**
 * Host callbacks invoked by libpojavexec.so / libexithook.so.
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

    public interface LinkOpenHandler {
        void onOpenLink(String link);
    }

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static volatile ExitListener sExitListener = null;
    public static volatile ClipboardBridgeHandler sClipboardHandler = null;
    public static volatile LinkOpenHandler sLinkHandler = null;

    private ZLNativeInvoker() {
    }

    @Keep
    public static void openLink(String link) {
        LinkOpenHandler handler = sLinkHandler;
        if (handler != null && link != null && !link.isEmpty()) {
            MAIN_HANDLER.post(() -> handler.onOpenLink(link));
        }
    }

    @Keep
    public static void querySystemClipboard() {
        MAIN_HANDLER.post(() -> {
            ClipboardBridgeHandler handler = sClipboardHandler;
            String text = handler != null ? handler.getClipboardText() : null;
            try {
                ZLBridge.clipboardReceived(text, text != null ? "plain" : null);
            } catch (Throwable ignored) {
            }
        });
    }

    @Keep
    public static void putClipboardData(String data, String mimeType) {
        ClipboardBridgeHandler handler = sClipboardHandler;
        if (handler != null && data != null) {
            MAIN_HANDLER.post(() -> handler.setClipboardText(data));
        }
    }

    @Keep
    public static void jvmExit(int exitCode, boolean isSignal) {
        android.util.Log.e("KryonGame", "ZLNativeInvoker.jvmExit(code=" + exitCode + ", isSignal=" + isSignal + ")");
        ExitListener listener = sExitListener;
        if (listener != null) {
            listener.onJvmExit(exitCode, isSignal);
        }
    }
}
