package com.kryon.launcher.core.runtime

/**
 * The launcher's one piece of native code: `libkryon_bridge.so` (see
 * `src/main/cpp/kryon_bridge.c`). It pins the thread that becomes Minecraft's main thread
 * and exposes the explicit SDL main-ready hand-off used by the ART-side SDL bridge.
 *
 * The rest of this object is intentionally small. Until 1.3.4 it also declared external
 * functions for a second JVM launcher, an EGL surface prober, RAM/CPU/bridge-version
 * getters, an env setter and a native log redirect — none of which had a caller, while the
 * C side implemented all of them (audit A18). Everything else the app needs comes from
 * elsewhere and is checked there instead:
 *
 * | Need | Real implementation |
 * |---|---|
 * | launch the JVM | `GameActivity` → `ZLNativeInvoker` → `VMLauncher` (engine pack) |
 * | renderer / EGL / surface | the engine pack's own native library |
 * | RAM, CPU count, big-core policy | `core:performance` (`AdaptivePerformanceEngine`, `Runtime`) |
 * | native log lines | the engine's log pipe, already wired through `CallbackBridge` |
 *
 * Deleting the rest is not cosmetic: every extra `external fun` is a symbol the JVM will
 * happily resolve to nothing until the one day it is called, and a second unreachable
 * `JLI_Launch` path is a trap for the next change.
 */
object NativeBridge {

    /** False when the .so is missing for this ABI; callers must then skip the pin. */
    private val loaded: Boolean = runCatching {
        System.loadLibrary("kryon_bridge")
        true
    }.getOrDefault(false)

    fun isAvailable(): Boolean = loaded

    /**
     * Pin the calling thread to the SoC's big cluster.
     *
     * Call on `KryonJvmThread` immediately before the JVM launch: that thread becomes
     * Minecraft's main thread and the game's later threads inherit the mask. `KRYON_BIGCORE=0`
     * in the launch env opts out; a uniform SoC — or one whose performance cluster is
     * fewer than three cores — is a silent no-op, because a 1-2 core cage would starve
     * the very GC/JIT/chunk workers this thread spawns.
     */
    fun pinCurrentThreadToBigCluster() {
        if (loaded) nativePinCurrentThreadToBigCluster()
    }

    /**
     * Declare SDL ready in the SDL3 library at [libraryPath] before Minecraft's window layer
     * initialises it.
     *
     * Minecraft 26.x draws through LWJGL 3.4.1's SDL3 binding, and SDL refuses to initialise
     * from a host that did not enter through `SDL_main` — the game then dies in
     * `RenderSystem.initBackendSystem` with "Unable to initialize SDL: Application didn't
     * initialize properly". `SDL_SetMainReady()` is the documented call for an embedding host
     * such as a launcher. Returns false (never throws) when the file or the symbol is missing,
     * which is the normal case for the GLFW-based versions.
     */
    fun sdlSetMainReady(libraryPath: String): Boolean =
        if (loaded && libraryPath.isNotBlank()) {
            runCatching { nativeSdlSetMainReady(libraryPath) }.getOrDefault(false)
        } else {
            false
        }

    private external fun nativePinCurrentThreadToBigCluster()
    private external fun nativeSdlSetMainReady(libraryPath: String): Boolean
}
