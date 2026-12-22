package com.kryon.launcher.core.runtime

import android.view.Surface
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

object NativeBridge {

    private var loaded: Boolean = false
    private val _logLines = MutableSharedFlow<String>(extraBufferCapacity = 128)
    val logLines: SharedFlow<String> = _logLines.asSharedFlow()

    init {
        loaded = runCatching {
            System.loadLibrary("kryon_bridge")
            true
        }.getOrDefault(false)
    }

    fun isAvailable(): Boolean = loaded

    fun bridgeVersion(): String = if (loaded) nativeGetBridgeVersion() else "jvm-fallback"

    fun totalRamBytes(): Long = if (loaded) nativeGetTotalRamBytes() else -1L

    fun availableRamBytes(): Long = if (loaded) nativeGetAvailableRamBytes() else -1L

    fun cpuCount(): Int = if (loaded) nativeGetCpuCount() else Runtime.getRuntime().availableProcessors()

    fun setEnvironment(env: Map<String, String>) {
        if (!loaded) return
        env.forEach { (k, v) -> nativeSetEnv(k, v) }
    }

    fun startLogRedirect() {
        if (loaded) nativeStartLogRedirect()
    }

    fun attachSurface(surface: Surface) {
        if (loaded) nativeSetGameSurface(surface)
    }

    fun probeEglSurface(): String = if (loaded) nativeProbeEglSurface() else "native bridge not loaded"

    fun releaseSurface() {
        if (loaded) nativeReleaseGameSurface()
    }

    fun sendKeyEvent(glfwKeyCode: Int, isPressed: Boolean) {
        if (loaded) nativeSendKeyEvent(glfwKeyCode, if (isPressed) 1 else 0)
    }

    fun sendMouseButton(glfwButton: Int, isPressed: Boolean) {
        if (loaded) nativeSendMouseButton(glfwButton, if (isPressed) 1 else 0)
    }

    fun sendCursorDelta(dx: Float, dy: Float) {
        if (loaded) nativeSendCursorDelta(dx, dy)
    }

    fun launchJvm(workingDir: String, jreRoot: String, libJliPath: String, args: List<String>): Int {
        if (!loaded) return -1
        return nativeLaunchJvm(workingDir, jreRoot, libJliPath, args.toTypedArray())
    }

    /**
     * v0.7.23 peak-perf: pin the calling thread to the SoC's big cluster.
     * Call this on KryonJvmThread immediately before VMLauncher.launchJVM —
     * that thread becomes Minecraft's main thread and every game thread it
     * spawns inherits the mask. Kill-switch: KRYON_BIGCORE=0 in the launch
     * env (read natively); a uniform SoC is a silent no-op.
     */
    fun pinCurrentThreadToBigCluster() {
        if (loaded) nativePinCurrentThreadToBigCluster()
    }

    @JvmStatic
    @Suppress("unused")
    fun onNativeLog(chunk: String) {
        chunk.lineSequence()
            .filter { it.isNotBlank() }
            .forEach { _logLines.tryEmit(it) }
    }

    private external fun nativeGetTotalRamBytes(): Long
    private external fun nativeGetAvailableRamBytes(): Long
    private external fun nativeGetCpuCount(): Int
    private external fun nativeGetBridgeVersion(): String
    private external fun nativeSetEnv(key: String, value: String)
    private external fun nativeStartLogRedirect()
    private external fun nativeSetGameSurface(surface: Surface)
    private external fun nativeProbeEglSurface(): String
    private external fun nativeReleaseGameSurface()
    private external fun nativeSendKeyEvent(keyCode: Int, action: Int)
    private external fun nativeSendMouseButton(button: Int, action: Int)
    private external fun nativeSendCursorDelta(dx: Float, dy: Float)
    private external fun nativeLaunchJvm(workingDir: String, jreRoot: String, libJliPath: String, args: Array<String>): Int
    private external fun nativePinCurrentThreadToBigCluster()
}
