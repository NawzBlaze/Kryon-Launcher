package com.kryon.launcher

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.kryon.launcher.core.auth.AccountRepository
import com.kryon.launcher.core.installer.AuthlibInjectorInstaller
import com.kryon.launcher.core.installer.FabricInstaller
import com.kryon.launcher.core.installer.MojangInstaller
import com.kryon.launcher.core.instances.InstanceBackupManager
import com.kryon.launcher.core.instances.InstanceManager
import com.kryon.launcher.core.instances.WorldBackupManager
import com.kryon.launcher.core.instances.StorageCleaner
import com.kryon.launcher.core.modplatform.ModrinthClient
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.RendererPackManager
import com.kryon.launcher.core.runtime.RuntimePackManager
import com.kryon.launcher.core.skins.SkinRepository
import com.kryon.launcher.core.telemetry.KryonTelemetryClient
import java.io.File

class KryonApplication : Application(), ImageLoaderFactory {

    val accountRepository: AccountRepository by lazy {
        AccountRepository(
            storageFile = File(filesDir, "accounts/accounts.json"),
            // KRY-S8: lockDir enables the cross-process Keystore file lock so the launcher
            // and :game processes cannot race token-key creation on the same alias.
            tokenProtector = AndroidKeystoreTokenProtector(lockDir = File(filesDir, "keystore"))
        )
    }
    val skinRepository: SkinRepository by lazy {
        SkinRepository(File(filesDir, "skins"))
    }
    val instanceManager: InstanceManager by lazy {
        InstanceManager(File(filesDir, "instances"))
    }
    val worldBackupManager: WorldBackupManager by lazy {
        WorldBackupManager(File(filesDir, "instances"))
    }
    val instanceBackupManager: InstanceBackupManager by lazy {
        InstanceBackupManager(File(filesDir, "instances"))
    }
    /** Removes old backups, crash dumps and rotated logs; never touches saves or mods. */
    val storageCleaner: StorageCleaner by lazy {
        StorageCleaner(File(filesDir, "instances"))
    }
    val modrinthClient: ModrinthClient by lazy {
        ModrinthClient()
    }
    val mojangInstaller: MojangInstaller by lazy {
        MojangInstaller(File(filesDir, "minecraft_shared"))
    }
    val fabricInstaller: FabricInstaller by lazy {
        FabricInstaller(File(filesDir, "minecraft_shared"), mojangInstaller)
    }
    val authlibInjectorInstaller: AuthlibInjectorInstaller by lazy {
        AuthlibInjectorInstaller(File(filesDir, "runtimes"))
    }
    val runtimePackManager: RuntimePackManager by lazy {
        RuntimePackManager(File(filesDir, "runtimes"))
    }
    val rendererPackManager: RendererPackManager by lazy {
        RendererPackManager(File(filesDir, "runtimes"))
    }
    override fun onCreate() {
        super.onCreate()
        // Keep :game process memory footprint minimal—all repositories initialize lazily on demand.
        // The :game process installs its own handler in GameActivity (with launch-config context);
        // the launcher process previously had none, so a Compose/ViewModel exception closed the
        // app silently with no report to debug.
        if (!isGameProcess()) {
            installLauncherCrashHandler()
            KryonTelemetryClient.sendHeartbeatAsync(this, event = "heartbeat", playing = false)
        }
    }

    /**
     * Writes every uncaught launcher-process exception into filesDir/crashes/ so the existing
     * checkLastGameCrash() flow surfaces it in the crash dialog on next start. The handler
     * itself must never throw, and always chains to the previous handler so the system
     * crash dialog / process death behavior stays intact.
     */
    private fun installLauncherCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val stamp = System.currentTimeMillis()
                val report = buildString {
                    appendLine("=== Kryon Launcher Crash Report (launcher process) ===")
                    appendLine("TimestampMs: $stamp")
                    appendLine(
                        "Device: ${Build.MANUFACTURER} ${Build.MODEL} " +
                            "(Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})"
                    )
                    appendLine("Thread: ${thread.name}")
                    appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message}")
                    appendLine()
                    appendLine(throwable.stackTraceToString())
                    var cause = throwable.cause
                    while (cause != null && cause !== throwable) {
                        appendLine()
                        appendLine("Caused by: ${cause.javaClass.name}: ${cause.message}")
                        appendLine(cause.stackTraceToString())
                        cause = cause.cause
                    }
                }
                val crashDir = File(filesDir, "crashes").apply { mkdirs() }
                // KRY-C32: apply the same redaction used for game crash logs so launcher
                // reports can never persist a live session token either.
                File(crashDir, "launcher_$stamp.txt").writeText(LaunchArgsBuilder.redactCrashReport(report))
                // Cap stored launcher reports at 10 files so a recurring crash cannot fill storage.
                crashDir.listFiles()
                    ?.filter { it.name.startsWith("launcher_") && it.isFile }
                    ?.sortedByDescending { it.lastModified() }
                    ?.drop(10)
                    ?.forEach { stale -> runCatching { stale.delete() } }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun isGameProcess(): Boolean {
        val procName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            runCatching { File("/proc/self/cmdline").readText().trim('\u0000') }.getOrDefault("")
        }
        return procName.endsWith(":game")
    }

    override fun newImageLoader(): ImageLoader {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt()
        val memoryPercent = if (totalRamMb <= 3600) 0.08 else 0.16

        return ImageLoader.Builder(this)
            .allowRgb565(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memoryPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_icons"))
                    .maxSizeBytes(24L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .build()
    }
}
