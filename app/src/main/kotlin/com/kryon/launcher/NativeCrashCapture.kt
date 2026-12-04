package com.kryon.launcher

import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.kryon.launcher.core.runtime.NativeFaultDigest
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Reads the native crash buffer that Android keeps **for the caller's own package**.
 *
 * This is the only way an app can learn that its child process died inside a specific library:
 * `ApplicationExitInfo` exposes the exit reason, the signal and (on API 30+) the raw tombstone
 * bytes, and it is readable without root. It is deliberately *not* a `logcat` read — the buffer
 * that would contain the game's output belongs to another process and is not ours to take.
 *
 * Everything here is best-effort by design. On a release build Android may withhold the tombstone
 * entirely; on an OEM ROM it may be trimmed early; and the buffer only exists from API 30. A null
 * return means "nothing obtainable", which the report renders as such rather than as "no crash".
 */
internal object NativeCrashCapture {

    /** Upper bound on the tombstone we will copy. The buffer is a few KB in practice. */
    private const val MAX_TOMBSTONE_BYTES = 512 * 1024

    data class Captured(
        val exitReason: Int,
        val signal: Int,
        val description: String,
        /** Decoded tombstone text, or null when the system did not provide one. */
        val tombstone: String?,
        val digest: NativeFaultDigest.Result?
    )

    /**
     * The newest exit for [targetProcess], preferring the most recent one that actually carries a
     * tombstone so a later clean exit does not erase the crash we are trying to explain.
     */
    fun capture(context: Context, targetProcess: String): Captured? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            val manager = context.getSystemService(ApplicationExitInfo::class.java) ?: return null
            // Cap the scan: the buffer can hold dozens of entries and each read is a binder call.
            val entries = manager.getHistoricalProcessExitReasons(null, 0, 12)
                ?.filter { it.processName == targetProcess }
                .orEmpty()
            if (entries.isEmpty()) return null

            val withTombstone = entries.firstOrNull { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE }
                ?: entries.firstOrNull()
            if (withTombstone == null) return null

            // readNBytes() is API 33+, and minSdk here is 26, so the bounded read is done by hand.
            // The cap matters: the trace stream is a binder pipe and an unbounded read of a large
            // tombstone is an easy way to fail an export with an OOM.
            val bytes = runCatching { withTombstone.traceInputStream }.getOrNull()?.use { stream ->
                readBounded(stream, MAX_TOMBSTONE_BYTES)
            }.orEmpty()

            val text = bytes.toString(Charsets.UTF_8)
            Captured(
                exitReason = withTombstone.reason,
                signal = withTombstone.status,
                description = describeReason(withTombstone.reason),
                tombstone = text.ifBlank { null },
                digest = NativeFaultDigest.parse(text)
            )
        }.getOrNull()
    }

    /** Reads at most [limit] bytes, stopping at EOF. Never allocates more than the limit. */
    private fun readBounded(stream: InputStream, limit: Int): ByteArray {
        val buffer = ByteArrayOutputStream(minOf(limit, 16 * 1024))
        val chunk = ByteArray(8 * 1024)
        var remaining = limit
        while (remaining > 0) {
            val read = stream.read(chunk, 0, minOf(chunk.size, remaining))
            if (read <= 0) break
            buffer.write(chunk, 0, read)
            remaining -= read
        }
        return buffer.toByteArray()
    }

    /** `ApplicationExitInfo.REASON_*` has no public name helper before API 34. */
    fun describeReason(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "exited itself"
        ApplicationExitInfo.REASON_SIGNALED -> "killed by a signal"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "killed by low memory"
        ApplicationExitInfo.REASON_CRASH -> "crashed (Java)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed (native)"
        ApplicationExitInfo.REASON_ANR -> "stopped responding (ANR)"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permissions changed"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "killed for excessive resource use"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the user"
        ApplicationExitInfo.REASON_OTHER -> "other"
        else -> "reason code $reason"
    }

    /** One-line summary for the report, so the reason is readable without the enum. */
    fun describe(captured: Captured): String =
        "process exit: ${captured.description} (reason=${captured.exitReason}, status=${captured.signal})"
}
