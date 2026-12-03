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
import com.kryon.launcher.core.runtime.RendererPackManager
import com.kryon.launcher.core.runtime.RuntimePackManager
import com.kryon.launcher.core.skins.SkinRepository
import java.io.File

class KryonApplication : Application(), ImageLoaderFactory {

    val accountRepository: AccountRepository by lazy {
        AccountRepository(
            storageFile = File(filesDir, "accounts/accounts.json"),
            tokenProtector = AndroidKeystoreTokenProtector()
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

    override fun onCreate() {
        super.onCreate()
        // Keep :game process memory footprint minimal—all repositories initialize lazily on demand.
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
