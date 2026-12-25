package com.kryon.launcher.core.runtime

import java.io.File
import java.io.RandomAccessFile

/**
 * ELF load-segment alignment, compared against the device's memory page size.
 *
 * Android 15+ devices ship with 16 KB pages. A native library whose PT_LOAD
 * segments are aligned to 4 KB cannot be mapped there: the dynamic linker
 * refuses it, or the process dies inside the first `dlopen` with no Java
 * frames, no surface and no log line — an untyped native abort that shows up
 * as "JVM Exit (-1)" while the launch stage is still JLI_Launch.
 *
 * Reading the ELF header answers that question directly and cheaply, so the
 * crash report can say "this device uses 16 KB pages and libjvm.so is 4 KB
 * aligned" instead of asking the user to guess.
 */
object NativePageAlignment {

    /** Page size reported for a 4 KB kernel. */
    const val PAGE_4K = 4096

    /** Page size reported for a 16 KB kernel (Android 15+ on newer SoCs). */
    const val PAGE_16K = 16384

    private const val PT_LOAD = 1

    data class Result(
        val file: String,
        val isElf: Boolean,
        val elfClass: Int,
        val abi: String?,
        /** Smallest PT_LOAD p_align found, or null when the file has no load segments. */
        val minLoadAlign: Int?,
        val maxLoadAlign: Int?
    ) {
        fun describe(pageSize: Int): String = when {
            !isElf -> "$file: not an ELF file"
            minLoadAlign == null -> "$file: ELF${elfClass} with no PT_LOAD segments"
            else -> buildString {
                append("$file: ELF$elfClass")
                abi?.let { append(" $it") }
                append(" loadAlign=${minLoadAlign}..${maxLoadAlign}")
                append(if (isCompatibleWith(pageSize)) " ok on ${pageSize}B pages" else " MISALIGNED for ${pageSize}B pages")
            }
        }

        fun isCompatibleWith(pageSize: Int): Boolean {
            val align = minLoadAlign ?: return true
            if (pageSize <= PAGE_4K) return true
            return align >= pageSize
        }
    }

    /** Reads the ELF header of [file]; never throws. */
    fun inspect(file: File): Result = runCatching { read(file) }.getOrElse {
        Result(
            file = file.name,
            isElf = false,
            elfClass = 0,
            abi = null,
            minLoadAlign = null,
            maxLoadAlign = null
        )
    }

    /** True when at least one of [files] cannot be mapped on a [pageSize]-byte kernel. */
    fun incompatibilities(files: List<File>, pageSize: Int): List<Result> {
        if (pageSize <= PAGE_4K) return emptyList()
        return files.map { inspect(it) }.filter { it.isElf && !it.isCompatibleWith(pageSize) }
    }

    private fun read(file: File): Result {
        if (!file.isFile || file.length() < 52L) return emptyResult(file)
        RandomAccessFile(file, "r").use { raf ->
            val magic = ByteArray(4).also { raf.readFully(it) }
            if (magic[0] != 0x7f.toByte() || magic[1] != 'E'.code.toByte() ||
                magic[2] != 'L'.code.toByte() || magic[3] != 'F'.code.toByte()
            ) {
                return emptyResult(file)
            }
            val elfClass = raf.readUnsignedByte() // 1 = 32-bit, 2 = 64-bit
            val data = raf.readUnsignedByte()     // 1 = little endian, 2 = big endian
            val little = data != 2
            val is64 = elfClass == 2
            if (is64 && file.length() < 64L) return emptyResult(file)

            raf.seek(if (is64) 32L else 28L)
            val phoff = if (is64) raf.readLongLe(little) else raf.readIntLe(little).toLong()
            raf.seek(if (is64) 54L else 42L)
            val phentSize = raf.readShortLe(little).toInt() and 0xffff
            raf.seek(if (is64) 56L else 44L)
            val phCount = raf.readShortLe(little).toInt() and 0xffff

            if (phoff <= 0 || phentSize <= 0 || phCount <= 0) {
                return Result(file.name, true, if (is64) 64 else 32, null, null, null)
            }
            var minAlign: Int? = null
            var maxAlign: Int? = null
            for (i in 0 until phCount) {
                val base = phoff + i.toLong() * phentSize
                if (base + phentSize > file.length()) break
                raf.seek(base)
                val type = raf.readIntLe(little)
                if (type != PT_LOAD) continue
                raf.seek(base + if (is64) 48L else 28L)
                val align = if (is64) raf.readLongLe(little) else raf.readIntLe(little).toLong()
                if (align <= 0 || align > Int.MAX_VALUE) continue
                val a = align.toInt()
                minAlign = minAlign?.let { minOf(it, a) } ?: a
                maxAlign = maxAlign?.let { maxOf(it, a) } ?: a
            }
            return Result(
                file = file.name,
                isElf = true,
                elfClass = if (is64) 64 else 32,
                abi = AbiUtils.readElfAbi(file),
                minLoadAlign = minAlign,
                maxLoadAlign = maxAlign
            )
        }
    }

    private fun emptyResult(file: File) =
        Result(file.name, false, 0, null, null, null)

    private fun RandomAccessFile.readIntLe(little: Boolean): Int {
        val b = ByteArray(4).also { readFully(it) }
        var v = 0
        for (i in 0..3) {
            val idx = if (little) i else 3 - i
            v = v or ((b[idx].toInt() and 0xff) shl (8 * i))
        }
        return v
    }

    private fun RandomAccessFile.readShortLe(little: Boolean): Int {
        val b = ByteArray(2).also { readFully(it) }
        return if (little) {
            (b[0].toInt() and 0xff) or ((b[1].toInt() and 0xff) shl 8)
        } else {
            (b[1].toInt() and 0xff) or ((b[0].toInt() and 0xff) shl 8)
        }
    }

    private fun RandomAccessFile.readLongLe(little: Boolean): Long {
        val b = ByteArray(8).also { readFully(it) }
        var v = 0L
        for (i in 0..7) {
            val idx = if (little) i else 7 - i
            v = v or ((b[idx].toLong() and 0xff) shl (8 * i))
        }
        return v
    }
}
