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
    val nativeEngineDir: File get() = File(runtimesRootDir, "native_engine")
    val cacio8Dir: File get() = File(runtimesRootDir, "cacio8")
    val cacio17Dir: File get() = File(runtimesRootDir, "cacio17")

    @Volatile
    private var cachedEngineReady: Boolean? = null

    fun invalidateCache() {
        cachedEngineReady = null
    }

    fun isEngineReady(): Boolean {
        cachedEngineReady?.let { return it }
        val hasLwjgl = findLwjglOverrideJars().isNotEmpty()
        val hasPojavHost = File(nativeEngineDir, "libpojavexec.so").exists()
        val hasGl = findRendererLib(RendererBackend.GL4ES) != null ||
            findRendererLib(RendererBackend.MOBILE_GLUES) != null
        val ready = hasLwjgl && hasPojavHost && hasGl
        cachedEngineReady = ready
        return ready
    }

    fun listRendererStatuses(): List<RendererPackStatus> {
        return listOf(
            RendererBackend.GL4ES,
            RendererBackend.MOBILE_GLUES
        ).map { backend ->
            val file = findRendererLib(backend)
            RendererPackStatus(backend, file, file != null)
        }
    }

    fun findRendererLib(backend: RendererBackend): File? {
        val dir = File(renderersDir, backend.id)
        if (dir.exists()) {
            dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".so") }?.let { return it }
        }
        if (nativeEngineDir.exists()) {
            val targetNames = when (backend) {
                RendererBackend.GL4ES, RendererBackend.AUTO -> listOf("libgl4es_114.so", "libgl4es.so")
                RendererBackend.MOBILE_GLUES -> listOf("libmobileglues.so", "libMG.so")
            }
            nativeEngineDir.listFiles()?.firstOrNull { it.name in targetNames }?.let { return it }
        }
        return null
    }

    fun findLwjglOverrideJars(): List<String> {
        if (!lwjglDir.exists()) return emptyList()
        return lwjglDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".jar") }
            ?.map { it.absolutePath }
            .orEmpty()
    }

    fun buildNativeLibraryPath(nativeLibDir: String, backend: RendererBackend, jreRootDir: File?): String {
        val paths = mutableListOf(nativeEngineDir.absolutePath, nativeLibDir)
        File(renderersDir, backend.id).takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        if (jreRootDir != null) {
            listOf("lib", "lib/jli", "lib/server", "jre/lib", "jre/lib/aarch64", "jre/lib/aarch64/server")
                .map { File(jreRootDir, it) }
                .filter { it.exists() }
                .forEach { paths.add(it.absolutePath) }
        }
        return paths.distinct().joinToString(File.pathSeparator)
    }

    /**
     * 1-Tap downloads Android-patched LWJGL 3.3.3 JARs + GPL-3.0 native host/renderer/OpenAL
     * shared libraries and CacioCavallo in a single fast archive pass.
     */
    suspend fun downloadCompleteEnginePack(
        onStatus: (String) -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val abi = resolveSupportedAbi()
            val apkUrl = "https://github.com/ZalithLauncher/ZalithLauncher2/releases/download/2.9/ZalithLauncher-2.9-$abi.apk"
            val tempApk = File(runtimesRootDir, "engine-$abi.apk")
            onStatus("Downloading Android GL4ES/MobileGlues + LWJGL engine ($abi)...")
            downloadFile(apkUrl, tempApk)

            onStatus("Extracting native libraries, LWJGL 3.3.3 & AWT bridges...")
            nativeEngineDir.mkdirs()
            lwjglDir.mkdirs()
            cacio8Dir.mkdirs()
            cacio17Dir.mkdirs()

            val libPrefix = "lib/$abi/"
            val lwjglJarPrefix = "assets/app_runtime/lwjgl/3.3.3/"
            val lwjglNativePrefix = "assets/app_runtime/lwjgl/3.3.3/natives/$abi/"
            val cacio8Prefix = "assets/components/caciocavallo/"
            val cacio17Prefix = "assets/components/caciocavallo17/"

            tempApk.inputStream().buffered().use { fis ->
                ZipInputStream(fis).use { zipIn ->
                    var entry = zipIn.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (!entry.isDirectory) {
                            when {
                                name.startsWith(libPrefix) && name.endsWith(".so") -> {
                                    writeSafeEntry(zipIn, nativeEngineDir, name.removePrefix(libPrefix), executable = true)
                                }
                                name.startsWith(lwjglNativePrefix) && name.endsWith(".so") -> {
                                    writeSafeEntry(zipIn, nativeEngineDir, name.removePrefix(lwjglNativePrefix), executable = true)
                                }
                                name.startsWith(lwjglJarPrefix) && name.endsWith(".jar") -> {
                                    writeSafeEntry(zipIn, lwjglDir, name.substringAfterLast('/'), executable = false)
                                }
                                name.startsWith(cacio8Prefix) && name.endsWith(".jar") -> {
                                    writeSafeEntry(zipIn, cacio8Dir, name.substringAfterLast('/'), executable = false)
                                }
                                name.startsWith(cacio17Prefix) && name.endsWith(".jar") -> {
                                    writeSafeEntry(zipIn, cacio17Dir, name.substringAfterLast('/'), executable = false)
                                }
                            }
                        }
                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                    }
                }
            }
            tempApk.delete()

            // Fallback: fetch LWJGL JARs directly if archive layout didn't include them
            if (findLwjglOverrideJars().isEmpty()) {
                LWJGL_333_JARS.forEachIndexed { idx, jarName ->
                    onStatus("Downloading LWJGL 3.3.3 (${idx + 1}/${LWJGL_333_JARS.size})...")
                    downloadFile("$ZALITH2_LWJGL_BASE/$jarName", File(lwjglDir, jarName))
                }
            }

            invalidateCache()
            Unit
        }
    }

    private fun writeSafeEntry(zipIn: ZipInputStream, destDir: File, fileName: String, executable: Boolean) {
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) return
        val outFile = File(destDir, fileName)
        if (!outFile.canonicalPath.startsWith(destDir.canonicalPath)) return
        outFile.outputStream().use { out -> zipIn.copyTo(out) }
        if (executable) outFile.setExecutable(true, false)
    }

    fun importRendererZip(backend: RendererBackend, stream: InputStream): Result<File> = runCatching {
        val target = File(renderersDir, backend.id)
        if (target.exists()) target.deleteRecursively()
        target.mkdirs()
        unzipSafe(stream, target)
        invalidateCache()
        findRendererLib(backend) ?: error("No .so renderer library found in archive.")
    }

    fun importLwjglZip(stream: InputStream): Result<Int> = runCatching {
        if (lwjglDir.exists()) lwjglDir.deleteRecursively()
        lwjglDir.mkdirs()
        unzipSafe(stream, lwjglDir)
        invalidateCache()
        findLwjglOverrideJars().size
    }

    private fun downloadFile(url: String, target: File) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.tmp")
        val request = Request.Builder().url(url).header("User-Agent", "KryonLauncher/0.5.0").build()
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
