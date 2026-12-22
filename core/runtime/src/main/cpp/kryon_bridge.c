/* cpu_set_t / CPU_SET / sched_setaffinity (big-core pin) need GNU extensions
 * on glibc and match how Zalith/Mojo ship their affinity code. */
#ifndef _GNU_SOURCE
#define _GNU_SOURCE
#endif

#include <EGL/egl.h>
#include <GLES2/gl2.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <pthread.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/sysinfo.h>
#include <unistd.h>

#define LOG_TAG "KryonBridge"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define INPUT_QUEUE_CAPACITY 256

typedef enum {
    KRYON_EVT_KEY = 1,
    KRYON_EVT_MOUSE_BUTTON = 2,
    KRYON_EVT_CURSOR_DELTA = 3
} KryonEventType;

typedef struct {
    int type;
    int code;
    int action;
    float dx;
    float dy;
} KryonInputEvent;

static pthread_mutex_t g_windowMutex = PTHREAD_MUTEX_INITIALIZER;
static ANativeWindow* g_gameWindow = NULL;
static int g_surfaceWidth = 0;
static int g_surfaceHeight = 0;

static EGLDisplay g_eglDisplay = EGL_NO_DISPLAY;
static EGLSurface g_eglSurface = EGL_NO_SURFACE;
static EGLContext g_eglContext = EGL_NO_CONTEXT;

static pthread_mutex_t g_inputMutex = PTHREAD_MUTEX_INITIALIZER;
static KryonInputEvent g_inputQueue[INPUT_QUEUE_CAPACITY];
static int g_inputHead = 0;
static int g_inputTail = 0;

static JavaVM* g_javaVm = NULL;
static jclass g_bridgeClass = NULL;
static jmethodID g_onNativeLogMethod = NULL;
static int g_pipeStarted = 0;
static int g_logPipe[2] = {-1, -1};

typedef int (*JliLaunchFn)(
    int argc, char** argv,
    int jargc, const char** jargv,
    int appclassc, const char** appclassv,
    const char* fullversion,
    const char* dotversion,
    const char* pname,
    const char* lname,
    jboolean javaargs,
    jboolean cpwildcard,
    jboolean javaw,
    jint ergo
);

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    (void)reserved;
    g_javaVm = vm;
    return JNI_VERSION_1_6;
}

static void enqueue_input_event(KryonInputEvent evt) {
    pthread_mutex_lock(&g_inputMutex);
    int nextTail = (g_inputTail + 1) % INPUT_QUEUE_CAPACITY;
    if (nextTail == g_inputHead) {
        g_inputHead = (g_inputHead + 1) % INPUT_QUEUE_CAPACITY; // Drop oldest if full
    }
    g_inputQueue[g_inputTail] = evt;
    g_inputTail = nextTail;
    pthread_mutex_unlock(&g_inputMutex);
}

static void* pipe_reader_thread(void* arg) {
    (void)arg;
    if (!g_javaVm || !g_bridgeClass || !g_onNativeLogMethod) return NULL;

    JNIEnv* env = NULL;
    if ((*g_javaVm)->AttachCurrentThread(g_javaVm, &env, NULL) != JNI_OK || !env) {
        return NULL;
    }

    char buf[1024];
    while (1) {
        ssize_t n = read(g_logPipe[0], buf, sizeof(buf) - 1);
        if (n <= 0) break;
        buf[n] = '\0';
        jstring msg = (*env)->NewStringUTF(env, buf);
        if (msg) {
            (*env)->CallStaticVoidMethod(env, g_bridgeClass, g_onNativeLogMethod, msg);
            (*env)->DeleteLocalRef(env, msg);
        }
    }

    (*g_javaVm)->DetachCurrentThread(g_javaVm);
    return NULL;
}

/* Exported C API for downstream LWJGL / GL4ES / MobileGlues shims */
ANativeWindow* kryon_get_native_window(void) {
    return g_gameWindow;
}

int kryon_get_surface_width(void) {
    return g_surfaceWidth;
}

int kryon_get_surface_height(void) {
    return g_surfaceHeight;
}

