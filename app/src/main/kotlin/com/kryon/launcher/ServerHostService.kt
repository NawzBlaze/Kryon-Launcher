package com.kryon.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.system.Os
import com.kryon.launcher.core.runtime.AbiUtils
import com.kryon.launcher.core.runtime.JavaLaunchDiagnostics
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.movtery.zalithlauncher.bridge.LoggerBridge
import com.movtery.zalithlauncher.bridge.NativeLibraryLoader
import com.movtery.zalithlauncher.bridge.ZLBridge
import com.oracle.dalvik.VMLauncher
import java.io.File
import java.nio.file.Files

/**
 * Dedicated Minecraft server host (SERVER_ARCHITECTURE §2, v2).
 *
 * Why this exists: Android10+ (W^X policy on API33/targetSdk35) refuses to
 * `exec()` binaries inside app-private storage, so the old
 * `ProcessBuilder(jre/bin/java)` path died with `error=13`. The server JVM is
 * therefore launched **in-process** through JLI inside this dedicated
 * `:server` Android process:
 *
 *  - the game keeps running in `:game` — the whole point of "play while hosting"
 *  - this process hosts exactly one thing: the server JVM, started on a worker
 *    thread that blocks inside [VMLauncher.launchJVM] until the JVM exits
 *  - lifecycle crosses back to the launcher over two files in the device-
 *    private server dir: `server.log` (LoggerBridge stdout/stderr, tailed by
 *    the launcher for UI lines and the "Done (" readiness check) and
 *    `.kryon_status` (`starting` → `exited:<code>` / `failed:<msg>`)
 *  - the control channel (stop / save-all flush) is loopback RCON — see
 *    [com.kryon.launcher.core.runtime.MinecraftRcon]
 *
 * A native abort inside the JVM kills only this process; the launcher notices
 * the missing `:server` entry and settles the session like any other exit.
 */
class ServerHostService : Service() {

