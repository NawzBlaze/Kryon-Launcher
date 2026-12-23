package com.kryon.launcher.core.model

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Kryon 1.0 wave 2 — single source of truth for download verification.
 *
 * Mojang artifacts, Modrinth files, JRE packs and renderer packs all need
 * the same three checks, and each module previously re-implemented them
 * (with subtle differences: case handling, length validation, timing
 * leaks from `String.equals`). This object centralizes them:
 *
 *  - expected digests are validated (correct hex length for the algorithm,
 *    hex characters only) so a truncated manifest value fails closed
 *    instead of silently "matching" nothing or everything;
 *  - comparisons use [MessageDigest.isEqual] (constant-time) so a digest
 *    mismatch does not leak how many leading bytes were right;
 *  - files are streamed in 64 KiB chunks so a 400 MB JRE pack is verified
 *    without loading it into memory.
 */
object ChecksumVerifier {

    enum class Algorithm(val hexLength: Int, val jcaName: String) {
        SHA1(40, "SHA-1"),
        SHA256(64, "SHA-256")
    }

    /** True when [expected] is well-formed hex of the right length. */
    fun isWellFormed(expected: String, algorithm: Algorithm): Boolean =
        expected.length == algorithm.hexLength &&
            expected.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /** Constant-time comparison of a computed hex digest against [expected]. */
    fun matchesHex(computedHex: String, expected: String, algorithm: Algorithm): Boolean {
        if (!isWellFormed(expected, algorithm)) return false
        if (computedHex.length != algorithm.hexLength) return false
        val computed = runCatching { computedHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray() }
            .getOrDefault(ByteArray(0))
        val expectedBytes = runCatching { expected.chunked(2).map { it.toInt(16).toByte() }.toByteArray() }
            .getOrDefault(ByteArray(0))
        if (computed.isEmpty() || expectedBytes.isEmpty()) return false
        return MessageDigest.isEqual(computed, expectedBytes)
    }

    /** Hex digest of [file] for [algorithm], streamed. Throws on IO errors. */
    fun hexOf(file: File, algorithm: Algorithm): String =
        file.inputStream().use { hexOf(it, algorithm) }

    /** Hex digest of [stream] for [algorithm]; the stream is consumed, not closed. */
    fun hexOf(stream: InputStream, algorithm: Algorithm): String {
        val digest = MessageDigest.getInstance(algorithm.jcaName)
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Verify [file] against [expected]; false (never throws) on bad input. */
    fun verifyFile(file: File, expected: String, algorithm: Algorithm): Boolean =
        runCatching {
            if (!file.isFile || !isWellFormed(expected, algorithm)) return false
            matchesHex(hexOf(file, algorithm), expected, algorithm)
        }.getOrDefault(false)
}