int kryon_poll_input_event(KryonInputEvent* outEvent) {
    if (!outEvent) return 0;
    pthread_mutex_lock(&g_inputMutex);
    if (g_inputHead == g_inputTail) {
        pthread_mutex_unlock(&g_inputMutex);
        return 0;
    }
    *outEvent = g_inputQueue[g_inputHead];
    g_inputHead = (g_inputHead + 1) % INPUT_QUEUE_CAPACITY;
    pthread_mutex_unlock(&g_inputMutex);
    return 1;
}

int kryon_egl_init(void) {
    pthread_mutex_lock(&g_windowMutex);
    if (g_gameWindow == NULL) {
        pthread_mutex_unlock(&g_windowMutex);
        return -1;
    }
    if (g_eglDisplay != EGL_NO_DISPLAY && g_eglContext != EGL_NO_CONTEXT && g_eglSurface != EGL_NO_SURFACE) {
        pthread_mutex_unlock(&g_windowMutex);
        return 0;
    }

    g_eglDisplay = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (g_eglDisplay == EGL_NO_DISPLAY || !eglInitialize(g_eglDisplay, NULL, NULL)) {
        pthread_mutex_unlock(&g_windowMutex);
        return -2;
    }

    const EGLint configAttribs[] = {
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
        EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
        EGL_RED_SIZE, 8,
        EGL_GREEN_SIZE, 8,
        EGL_BLUE_SIZE, 8,
        EGL_ALPHA_SIZE, 8,
        EGL_DEPTH_SIZE, 24,
        EGL_NONE
    };
    EGLConfig config = NULL;
    EGLint numConfigs = 0;
    if (!eglChooseConfig(g_eglDisplay, configAttribs, &config, 1, &numConfigs) || numConfigs < 1) {
        pthread_mutex_unlock(&g_windowMutex);
        return -3;
    }

    const EGLint contextAttribs[] = {
        EGL_CONTEXT_CLIENT_VERSION, 2,
        EGL_NONE
    };
    g_eglContext = eglCreateContext(g_eglDisplay, config, EGL_NO_CONTEXT, contextAttribs);
    g_eglSurface = eglCreateWindowSurface(g_eglDisplay, config, g_gameWindow, NULL);
    if (g_eglContext == EGL_NO_CONTEXT || g_eglSurface == EGL_NO_SURFACE) {
        pthread_mutex_unlock(&g_windowMutex);
        return -4;
    }

    if (!eglMakeCurrent(g_eglDisplay, g_eglSurface, g_eglSurface, g_eglContext)) {
        pthread_mutex_unlock(&g_windowMutex);
        return -5;
    }

    glClearColor(0.118f, 0.118f, 0.180f, 1.0f); // Catppuccin Mocha base
    glClear(GL_COLOR_BUFFER_BIT);
    eglSwapBuffers(g_eglDisplay, g_eglSurface);
    pthread_mutex_unlock(&g_windowMutex);
    return 0;
}

int kryon_egl_swap_buffers(void) {
    if (g_eglDisplay == EGL_NO_DISPLAY || g_eglSurface == EGL_NO_SURFACE) return 0;
    return eglSwapBuffers(g_eglDisplay, g_eglSurface) ? 1 : 0;
}

