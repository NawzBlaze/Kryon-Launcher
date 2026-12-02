package com.kryon.launcher.core.runtime

import android.os.Build
import com.kryon.launcher.core.model.RendererBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class RendererPackStatus(
    val backend: RendererBackend,
    val libraryFile: File?,
    val isInstalled: Boolean
)

class RendererPackManager(
    private val runtimesRootDir: File,
    private val httpClient: OkHttpClient = defaultClient()
) {

    private val renderersDir: File get() = File(runtimesRootDir, "renderers")
    private val lwjglDir: File get() = File(runtimesRootDir, "lwjgl")
    private val nativeEngineDir: File get() = File(runtimesRootDir, "native_engine")

    fun isEngineReady(): Boolean {
        val hasLwjgl = findLwjglOverrideJars().isNotEmpty()
        val hasGl = findRendererLib(RendererBackend.GL4ES) != null ||
            findRendererLib(RendererBackend.MOBILE_GLUES) != null ||
            (nativeEngineDir.exists() && nativeEngineDir.listFiles()?.any { it.name.endsWith(".so") } == true)
        return hasLwjgl && hasGl
    }

    fun listRendererStatuses(): List<RendererPackStatus> {
        return listOf(
            RendererBackend.GL4ES,
            RendererBackend.MOBILE_GLUES,
            RendererBackend.ZINK_TURNIP,
            RendererBackend.ANGLE
        ).map { backend ->
            val file = findRendererLib(backend)
            RendererPackStatus(backend, file, file != null)
        }
    }

    fun findRendererLib(backend: RendererBackend): File? {
        val dir = File(renderersDir, backend.id)
        if (dir.exists()) {
            dir.walkTopDown().firstOrNull { it.isFile && it.name.endsWith(".so") }?.let { return it }
        }
        if (nativeEngineDir.exists()) {
            val targetNames = when (backend) {
                RendererBackend.GL4ES, RendererBackend.AUTO -> listOf("libgl4es_114.so", "libgl4es.so")
                RendererBackend.MOBILE_GLUES -> listOf("libmobileglues.so", "libMG.so")
                RendererBackend.ZINK_TURNIP -> listOf("libvulkan_zink.so", "libzink.so")
                RendererBackend.ANGLE -> listOf("libEGL_angle.so", "libGLESv2_angle.so")
            }
            nativeEngineDir.listFiles()?.firstOrNull { it.name in targetNames }?.let { return it }
        }
        return null
    }

    fun findLwjglOverrideJars(): List<String> {
        if (!lwjglDir.exists()) return emptyList()
        return lwjglDir.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".jar") }
            .map { it.absolutePath }
            .toList()
    }

    fun buildNativeLibraryPath(nativeLibDir: String, backend: RendererBackend, jreRootDir: File?): String {
        val paths = mutableListOf(nativeLibDir)
        nativeEngineDir.takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        File(renderersDir, backend.id).takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        lwjglDir.takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        if (jreRootDir != null) {
            File(jreRootDir, "lib").takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
            File(jreRootDir, "lib/jli").takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
            File(jreRootDir, "lib/server").takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        }
        return paths.distinct().joinToString(File.pathSeparator)
    }

    /**
     * 1-Tap downloads Android-patched LWJGL 3.3.3 JARs + GPL-3.0 native renderer/OpenAL/LWJGL
     * shared libraries matching this device's CPU ABI.
     */
    suspend fun downloadCompleteEnginePack(
        onStatus: (String) -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            lwjglDir.mkdirs()
            LWJGL_333_JARS.forEachIndexed { idx, jarName ->
                val outFile = File(lwjglDir, jarName)
                if (!outFile.exists() || outFile.length() == 0L) {
                    onStatus("Downloading LWJGL 3.3.3 (${idx + 1}/${LWJGL_333_JARS.size})...")
                    downloadFile("$ZALITH2_LWJGL_BASE/$jarName", outFile)
                }
            }

            val abi = resolveSupportedAbi()
            val apkUrl = "https://github.com/ZalithLauncher/ZalithLauncher2/releases/download/2.9/ZalithLauncher-2.9-$abi.apk"
            val tempApk = File(runtimesRootDir, "engine-$abi.apk")
            onStatus("Downloading Android GL4ES/MobileGlues engine ($abi)...")
            downloadFile(apkUrl, tempApk)

            onStatus("Extracting native renderer & OpenAL libraries...")
            nativeEngineDir.mkdirs()
            val prefix = "lib/$abi/"
            tempApk.inputStream().use { fis ->
                ZipInputStream(fis).use { zipIn ->
                    val canonicalDest = nativeEngineDir.canonicalPath
                    var entry = zipIn.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && entry.name.startsWith(prefix) && entry.name.endsWith(".so")) {
                            val libName = entry.name.removePrefix(prefix)
                            val outFile = File(nativeEngineDir, libName)
                            if (outFile.canonicalPath.startsWith(canonicalDest)) {
                                outFile.outputStream().use { out -> zipIn.copyTo(out) }
                                outFile.setExecutable(true, false)
                            }
                        }
                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                    }
                }
            }
            tempApk.delete()
            Unit
        }
    }

    fun importRendererZip(backend: RendererBackend, stream: InputStream): Result<File> = runCatching {
        val target = File(renderersDir, backend.id)
        if (target.exists()) target.deleteRecursively()
        target.mkdirs()
        unzipSafe(stream, target)
        findRendererLib(backend) ?: error("No .so renderer library found in archive.")
    }

    fun importLwjglZip(stream: InputStream): Result<Int> = runCatching {
        if (lwjglDir.exists()) lwjglDir.deleteRecursively()
        lwjglDir.mkdirs()
        unzipSafe(stream, lwjglDir)
        findLwjglOverrideJars().size
    }

    private fun downloadFile(url: String, target: File) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        val request = Request.Builder().url(url).header("User-Agent", "KryonLauncher/0.2.0").build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} downloading ${target.name}")
            val body = response.body?.byteStream() ?: error("Empty response for ${target.name}")
            temp.outputStream().use { out -> body.copyTo(out) }
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    private fun resolveSupportedAbi(): String {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a"
        return when {
            abi.startsWith("arm64") -> "arm64-v8a"
            abi.startsWith("armeabi") -> "armeabi-v7a"
            abi.startsWith("x86_64") -> "x86_64"
            abi.startsWith("x86") -> "x86"
            else -> "arm64-v8a"
        }
    }

    private fun unzipSafe(stream: InputStream, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        ZipInputStream(stream).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name)
                if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                    throw SecurityException("Blocked unsafe zip path: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out -> zipIn.copyTo(out) }
                }
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
    }

    companion object {
        private const val ZALITH2_LWJGL_BASE =
            "https://raw.githubusercontent.com/ZalithLauncher/ZalithLauncher2/main/ZalithLauncher/src/main/assets/app_runtime/lwjgl/3.3.3"

        private val LWJGL_333_JARS = listOf(
            "lwjgl.jar",
            "lwjgl-3.3.3-merged-modules.jar",
            "lwjgl-freetype.jar",
            "lwjgl-lwjglx.jar",
            "lwjgl-nanovg.jar",
            "lwjgl-openal.jar",
            "lwjgl-shaderc.jar",
            "lwjgl-spvc.jar",
            "lwjgl-stb.jar",
            "lwjgl-tinyfd.jar",
            "lwjgl-vma.jar",
            "lwjgl-vulkan.jar"
        )

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }
}
