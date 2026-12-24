package com.kryon.launcher.core.modplatform

/** Splits a byte range into contiguous, non-overlapping download chunks. */
internal object DownloadChunks {

    /**
     * Returns inclusive `[start, end]` ranges covering `0..totalBytes-1`
     * exactly once. Fewer than [parts] ranges are returned when the file is
     * smaller than the part count; an empty file yields no ranges.
     */
    fun plan(totalBytes: Long, parts: Int): List<Pair<Long, Long>> {
        if (totalBytes <= 0L || parts <= 0) return emptyList()
        val count = minOf(parts.toLong(), totalBytes)
        val chunkSize = (totalBytes + count - 1) / count
        val ranges = mutableListOf<Pair<Long, Long>>()
        var start = 0L
        while (start < totalBytes) {
            val end = minOf(start + chunkSize - 1, totalBytes - 1)
            ranges += start to end
            start = end + 1
        }
        return ranges
    }
}
