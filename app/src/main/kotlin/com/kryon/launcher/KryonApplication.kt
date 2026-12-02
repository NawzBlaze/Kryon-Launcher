package com.kryon.launcher

import android.app.Application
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
import com.kryon.launcher.core.performance.DeviceProfiler
import com.kryon.launcher.core.runtime.RendererPackManager
import com.kryon.launcher.core.runtime.RuntimePackManager
import com.kryon.launcher.core.skins.SkinRepository
import java.io.File

class KryonApplication : Application(), ImageLoaderFactory {

    lateinit var accountRepository: AccountRepository
        private set
    lateinit var skinRepository: SkinRepository
        private set
    lateinit var instanceManager: InstanceManager
        private set
    lateinit var modrinthClient: ModrinthClient
        private set
    lateinit var mojangInstaller: MojangInstaller
        private set
    lateinit var fabricInstaller: FabricInstaller
        private set
    lateinit var authlibInjectorInstaller: AuthlibInjectorInstaller
        private set
    lateinit var runtimePackManager: RuntimePackManager
        private set
    lateinit var rendererPackManager: RendererPackManager
        private set

    override fun onCreate() {
        super.onCreate()
        accountRepository = AccountRepository(File(filesDir, "accounts/accounts.json"))
        skinRepository = SkinRepository(File(filesDir, "skins"))
        instanceManager = InstanceManager(File(filesDir, "instances"))
        modrinthClient = ModrinthClient()

        val gameRoot = File(filesDir, "minecraft_shared")
        val runtimeRoot = File(filesDir, "runtimes")
        mojangInstaller = MojangInstaller(gameRoot)
        fabricInstaller = FabricInstaller(gameRoot, mojangInstaller)
        authlibInjectorInstaller = AuthlibInjectorInstaller(runtimeRoot)
        runtimePackManager = RuntimePackManager(runtimeRoot)
        rendererPackManager = RendererPackManager(runtimeRoot)
    }

    override fun newImageLoader(): ImageLoader {
        // Cap image memory cache strictly so 2-3 GB RAM potato phones stay lag-free
        val device = DeviceProfiler.inspect(this)
        val memoryPercent = if (device.totalRamMb <= 3400) 0.10 else 0.18
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memoryPercent)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "coil_icons"))
                    .maxSizeBytes(32L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .build()
    }
}
