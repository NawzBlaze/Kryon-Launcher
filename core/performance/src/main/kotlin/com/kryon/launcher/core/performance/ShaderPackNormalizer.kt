package com.kryon.launcher.core.performance

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Shader-pack zip normalization: the most common reason a pack is listed but never applies.
 *
 * Iris expects `shaders/` at the root of the zip. A pack wrapped in a top-level folder
 * (`MyPack/shaders/...`) is listed and then loads nothing. When — and only when — a zip has
 * exactly one top-level directory containing `shaders/`, it is repacked with the wrapper
 * stripped. Rooted packs, multi-root zips and zips without a shaders folder are left
 * byte-for-byte alone.
 */
object ShaderPackNormalizer {

    /**
     * @return true when the zip was rewritten (nested wrapper removed).
     */
    fun normalizeIfNested(packZip: File): Boolean {
        if (!packZip.isFile) return false
        return runCatching { repackIfNested(packZip) }.getOrDefault(false)
    }

    private fun repackIfNested(packZip: File): Boolean {
        val topLevel = linkedSetOf<String>()
        var hasRootShaders = false
        var nestedShaders = false
        ZipFile(packZip).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name.replace('\\', '/')
                if (name.startsWith("shaders/")) hasRootShaders = true
                val firstSegment = name.substringBefore('/', "")
                if (firstSegment.isNotEmpty()) {
                    topLevel += firstSegment
                    if (!entry.isDirectory && name.contains('/') &&
                        name.substringAfter('/').startsWith("shaders/")
                    ) {
                        nestedShaders = true
                    }
                }
            }
        }
        if (hasRootShaders) return false // already valid
        if (topLevel.size != 1) return false // multiple roots: not a wrapper we recognize
        val wrapper = topLevel.first()
        // A single top-level FILE (a lone readme) is not a wrapper either.
        if (!nestedShaders) return false

        val temp = File(packZip.parentFile, "${packZip.name}.norm.tmp")
        val prefix = "$wrapper/"
        var moved = 0
        ZipFile(packZip).use { zip ->
            ZipOutputStream(temp.outputStream()).use { out ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    if (entry.isDirectory) continue
                    val name = entry.name.replace('\\', '/')
                    if (!name.startsWith(prefix)) continue
                    val stripped = name.removePrefix(prefix)
                    if (stripped.isEmpty()) continue
                    out.putNextEntry(ZipEntry(stripped))
                    zip.getInputStream(entry).use { input -> input.copyTo(out) }
                    out.closeEntry()
                    moved++
                }
            }
        }
        if (moved == 0) {
            temp.delete()
            return false
        }
        if (!temp.renameTo(packZip)) {
            // Cross-device or Windows-style lock: copy over, then drop temp.
            packZip.outputStream().use { dst -> temp.inputStream().use { it.copyTo(dst) } }
            temp.delete()
        }
        return true
    }
}
