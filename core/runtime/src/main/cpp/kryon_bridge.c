/*
 * libkryon_bridge — the only native code Kryon itself ships.
 *
 * WHAT THIS FILE IS: `pinCurrentThreadToBigCluster` sets the CPU affinity of the thread that
 * is about to become Minecraft's main render/tick thread. `nativeSdlSetMainReady` is called
 * only by the ART SDL hand-off after SDL has been loaded there; it does not preload SDL during
 * the ordinary JVM launch. SDL's Java/native setup remains owned by that ART callback.
 *
 * WHY `SDL_SetMainReady` IS HERE (field, 2026-12-29): Minecraft 26.x draws through LWJGL
 * 3.4.1's SDL3 binding. SDL refuses to initialise from a program that did not enter through
 * `SDL_main` — it prints "Application didn't initialize properly, did you include
 * SDL_main.h in the file containing your main() function?" and `SDL_Init` fails, so the game
 * dies in `RenderSystem.initBackendSystem` before its first frame. A launcher starts
 * Minecraft through `JLI_Launch`, never through `SDL_main`, so the embedding host is the one
 * that has to declare SDL ready. That is the documented call for exactly this case.
 *
 * WHAT THIS FILE USED TO BE, AND WHY THAT WAS DEAD (audit A18, 2026-12): this file
 * also carried a second JVM launcher (`nativeLaunchJvm` + `preload_jre_libs`, a
 * hand-rolled `JLI_Launch` caller), an EGL/GLES surface prober (`kryon_egl_init`,
 * `kryon_egl_swap_buffers`, `kryon_egl_terminate`, `nativeSetGameSurface`,
 * `nativeProbeEglSurface`, `nativeReleaseGameSurface`), RAM/CPU/bridge-version
 * getters, an env setter, and a stdout/stderr pipe that forwarded native log lines
 * into Kotlin through `JNI_OnLoad` + a cached `jmethodID`.
 *
 * None of it had a single caller. The real renderer is the engine pack's
 * `libpojavexec.so` (SDL/GLFW + EGL owned upstream); the real JVM launch goes
 * through `ZLNativeInvoker`/`VMLauncher`; RAM and CPU counts come from
 * `AdaptivePerformanceEngine` and `Runtime`; and the log redirect was never
 * started, so the `logLines` flow it fed had no producer. Kryon was shipping a
 * second, unreachable implementation of four subsystems inside an .so that loads
 * on every launch — and a stray `JLI_Launch` path that a future change could wire
 * up by mistake and silently get a different JVM environment from the real one.
 *
 * Removed deliberately, not blindly: every symbol was grepped to zero call sites
 * (Kotlin, Java, and the other native sources) before deletion, and the file was
 * syntax-checked with gcc after. If a native surface ever is needed, the engine
 * pack is the right side of the boundary, not this library. The full old file is
 * in git history at the commit preceding 1.3.4.
 */

/* cpu_set_t / CPU_SET / sched_setaffinity (big-core pin) need GNU extensions
 * on glibc and match how Zalith/Mojo ship their affinity code. */
#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif

#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#define LOG_TAG "KryonBridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

/*
 * v0.7.23 peak-performance scheduling hook.
 *
 * Called on KryonJvmThread immediately before VMLauncher.launchJVM: that
 * thread blocks inside JLI_Launch and BECOMES Minecraft's main render/tick
 * thread, and every thread the game spawns afterwards (GC, JIT, chunk
 * builders) inherits this mask. Pin it to the SoC's big cluster so the
 * frame-critical thread can never land on a little core — Zalith ships no
 * affinity at all (their bigcoreaffinity.c is never called) and Mojo
 * exposes the same trick only as an opt-in pref.
 *
 * KRYON_BIGCORE=0 opts out. A uniform SoC (no distinct big cluster), a
 * performance cluster of fewer than three cores, or an unreadable cpufreq
 * sysfs is a silent no-op — on a uniform SoC the mask would equal the full
 * set anyway, so there is nothing to gain.
 */
JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativePinCurrentThreadToBigCluster(
    JNIEnv* env, jobject thiz) {
    (void)env;
    (void)thiz;
    const char* flag = getenv("KRYON_BIGCORE");
    if (flag != NULL && strcmp(flag, "0") == 0) {
        LOGI("bigcore: disabled via KRYON_BIGCORE=%s", flag);
        return;
    }

    unsigned long freqs[64];
    int ncpu = 0;
    unsigned long maxFreq = 0;
    char path[128];
    for (int cpu = 0; cpu < 64; ++cpu) {
        freqs[cpu] = 0;
        snprintf(path, sizeof(path),
                 "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", cpu);
        int fd = open(path, O_RDONLY);
        if (fd < 0) break; /* cpu ids are contiguous on Android */
        char buf[32];
        ssize_t rd = read(fd, buf, sizeof(buf) - 1);
        close(fd);
        if (rd <= 0) continue;
        buf[rd] = '\0';
        unsigned long f = strtoul(buf, NULL, 10);
        if (f == 0) continue;
        freqs[cpu] = f;
        ncpu = cpu + 1;
        if (f > maxFreq) maxFreq = f;
    }
    if (maxFreq == 0 || ncpu == 0) {
        LOGI("bigcore: cpufreq sysfs unavailable; no pin");
        return;
    }

    cpu_set_t set;
    CPU_ZERO(&set);
    int picked = 0;
    for (int cpu = 0; cpu < ncpu; ++cpu) {
        /* Strictly above 2/3 of the top frequency. The mask is inherited by
         * every JVM/game thread spawned after the pin (GC, JIT compilers,
         * chunk builders), so it must never be a narrow 1-2 core cage: on
         * the common 2-big + 6-little entry chips the old >3/4 rule either
         * pinned everything to the two big cores (all workers queueing on
         * the render cores) or nothing at all. At >2/3 a mid cluster counts
         * as performance silicon, a genuinely weak little cluster (<=2/3,
         * the classic 4+4 at 1.8 vs 2.8 GHz) stays out, and the common
         * entry layouts end up picked == ncpu — left unpinned below for the
         * scheduler/ADPF to place. */
        if (freqs[cpu] != 0 && freqs[cpu] * 3 > maxFreq * 2) {
            CPU_SET(cpu, &set);
            picked++;
        }
    }
    if (picked < 3 || picked == ncpu) {
        LOGI("bigcore: no usable big cluster (%d/%d cpus at top class); no pin",
             picked, ncpu);
        return;
    }
    if (sched_setaffinity(0, sizeof(set), &set) != 0) {
        LOGI("bigcore: sched_setaffinity failed: %s", strerror(errno));
    } else {
        LOGI("bigcore: pinned launch thread to %d/%d big-cluster cpus (max %lu kHz)",
             picked, ncpu, maxFreq);
    }
}

/*
 * Declare SDL ready in the library Minecraft 26.x will load.
 *
 * `SDL_SetMainReady()` is the documented way to embed SDL in a host that does not provide
 * SDL's `main` (a launcher starting the game through JLI_Launch). Without it SDL_Init fails
 * with "Application didn't initialize properly" and the game dies before its first frame.
 *
 * The library is opened RTLD_GLOBAL so LWJGL's later dlopen of the same path returns this
 * handle and finds the flag already set. A missing file, a missing symbol or a non-SDL
 * library is a logged false, never a crash: GLFW-based versions never call this.
 */
JNIEXPORT jboolean JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeSdlSetMainReady(
    JNIEnv* env, jobject thiz, jstring library_path) {
    (void)thiz;
    if (library_path == NULL) return JNI_FALSE;
    const char* path = (*env)->GetStringUTFChars(env, library_path, NULL);
    if (path == NULL) return JNI_FALSE;

    void* handle = dlopen(path, RTLD_NOW | RTLD_GLOBAL);
    if (handle == NULL) {
        LOGI("sdl: cannot open %s (%s)", path, dlerror());
        (*env)->ReleaseStringUTFChars(env, library_path, path);
        return JNI_FALSE;
    }
    void (*set_main_ready)(void) = (void (*)(void))dlsym(handle, "SDL_SetMainReady");
    if (set_main_ready == NULL) {
        LOGI("sdl: %s has no SDL_SetMainReady", path);
        (*env)->ReleaseStringUTFChars(env, library_path, path);
        return JNI_FALSE;
    }
    set_main_ready();
    LOGI("sdl: SDL_SetMainReady called for %s", path);
    (*env)->ReleaseStringUTFChars(env, library_path, path);
    return JNI_TRUE;
}
