package com.movtery.zalithlauncher.game.input;

import androidx.annotation.Keep;
import dalvik.annotation.optimization.CriticalNative;

/**
 * Capability probe invoked by libpojavexec.so during JNI_OnLoad to verify
 * ART @CriticalNative calling convention support before registering CallbackBridge natives.
 */
@Keep
public class CriticalNativeTest {
    @Keep
    @CriticalNative
    public static native void testCriticalNative(int arg0, int arg1);

    @Keep
    public static void invokeTest() {
        testCriticalNative(0, 0);
    }
}
