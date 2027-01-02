package org.libsdl.app;

import android.app.Activity;

import androidx.annotation.Keep;

/**
 * Host-owned subset of SDL's Java lifecycle.
 *
 * <p>This preserves the pinned engine's subsystem mask and setup order. It is not an Activity
 * or a second window implementation: Kryon supplies the existing Surface and input UI.</p>
 */
@Keep
public final class SDL {
    public static final int SDL_INIT_AUDIO = 0x00000010;
    public static final int SDL_INIT_VIDEO = 0x00000020;
    public static final int SDL_INIT_JOYSTICK = 0x00000200;
    public static final int SDL_INIT_HAPTIC = 0x00001000;
    public static final int SDL_INIT_GAMEPAD = 0x00002000;
    public static final int SDL_INIT_SENSOR = 0x00008000;
    public static final int SDL_INIT_CAMERA = 0x00010000;
    public static final int SDL_INIT_EVERYTHING = SDL_INIT_AUDIO | SDL_INIT_VIDEO
            | SDL_INIT_JOYSTICK | SDL_INIT_HAPTIC | SDL_INIT_GAMEPAD
            | SDL_INIT_SENSOR | SDL_INIT_CAMERA;
    private static final int SDL_INIT_CONTROLLER =
            SDL_INIT_JOYSTICK | SDL_INIT_HAPTIC | SDL_INIT_GAMEPAD;

    private static int initializedSubsystems = SDL_INIT_EVERYTHING;
    private static int compiledSubsystems = SDL_INIT_EVERYTHING;
    private static Activity context;

    private SDL() {
    }

    public static void setupJNI() {
        setupJNI(SDL_INIT_EVERYTHING);
    }

    public static void setupJNI(int subsystems) {
        SDLActivity.nativeSetupJNI();
        compiledSubsystems = SDLActivity.nativeGetCompiledSubsystems();
        initializedSubsystems = subsystems & compiledSubsystems;
        if (isSubsystemCompiled(SDL_INIT_AUDIO)) {
            SDLAudioManager.nativeSetupJNI();
        }
        if (isSubsystemCompiled(SDL_INIT_CONTROLLER)) {
            SDLControllerManager.nativeSetupJNI();
        }
    }

    public static void initialize() {
        initialize(initializedSubsystems);
    }

    public static void initialize(int subsystems) {
        setContext(null);
        SDLActivity.initialize();
        if (isSubsystemCompiled(SDL_INIT_AUDIO)) {
            SDLAudioManager.initialize();
        }
        if (isSubsystemCompiled(SDL_INIT_CONTROLLER)) {
            SDLControllerManager.initialize();
        }
    }

    static boolean isSubsystemInitialized(int subsystem) {
        return (initializedSubsystems & subsystem) != 0;
    }

    static boolean isSubsystemCompiled(int subsystem) {
        return (compiledSubsystems & subsystem) != 0;
    }

    static boolean isControllerManagerReady() {
        return isSubsystemInitialized(SDL_INIT_CONTROLLER);
    }

    public static synchronized void setContext(Activity value) {
        context = value;
        if (isSubsystemCompiled(SDL_INIT_AUDIO)) {
            SDLAudioManager.setContext(value);
        }
    }

    public static synchronized Activity getContext() {
        return context;
    }
}