void kryon_egl_terminate(void) {
    pthread_mutex_lock(&g_windowMutex);
    if (g_eglDisplay != EGL_NO_DISPLAY) {
        eglMakeCurrent(g_eglDisplay, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (g_eglSurface != EGL_NO_SURFACE) {
            eglDestroySurface(g_eglDisplay, g_eglSurface);
            g_eglSurface = EGL_NO_SURFACE;
        }
        if (g_eglContext != EGL_NO_CONTEXT) {
            eglDestroyContext(g_eglDisplay, g_eglContext);
            g_eglContext = EGL_NO_CONTEXT;
        }
        eglTerminate(g_eglDisplay);
        g_eglDisplay = EGL_NO_DISPLAY;
    }
    pthread_mutex_unlock(&g_windowMutex);
}

JNIEXPORT jlong JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeGetTotalRamBytes(
    JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz;
    struct sysinfo info;
    return (sysinfo(&info) == 0) ? (jlong)info.totalram * (jlong)info.mem_unit : -1;
}

JNIEXPORT jlong JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeGetAvailableRamBytes(
    JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz;
    struct sysinfo info;
    return (sysinfo(&info) == 0) ? (jlong)(info.freeram + info.bufferram) * (jlong)info.mem_unit : -1;
}

JNIEXPORT jint JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeGetCpuCount(
    JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz;
    long cpus = sysconf(_SC_NPROCESSORS_CONF);
    return cpus > 0 ? (jint)cpus : 1;
}

JNIEXPORT jstring JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeGetBridgeVersion(
    JNIEnv* env, jobject thiz) {
    (void)thiz;
    return (*env)->NewStringUTF(env, "kryon-bridge-0.3.0-egl-input");
}

JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeSetEnv(
    JNIEnv* env, jobject thiz, jstring jKey, jstring jValue) {
    (void)thiz;
    const char* key = (*env)->GetStringUTFChars(env, jKey, NULL);
    const char* value = (*env)->GetStringUTFChars(env, jValue, NULL);
    if (key && value) setenv(key, value, 1);
    if (key) (*env)->ReleaseStringUTFChars(env, jKey, key);
    if (value) (*env)->ReleaseStringUTFChars(env, jValue, value);
}

JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeStartLogRedirect(
    JNIEnv* env, jobject thiz) {
    if (g_pipeStarted) return;
    jclass cls = (*env)->GetObjectClass(env, thiz);
    if (!cls) return;
    g_bridgeClass = (jclass)(*env)->NewGlobalRef(env, cls);
    g_onNativeLogMethod = (*env)->GetStaticMethodID(env, g_bridgeClass, "onNativeLog", "(Ljava/lang/String;)V");
    if (!g_onNativeLogMethod) return;

    if (pipe(g_logPipe) == 0) {
        dup2(g_logPipe[1], STDOUT_FILENO);
        dup2(g_logPipe[1], STDERR_FILENO);
        setvbuf(stdout, NULL, _IONBF, 0);
        setvbuf(stderr, NULL, _IONBF, 0);
        pthread_t tid;
        pthread_create(&tid, NULL, pipe_reader_thread, NULL);
        pthread_detach(tid);
        g_pipeStarted = 1;
        LOGI("Kryon stdout/stderr log pipe active");
    }
}

JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeSetGameSurface(
    JNIEnv* env, jobject thiz, jobject surface) {
    (void)thiz;
    kryon_egl_terminate();
    pthread_mutex_lock(&g_windowMutex);
    if (g_gameWindow != NULL) {
        ANativeWindow_release(g_gameWindow);
        g_gameWindow = NULL;
    }
    if (surface != NULL) {
        g_gameWindow = ANativeWindow_fromSurface(env, surface);
        if (g_gameWindow != NULL) {
            g_surfaceWidth = ANativeWindow_getWidth(g_gameWindow);
            g_surfaceHeight = ANativeWindow_getHeight(g_gameWindow);
            LOGI("Game surface attached (%dx%d)", g_surfaceWidth, g_surfaceHeight);
        }
    }
    pthread_mutex_unlock(&g_windowMutex);
}

JNIEXPORT jstring JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeProbeEglSurface(
    JNIEnv* env, jobject thiz) {
    (void)thiz;
    int rc = kryon_egl_init();
    if (rc != 0) {
        char errBuf[64];
        snprintf(errBuf, sizeof(errBuf), "EGL init error (%d)", rc);
        return (*env)->NewStringUTF(env, errBuf);
    }
    const char* renderer = (const char*)glGetString(GL_RENDERER);
    const char* version = (const char*)glGetString(GL_VERSION);
    char infoBuf[256];
    snprintf(
        infoBuf,
        sizeof(infoBuf),
        "EGL OK (%dx%d) | %s | %s",
        g_surfaceWidth,
        g_surfaceHeight,
        renderer ? renderer : "GLES",
        version ? version : "2.0"
    );
    // Release current context from UI thread so JVM/render thread can claim it
    eglMakeCurrent(g_eglDisplay, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    return (*env)->NewStringUTF(env, infoBuf);
}

JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeReleaseGameSurface(
    JNIEnv* env, jobject thiz) {
    (void)env; (void)thiz;
    kryon_egl_terminate();
    pthread_mutex_lock(&g_windowMutex);
    if (g_gameWindow != NULL) {
        ANativeWindow_release(g_gameWindow);
        g_gameWindow = NULL;
    }
    g_surfaceWidth = 0;
    g_surfaceHeight = 0;
    pthread_mutex_unlock(&g_windowMutex);
    LOGI("Game surface released");
}

JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeSendKeyEvent(
    JNIEnv* env, jobject thiz, jint keyCode, jint action) {
    (void)env; (void)thiz;
    KryonInputEvent evt = { KRYON_EVT_KEY, (int)keyCode, (int)action, 0.0f, 0.0f };
    enqueue_input_event(evt);
}

JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeSendMouseButton(
    JNIEnv* env, jobject thiz, jint button, jint action) {
    (void)env; (void)thiz;
    KryonInputEvent evt = { KRYON_EVT_MOUSE_BUTTON, (int)button, (int)action, 0.0f, 0.0f };
    enqueue_input_event(evt);
}

JNIEXPORT void JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeSendCursorDelta(
    JNIEnv* env, jobject thiz, jfloat dx, jfloat dy) {
    (void)env; (void)thiz;
    KryonInputEvent evt = { KRYON_EVT_CURSOR_DELTA, 0, 0, (float)dx, (float)dy };
    enqueue_input_event(evt);
}

static void preload_jre_libs(const char* jreRoot) {
    if (!jreRoot || !jreRoot[0]) return;
    const char* relPaths[] = {
        "lib/server/libjvm.so",
        "lib/aarch64/server/libjvm.so",
        "lib/arm/server/libjvm.so",
        "lib/amd64/server/libjvm.so",
        "lib/libverify.so",
        "lib/aarch64/libverify.so",
        "lib/libjava.so",
        "lib/aarch64/libjava.so",
        "lib/libnet.so",
        "lib/aarch64/libnet.so",
        "lib/libnio.so",
        "lib/aarch64/libnio.so",
        "lib/libawt.so",
        "lib/libawt_headless.so"
    };
    char fullPath[1024];
    for (size_t i = 0; i < sizeof(relPaths) / sizeof(relPaths[0]); ++i) {
        snprintf(fullPath, sizeof(fullPath), "%s/%s", jreRoot, relPaths[i]);
        if (access(fullPath, F_OK) == 0) {
            void* h = dlopen(fullPath, RTLD_LAZY | RTLD_GLOBAL);
            if (!h) {
                LOGE("Preload %s failed: %s", fullPath, dlerror());
            } else {
                LOGI("Preloaded %s", fullPath);
            }
        }
    }
}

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
 * KRYON_BIGCORE=0 opts out. A uniform SoC (no distinct big cluster) or an
 * unreadable cpufreq sysfs is a silent no-op — on a uniform SoC the mask
 * would equal the full set anyway, so there is nothing to gain.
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
        /* Strictly above 3/4 of the top frequency: a little cluster sitting at
         * exactly 75% (1.8 vs 2.4 GHz) stays out, and a uniform SoC ends up
         * picked == ncpu and is left unpinned below. */
        if (freqs[cpu] != 0 && freqs[cpu] * 4 > maxFreq * 3) {
            CPU_SET(cpu, &set);
            picked++;
        }
    }
    if (picked == 0 || picked == ncpu) {
        LOGI("bigcore: no distinct big cluster (%d/%d cpus at top class); no pin",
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

JNIEXPORT jint JNICALL
Java_com_kryon_launcher_core_runtime_NativeBridge_nativeLaunchJvm(
    JNIEnv* env,
    jobject thiz,
    jstring jWorkingDir,
    jstring jJreRoot,
    jstring jLibJliPath,
    jobjectArray jArgs) {
    (void)thiz;
    const char* workingDir = (*env)->GetStringUTFChars(env, jWorkingDir, NULL);
    const char* jreRoot = (*env)->GetStringUTFChars(env, jJreRoot, NULL);
    const char* libJliPath = (*env)->GetStringUTFChars(env, jLibJliPath, NULL);
    if (!libJliPath) return -10;

    if (workingDir && workingDir[0]) {
        chdir(workingDir);
    }
    preload_jre_libs(jreRoot);

    void* jliHandle = dlopen(libJliPath, RTLD_LAZY | RTLD_GLOBAL);
    if (!jliHandle) {
        LOGE("dlopen failed for %s: %s", libJliPath, dlerror());
        if (workingDir) (*env)->ReleaseStringUTFChars(env, jWorkingDir, workingDir);
        if (jreRoot) (*env)->ReleaseStringUTFChars(env, jJreRoot, jreRoot);
        (*env)->ReleaseStringUTFChars(env, jLibJliPath, libJliPath);
        return -11;
    }

    JliLaunchFn jliLaunch = (JliLaunchFn)dlsym(jliHandle, "JLI_Launch");
    if (!jliLaunch) {
        LOGE("dlsym(JLI_Launch) failed: %s", dlerror());
        dlclose(jliHandle);
        if (workingDir) (*env)->ReleaseStringUTFChars(env, jWorkingDir, workingDir);
        if (jreRoot) (*env)->ReleaseStringUTFChars(env, jJreRoot, jreRoot);
        (*env)->ReleaseStringUTFChars(env, jLibJliPath, libJliPath);
        return -12;
    }

    jsize count = (*env)->GetArrayLength(env, jArgs);
    char** argv = (char**)calloc((size_t)count + 1, sizeof(char*));
    if (!argv) {
        dlclose(jliHandle);
        if (workingDir) (*env)->ReleaseStringUTFChars(env, jWorkingDir, workingDir);
        if (jreRoot) (*env)->ReleaseStringUTFChars(env, jJreRoot, jreRoot);
        (*env)->ReleaseStringUTFChars(env, jLibJliPath, libJliPath);
        return -13;
    }

    for (jsize i = 0; i < count; ++i) {
        jstring jStr = (jstring)(*env)->GetObjectArrayElement(env, jArgs, i);
        const char* chars = (*env)->GetStringUTFChars(env, jStr, NULL);
        argv[i] = strdup(chars ? chars : "");
        if (chars) (*env)->ReleaseStringUTFChars(env, jStr, chars);
        (*env)->DeleteLocalRef(env, jStr);
    }

    LOGI("Invoking JLI_Launch with %d args", (int)count);
    int exitCode = jliLaunch(
        (int)count, argv,
        0, NULL,
        0, NULL,
        "1.0",
        "1.0",
        "java",
        "openjdk",
        JNI_FALSE,
        JNI_TRUE,
        JNI_FALSE,
        0
    );

    for (jsize i = 0; i < count; ++i) {
        free(argv[i]);
    }
    free(argv);
    if (workingDir) (*env)->ReleaseStringUTFChars(env, jWorkingDir, workingDir);
    if (jreRoot) (*env)->ReleaseStringUTFChars(env, jJreRoot, jreRoot);
    (*env)->ReleaseStringUTFChars(env, jLibJliPath, libJliPath);
    return (jint)exitCode;
}

/*
 * KRY-S10: legacy Pojav-ABI shadow exports removed.
 *
 * This file previously exported no-op JNI stubs named
 * Java_org_lwjgl_glfw_CallbackBridge_{nativeSendData, nativeSetInputReady,
 * nativeClipboard, nativeSetGrabbing, nativeSetCursorShape}. Four of those
 * names have no declaration in the bundled CallbackBridge.java at all, and
 * nativeSetGrabbing(boolean) duplicates a method whose real implementation
 * lives in the engine's libpojavexec.so. Because ART resolves JNI symbols by
 * searching every System.loadLibrary'd .so in load order, a same-named no-op
 * in libkryon_bridge.so could hijack the call and silently disable mouse
 * grabbing (perspective lock) depending on library load order.
 *
 * With the stubs gone, CallbackBridge native methods bind to the engine's
 * real implementation; if the engine pack is missing, the calls throw an
 * UnsatisfiedLinkError, which every call site in CallbackBridge.java already
 * catches. If Kryon ever fully replaces the Zalith input bridge, register its
 * implementations with RegisterNatives under Kryon-owned classes instead of
 * shadowing upstream JNI names.
 */
