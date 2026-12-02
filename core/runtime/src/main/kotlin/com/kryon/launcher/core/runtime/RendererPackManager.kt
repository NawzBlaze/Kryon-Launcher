package com.kryon.launcher.core.runtime

import com.kryon.launcher.core.model.RendererBackend
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class RendererPackStatus(
    val backend: RendererBackend,
    val libraryFile: File?,
    val isInstalled: Boolean
)

class RendererPackManager(private val runtimesRootDir: File) {

    private val renderersDir: File get() = File(runtimesRootDir, "renderers")
    private val lwjglDir: File get() = File(runtimesRootDir, "lwjgl")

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
        if (!dir.exists()) return null
        return dir.walkTopDown().firstOrNull { it.isFile && it.name.endsWith(".so") }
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
        File(renderersDir, backend.id).takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        lwjglDir.takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        if (jreRootDir != null) {
            File(jreRootDir, "lib").takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
            File(jreRootDir, "lib/jli").takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
            File(jreRootDir, "lib/server").takeIf { it.exists() }?.let { paths.add(it.absolutePath) }
        }
        return paths.distinct().joinToString(File.pathSeparator)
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
}