    private var bootThread: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // FGS must be promoted within the startForegroundService window.
                promoteForeground()
                if (bootThread?.isAlive != true) {
                    startBoot(intent)
                }
            }
            ACTION_KILL -> {
                // Last-resort hard stop after the graceful RCON path timed out.
                // The JVM lives in this process, so one kill ends the session.
                runCatching { Process.killProcess(Process.myPid()) }
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteForeground() {
        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Minecraft server",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply { setShowBadge(false) }
                )
            }
            val pending = android.app.PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val notification = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Kryon Minecraft server")
                .setContentText("Dedicated server process is running")
                .setContentIntent(pending)
                .setOngoing(true)
                .build()
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startBoot(intent: Intent) {
        val serverDirPath = intent.getStringExtra(EXTRA_SERVER_DIR)
        val jreRoot = intent.getStringExtra(EXTRA_JRE_ROOT)
        val libJliPath = intent.getStringExtra(EXTRA_LIB_JLI)
        if (serverDirPath.isNullOrBlank() || jreRoot.isNullOrBlank() || libJliPath.isNullOrBlank()) {
            runCatching { stopSelf() }
            return
        }
        val serverDir = File(serverDirPath)
        val engineDir = intent.getStringExtra(EXTRA_ENGINE_DIR).orEmpty()
        val linkPath = intent.getStringExtra(EXTRA_LINK_PATH).orEmpty()
        val tmpDir = intent.getStringExtra(EXTRA_TMP_DIR).orEmpty()
        val logPath = intent.getStringExtra(EXTRA_LOG_PATH)
            ?: File(serverDir, "server.log").absolutePath
        val jvmArgs = intent.getStringArrayListExtra(EXTRA_JVM_ARGS) ?: emptyList()
        val statusFile = File(serverDir, STATUS_FILE)
        runCatching { statusFile.writeText(STATUS_STARTING) }

        bootThread = Thread({
            val logFile = File(logPath)
            fun log(message: String) {
                runCatching { logFile.appendText("$message\n") }
            }
            try {
                // Natives FIRST: LoggerBridge/ZLBridge JNI methods only exist once
                // the pojav bridge lib is loaded — calling LoggerBridge.start before
                // this threw UnsatisfiedLinkError ("No implementation found") and
                // failed every server boot. Same order as GameActivity.
                if (engineDir.isNotBlank()) {
                    NativeLibraryLoader.configureEngineDir(engineDir)
                }
                val loaded = NativeLibraryLoader.ensureLoaded()
                if (!loaded) {
                    error("Native bridge failed to load: ${NativeLibraryLoader.getLastError() ?: "unknown"}")
                }
                // Capture JVM stdout/stderr into server.log from here on.
                LoggerBridge.start(logPath)
                if (linkPath.isNotBlank()) {
                    ZLBridge.setLdLibraryPath(linkPath)
                }
                // Same environment contract as the game's JLI boot.
                Os.setenv("HOME", serverDir.absolutePath, true)
                if (tmpDir.isNotBlank()) Os.setenv("TMPDIR", tmpDir, true)
                Os.setenv("DALVIK_JAVAVM", ZLBridge.getJavaVMPointer().toString(), true)
                Os.setenv("DALVIK_APPLICATION", ZLBridge.jObjectToString(applicationContext), true)
                // Android may inject LD_LIBRARY_PATH into the zygote fork; JLI
                // would then re-exec itself from lib/server — refuse the bait.
                val exported = runCatching { Os.getenv("LD_LIBRARY_PATH") }.getOrNull()
                if (LaunchArgsBuilder.jliReexecTriggers(exported).isNotEmpty()) {
                    runCatching { Os.unsetenv("LD_LIBRARY_PATH") }
                }

                val activeAbi = AbiUtils.activeProcessAbi()
                prepareLauncher(serverDir, logFile, jreRoot, activeAbi)
                dlopenJre(serverDir, logFile, jreRoot, libJliPath, activeAbi)

                // ProcessBuilder used to give us directory(serverDir); JLI needs
                // an explicit chdir so `server.properties`, `world/` and
                // `hs_err_pid*` all land in the right place.
                val chdirRc = ZLBridge.chdir(serverDir.absolutePath)
                if (chdirRc != 0) {
                    error("chdir(${serverDir.absolutePath}) failed rc=$chdirRc")
                }

                log("[Kryon] Launching server JVM: ${jvmArgs.joinToString(" ")}")
                val args = (listOf("java") + jvmArgs + listOf("-jar", "server.jar", "nogui"))
                    .toTypedArray()
                val exitCode = VMLauncher.launchJVM(args)
                log("[Kryon] Server JVM exited with code $exitCode")
                runCatching { statusFile.writeText("$STATUS_EXITED:$exitCode") }
            } catch (t: Throwable) {
                log("[Kryon] Server boot failed: ${t.javaClass.simpleName}: ${t.message}")
                runCatching {
                    statusFile.writeText(
                        "$STATUS_FAILED:${(t.message ?: t.javaClass.simpleName).take(200)}"
                    )
                }
            }
            runCatching { stopSelf() }
        }, "kryon-server-jvm").apply {
            isDaemon = false
            start()
        }
    }

    /**
     * Copied from GameActivity's JLI pre-launch hardening (diagnose/repair the
     * java launcher file) — self-contained so the game path stays untouched.
     */
    private fun prepareLauncher(serverDir: File, logFile: File, jreRoot: String, activeAbi: String) {
        val javaFile = File(File(jreRoot, "bin"), "java")
        fun log(message: String) {
            runCatching { logFile.appendText("$message\n") }
        }
        runCatching {
            if (javaFile.isFile && Files.isSymbolicLink(javaFile.toPath())) {
                val target = javaFile.toPath().toAbsolutePath().toString()
                log("[Kryon] JLI: java launcher is a symlink → $target")
            }
            val before = JavaLaunchDiagnostics.inspect(
                javaFile, activeAbi, Build.VERSION.SDK_INT, applicationInfo.targetSdkVersion
            )
            val abiMismatch = before.elfAbi?.let { AbiUtils.normalizeAbi(it) } !=
                AbiUtils.normalizeAbi(activeAbi)
            if (abiMismatch || !before.ownerExecuteBit) {
                log(
                    "[Kryon] JLI: repairing java launcher " +
                        "(abiMismatch=$abiMismatch, ownerExecute=${before.ownerExecuteBit})"
                )
            }
            if (!before.ownerExecuteBit && !JavaLaunchDiagnostics.restoreOwnerExecute(javaFile)) {
                log("[Kryon] JLI warning: java launcher execute bit cannot be repaired")
            }
            val after = JavaLaunchDiagnostics.inspect(
                javaFile, activeAbi, Build.VERSION.SDK_INT, applicationInfo.targetSdkVersion
            )
            val repairedAbi = after.elfAbi?.let { AbiUtils.normalizeAbi(it) } !=
                AbiUtils.normalizeAbi(activeAbi)
            if (repairedAbi) {
                log(
                    "[Kryon] JLI: java ABI now ${after.elfAbi} " +
                        "(process is ${AbiUtils.normalizeAbi(activeAbi)})"
                )
            }
        }.onFailure { err ->
            log("[Kryon] JLI launcher diagnostics failed: ${err.message}")
        }
    }

    /**
     * The `libjli.so` / `libjvm.so` dance GameActivity performs — copied so
     * the game file stays untouched. The launcher's linker namespace needs the
     * JRE libs preloaded for `VMLauncher.launchJVM` to resolve dependencies.
     */
    private fun dlopenJre(
        serverDir: File,
        logFile: File,
        jreRoot: String,
        libJliPath: String,
        activeAbi: String
    ) {
        fun log(message: String) {
            runCatching { logFile.appendText("$message\n") }
        }
        runCatching {
            ZLBridge.dlopen(libJliPath)
            val archSubdirs = AbiUtils.jreArchSubdirs(activeAbi)
            val jvmLibNames = listOf("libjvm.so", "libjvm.dylib")
            val libBases = listOf(File(jreRoot, "lib"), File(File(jreRoot, "jre"), "lib"))
            var jvmLib: File? = null
            for (base in libBases) {
                for (subdir in archSubdirs) {
                    val archDir = File(base, subdir)
                    if (!archDir.isDirectory) continue
                    jvmLibNames.forEach { name ->
                        val candidate = File(archDir, name)
                        if (jvmLib == null && candidate.isFile) jvmLib = candidate
                    }
                }
            }
            jvmLib?.let { ZLBridge.dlopen(it.absolutePath) }

            // Ordered preload: every JRE lib the server JVM links against,
            // by absolute path (game's proven order).
            val orderedNames = listOf(
                "libfreetype.so", "libverify.so", "libjava.so", "libzip.so",
                "libjimage.so", "libnet.so", "libnio.so", "libawt.so",
                "libawt_headless.so", "libjsig.so", "libinstrument.so",
                "libjli.so"
            )
            val orderedLoaded = mutableListOf<String>()
            for (base in libBases) {
                for (subdir in archSubdirs) {
                    val archDir = File(base, subdir)
                    if (!archDir.isDirectory) continue
                    orderedNames.forEach { name ->
                        val candidate = File(archDir, name)
                        if (candidate.isFile) {
                            ZLBridge.dlopen(candidate.absolutePath)
                            orderedLoaded += candidate.absolutePath
                        }
                    }
                }
            }
            log("[Kryon] JLI: dlopen ok — jvm=${jvmLib?.absolutePath ?: "default"} libs=${orderedLoaded.size}")
        }.onFailure { err ->
            log("[Kryon] JLI: dlopen FAILED: ${err.message}")
            error("JLI dlopen failed: ${err.message}")
        }
    }

    companion object {
        const val ACTION_START = "com.kryon.launcher.server.action.START"
        const val ACTION_KILL = "com.kryon.launcher.server.action.KILL"

        const val EXTRA_SERVER_DIR = "server_dir"
        const val EXTRA_JRE_ROOT = "jre_root"
        const val EXTRA_LIB_JLI = "lib_jli"
        const val EXTRA_ENGINE_DIR = "engine_dir"
        const val EXTRA_LINK_PATH = "link_path"
        const val EXTRA_TMP_DIR = "tmp_dir"
        const val EXTRA_LOG_PATH = "log_path"
        const val EXTRA_JVM_ARGS = "jvm_args"

        /** Status file inside the server dir: starting → exited:<code> | failed:<msg>. */
        const val STATUS_FILE = ".kryon_status"
        const val STATUS_STARTING = "starting"
        const val STATUS_EXITED = "exited"
        const val STATUS_FAILED = "failed"

        private const val CHANNEL_ID = "server_host"
        private const val NOTIFICATION_ID = 42
    }
}
