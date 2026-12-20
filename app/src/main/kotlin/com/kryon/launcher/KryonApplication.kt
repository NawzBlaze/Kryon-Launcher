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
import com.kryon.launcher.core.instances.InstanceManager
import com.kryon.launcher.core.modplatform.ModrinthClient
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.LocalServerManager
import com.kryon.launcher.core.runtime.RemoteCommand
import com.kryon.launcher.core.runtime.RemoteStartGate
import com.kryon.launcher.core.runtime.RemoteStatus
import com.kryon.launcher.core.runtime.RendererPackManager
import com.kryon.launcher.core.runtime.RuntimePackManager
import com.kryon.launcher.core.skins.SkinRepository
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
    val localServerManager: LocalServerManager by lazy {
        LocalServerManager()
    }

    /**
     * Stable 128-bit invite token (32 hex): authorizes world-backup sync
     * (KRYONSYNC/1) now and the S3 MQTT remote-start gate later — one secret,
     * two planes (SERVER_ARCHITECTURE §3.3/§4). Generated once, persisted in
     * the same prefs file the ViewModel already uses.
     */
    val inviteToken: String by lazy {
        val prefs = getSharedPreferences("kryon_prefs", Context.MODE_PRIVATE)
        prefs.getString("invite_token", null)
            ?: java.util.UUID.randomUUID().toString().replace("-", "")
                .also { prefs.edit().putString("invite_token", it).apply() }
    }

    /** Set by the ViewModel; null = no launcher UI alive (gate answers "not open"). */
    @Volatile
    var remoteStartHandler: ((RemoteCommand) -> RemoteStatus)? = null

    /** Gate link-state fan-out into the ViewModel's UiState. */
    @Volatile
    var remoteGateListener: ((String) -> Unit)? = null

    /**
     * S3 remote-start gate (SERVER_ARCHITECTURE §4): one long-lived
     * subscription on `<inviteToken>/cmd`, hosted by [RemoteStartService]
     * only while the user's opt-in toggle is on.
     */
    val remoteStartGate: RemoteStartGate by lazy {
        RemoteStartGate(
            token = inviteToken,
            onLinkState = { state -> remoteGateListener?.invoke(state) },
            responder = { command ->
                remoteStartHandler?.invoke(command)
                    ?: RemoteStatus(command.reqId, state = "error", msg = "Launcher not open.")
            }
        )
    }

    override fun onCreate() {
        super.onCreate()
        // Keep :game process memory footprint minimal—all repositories initialize lazily on demand.
        // The :game process installs its own handler in GameActivity (with launch-config context);
        // the launcher process previously had none, so a Compose/ViewModel exception closed the
        // app silently with no report to debug.
        if (!isGameProcess()) {
            installLauncherCrashHandler()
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
