package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The digest only earns its place if it can be trusted on two points: it must name the right
 * library, and it must never leak a path. Both are asserted directly rather than inferred.
 */
class NativeFaultDigestTest {

    private fun tombstone(vararg frames: String) = buildString {
        appendLine("*** *** *** *** *** *** *** *** *** *** *** *** *** *** *** ***")
        appendLine("Build fingerprint: 'vivo/1904/vivo1904:13/TP1A.220624.014/27:user/release-keys'")
        appendLine("signal 6 (SIGABRT), code -1 (SI_QUEUE), fault addr --------")
        appendLine("Abort message: 'Pointer tag for 0x7baccd4c0000 was truncated, see https://b/135754987.'")
        frames.forEach { appendLine(it) }
    }

    @Test
    fun `names the engine library and ignores the bionic frames in front of it`() {
        val digest = NativeFaultDigest.parse(
            tombstone(
                "    #00 pc 0000000000051a4c  /apex/com.android.runtime/lib64/bionic/libc.so (abort+164)",
                "    #01 pc 00000000000f4a6c  /data/app/~~x/com.kryon.launcher.qa-y/lib/arm64-v8a/libpojavexec.so (JLI_Launch+212)",
                "    #02 pc 0000000000a1b2c4  /data/user/0/com.kryon.launcher.qa/files/runtimes/native_engine/libmobileglues.so"
            )
        )

        assertNotNull(digest)
        digest!!
        assertEquals("6 (SIGABRT)", digest.signal)
        assertTrue(digest.locatesFault)
        assertEquals("libpojavexec.so", digest.firstEngineFrame!!.library)
        assertEquals(1, digest.firstEngineFrame!!.index)
    }

    @Test
    fun `the abort message is kept because it is the line that explains the trigger`() {
        val digest = NativeFaultDigest.parse(tombstone("    #00 pc 1  /system/lib64/libc.so"))
        assertEquals(
            "Pointer tag for 0x7baccd4c0000 was truncated, see https://b/135754987.",
            digest!!.abortMessage
        )
    }

    @Test
    fun `no absolute path survives parsing`() {
        val digest = NativeFaultDigest.parse(
            tombstone(
                "    #00 pc 1  /data/user/0/com.kryon.launcher.qa/files/instances/My Private World/native/libfoo.so",
                "    #01 pc 2  /data/app/~~abc==/com.kryon.launcher.qa-xyz==/lib/arm64-v8a/libmobileglues.so"
            )
        )!!
        // The instance directory is a user-chosen name; it must not be reachable from the result.
        val everything = buildString {
            append(digest.signal).append(digest.abortMessage)
            digest.frames.forEach { append(it.library).append(it.kind.label) }
        }
        assertFalse(everything.contains("My Private World"))
        assertFalse(everything.contains("/data/"))
        assertFalse(everything.contains("com.kryon"))
        digest.frames.forEach { assertFalse(it.library.contains('/')) }
    }

    @Test
    fun `a fully platform stack does not claim to locate the fault`() {
        val digest = NativeFaultDigest.parse(
            tombstone(
                "    #00 pc 1  /apex/com.android.runtime/lib64/bionic/libc.so (abort+164)",
                "    #01 pc 2  /system/lib64/libutils.so"
            )
        )!!
        assertFalse(digest.locatesFault)
        assertNull(digest.firstEngineFrame)
        // Still a real capture, so the render must say "inconclusive", not "nothing happened".
        val text = NativeFaultDigest.render(digest, captured = true)
        assertTrue(text.contains("does not identify a library"))
        assertFalse(text.contains("No native crash dump was available"))
    }

    @Test
    fun `jre frames are classified apart from engine frames`() {
        val digest = NativeFaultDigest.parse(
            tombstone(
                "    #00 pc 1  /data/user/0/com.kryon.launcher.qa/files/runtimes/jre/lib/aarch64/server/libjvm.so",
                "    #01 pc 2  /data/user/0/com.kryon.launcher.qa/files/runtimes/native_engine/libexithook.so"
            )
        )!!
        assertEquals(NativeFaultDigest.Kind.Jre, digest.frames[0].kind)
        // libjvm is not ours to fix, so the reported fault must be the engine library.
        assertEquals("libexithook.so", digest.firstEngineFrame!!.library)
    }

    @Test
    fun `repeated recursion through one library is collapsed`() {
        val digest = NativeFaultDigest.parse(
            tombstone(
                "    #00 pc 1  /data/user/0/p/files/runtimes/native_engine/libmobileglues.so",
                "    #01 pc 2  /data/user/0/p/files/runtimes/native_engine/libmobileglues.so",
                "    #02 pc 3  /data/user/0/p/files/runtimes/native_engine/libmobileglues.so"
            )
        )!!
        assertEquals(1, digest.frames.size)
    }

    @Test
    fun `text with no crash content parses to null rather than a fabricated result`() {
        assertNull(NativeFaultDigest.parse(""))
        assertNull(NativeFaultDigest.parse("I: Starting Minecraft 1.21\nW: no sound device"))
    }

    @Test
    fun `absent capture explains why instead of looking like a clean run`() {
        val text = NativeFaultDigest.render(null, captured = false)
        assertTrue(text.contains("No native crash dump was available"))
        assertTrue(text.contains("debuggable"))
        assertFalse(text.contains("locates"))
    }

    @Test
    fun `a jre path that also matches a system prefix is still reported as jre`() {
        // Regression: /apex/ was checked before /jre, so a runtime-pack library under an apex-like
        // path was labelled "system" and the digest blamed the platform for our own runtime.
        val digest = NativeFaultDigest.parse(
            tombstone("    #00 pc 1  /data/user/0/p/files/runtimes/jre/apex/lib/server/libjvm.so")
        )!!
        assertEquals(NativeFaultDigest.Kind.Jre, digest.frames[0].kind)
    }

    @Test
    fun `a shipped engine library is recognised even without its directory`() {
        // libc++_shared exists both in the engine pack and on the platform; when the dump has been
        // trimmed to a bare file name the engine set is the only remaining signal.
        val digest = NativeFaultDigest.parse(tombstone("    #09 pc 1  libc++_shared.so"))!!
        assertEquals(NativeFaultDigest.Kind.Engine, digest.frames[0].kind)
    }

    @Test
    fun `logcat-style frames with a symbol suffix still parse`() {
        val digest = NativeFaultDigest.parse(
            "      #00 pc 0000000000000abc  /apex/com.android.runtime/lib64/bionic/libc.so (abort+164)\n" +
                "      #01 pc 00000000000f4a6c  /data/user/0/p/files/native_engine/libpojavexec.so (JLI_Launch+212)\n"
        )
        assertNotNull(digest)
        assertEquals("libpojavexec.so", digest!!.firstEngineFrame?.library)
    }
}
