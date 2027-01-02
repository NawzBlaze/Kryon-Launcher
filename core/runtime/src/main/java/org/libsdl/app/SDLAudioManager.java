package org.libsdl.app;

import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Process;

import androidx.annotation.Keep;

/** Audio hot-plug callbacks required by the engine's SDL audio backend. */
@Keep
public final class SDLAudioManager {
    private static Context context;
    private static AudioDeviceCallback audioDeviceCallback;
    private static AudioManager callbackManager;

    private SDLAudioManager() {
    }

    /** Create the hot-plug callback before SDL starts using the audio backend. */
    public static synchronized void initialize() {
        audioDeviceCallback = null;
        if (Build.VERSION.SDK_INT >= 24) {
            audioDeviceCallback = new AudioDeviceCallback() {
                @Override
                public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                    for (AudioDeviceInfo device : addedDevices) {
                        try {
                            nativeAddAudioDevice(device.isSink(), device.getProductName().toString(), device.getId());
                        } catch (Throwable ignored) {
                        }
                    }
                }

                @Override
                public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                    for (AudioDeviceInfo device : removedDevices) {
                        try {
                            nativeRemoveAudioDevice(device.isSink(), device.getId());
                        } catch (Throwable ignored) {
                        }
                    }
                }
            };
        }
    }

    public static synchronized void setContext(Context value) {
        context = value;
    }

    public static native void nativeSetupJNI();
    public static native void nativeAddAudioDevice(boolean sink, String name, int deviceId);
    public static native void nativeRemoveAudioDevice(boolean sink, int deviceId);

    public static synchronized void registerAudioDeviceCallback() {
        if (Build.VERSION.SDK_INT < 24 || context == null || callbackManager != null) return;
        if (audioDeviceCallback == null) initialize();
        try {
            AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (manager == null || audioDeviceCallback == null) return;
            for (AudioDeviceInfo device : manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                if (device.getType() == AudioDeviceInfo.TYPE_TELEPHONY) continue;
                try {
                    nativeAddAudioDevice(device.isSink(), device.getProductName().toString(), device.getId());
                } catch (Throwable ignored) {
                }
            }
            for (AudioDeviceInfo device : manager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                try {
                    nativeAddAudioDevice(device.isSink(), device.getProductName().toString(), device.getId());
                } catch (Throwable ignored) {
                }
            }
            manager.registerAudioDeviceCallback(audioDeviceCallback, null);
            callbackManager = manager;
        } catch (Throwable ignored) {
            // Audio hot-plug is optional; the default output can still be opened by SDL.
        }
    }

    public static synchronized void unregisterAudioDeviceCallback() {
        if (callbackManager != null && audioDeviceCallback != null) {
            try {
                callbackManager.unregisterAudioDeviceCallback(audioDeviceCallback);
            } catch (Throwable ignored) {
            }
        }
        callbackManager = null;
    }

    public static void audioSetThreadPriority(boolean recording, int deviceId) {
        try {
            Thread.currentThread().setName("SDLAudio" + (recording ? "C" : "P") + deviceId);
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        } catch (Throwable ignored) {
        }
    }
}
