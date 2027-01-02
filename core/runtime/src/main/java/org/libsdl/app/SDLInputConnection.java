package org.libsdl.app;

import androidx.annotation.Keep;

/**
 * Native text-input entry points used by SDL. Kryon's floating keyboard remains the Android
 * InputConnection owner; these methods are the SDL-side destination for committed text.
 */
@Keep
public final class SDLInputConnection {
    private SDLInputConnection() {
    }

    public static native void nativeCommitText(String text, int newCursorPosition);
    public static native void nativeGenerateScancodeForUnichar(char unichar);

    /** Forward IME text without exposing a second View/InputConnection to the game. */
    public static void commitText(String text) {
        if (text == null || text.isEmpty()) return;
        try {
            nativeCommitText(text, 1);
        } catch (UnsatisfiedLinkError ignored) {
            // SDL may not have been initialized yet (for example, the launcher's preview).
        }
    }
}
