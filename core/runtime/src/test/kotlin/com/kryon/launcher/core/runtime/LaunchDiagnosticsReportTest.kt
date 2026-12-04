package com.kryon.launcher.core.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LaunchDiagnosticsReportTest {

    private fun input(
        jvmArgs: List<String> = listOf(
            "java",
            "-Xmx2048M",
            "-cp",
            listOf("/data/a.jar", "/data/b.jar", "/data/c.jar").joinToString(File.pathSeparator),
            "net.minecraft.client.main.Main"
        ),
        gameArgs: List<String> = listOf(
            "--username", "KryonDev",
            "--uuid", "00000000000000000000000000000001",
            "--accessToken", "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0In0.c2lnbmF0dXJlLXZhbHVl",
            "--version", "1.21.1"
        ),
        timeline: LaunchEventTimeline = LaunchEventTimeline("launch-test") { 0L }
    ): LaunchDiagnosticsReport.Input {
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START, "VMLauncher.launchJVM")
        return LaunchDiagnosticsReport.Input(
            launchId = "launch-test",
            generatedAtMs = 1_700_000_000_000L,
            packageName = "com.kryon.launcher.qa",
            appVersionName = "0.6.0-rc1-qa",
            appVersionCode = 6,
            androidApi = 33,
            targetSdk = 35,
            deviceModel = "vivo 2015",
            activeAbi = "arm64-v8a",
            instanceName = "Vanilla 1.21.1",
            instanceId = "vanilla-1",
            minecraftVersion = "1.21.1",
            javaMajor = 21,
            jreRelease = JreReleaseInfo("21.0.5", 21, "aarch64", "Linux"),
            rendererId = "mobileglues",
            glesVersion = "OpenGL ES 3.2",
            gpuRenderer = "Adreno (TM) 610",
            maxHeapMb = 2048,
            xmxArg = "-Xmx2048M",
            availableRamBytes = 2L * 1024 * 1024 * 1024,
            totalRamBytes = 6L * 1024 * 1024 * 1024,
            heapUsedBytes = 512L * 1024 * 1024,
            heapMaxBytes = 2048L * 1024 * 1024,
            jvmArgs = jvmArgs,
            gameArgs = gameArgs,
            environment = mapOf(
                "POJAV_RENDERER" to "opengles3_mobileglues",
                "LIBGL_ES" to "3",
                "MG_DIR_PATH" to "/data/mobileglues"
            ),
            jliBlockers = listOf("LD_LIBRARY_PATH contained libjvm.so: /data/jre/lib/server"),
            timeline = timeline,
            attribution = timeline.attribute(exitCode = 6, isSignal = false, jliReturnCode = null),
            libraryReport = LibraryDiagnostics.render(emptyList(), "arm64-v8a"),
            extraNotes = listOf("exit explained from the exit hook, not from LoadJavaVM")
        )
    }

    @Test
    fun `report never contains the session token or the account name`() {
        val text = LaunchDiagnosticsReport.render(input())
        assertFalse("JWT must be redacted", text.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse("short token must be redacted", text.contains("c2lnbmF0dXJlLXZhbHVl"))
        assertFalse("username must not be exported", text.contains("KryonDev"))
        assertFalse("uuid must not be exported", text.contains("00000000000000000000000000000001"))
        assertTrue(text.contains("Account username and session token are intentionally not included"))
        assertFalse(LaunchArgsBuilder.containsSensitiveToken(text))
        // The flags themselves stay visible so the log is still diagnosable; only values go.
        assertTrue("the --username flag should remain readable", text.contains("--username"))
        assertTrue(text.contains(LaunchArgsBuilder.REDACTED))
    }

    @Test
    fun `report states the exit attribution instead of asserting a cause`() {
        val timeline = LaunchEventTimeline("launch-test") { 0L }
        timeline.mark(LaunchEventTimeline.Stage.JVM_CALL_START)
        timeline.mark(LaunchEventTimeline.Stage.EXIT_HOOK)
        timeline.markExit(6, isSignal = false, origin = "libexithook")
        val text = LaunchDiagnosticsReport.render(input(timeline = timeline))

        assertTrue(text.contains("attributed origin"))
        assertTrue(text.contains("implies LoadJavaVM() failure: false"))
        assertTrue("the stage timeline must be present", text.contains("jvm-call-start"))
        assertTrue(text.contains("exit-hook"))
    }

    @Test
    fun `report includes memory and device facts needed for the 6 GB budget question`() {
        val text = LaunchDiagnosticsReport.render(input())
        assertTrue(text.contains("available RAM: 2048 MB of 6144 MB"))
        assertTrue(text.contains("JVM heap in use: 512 MB of 2048 MB"))
        assertTrue(text.contains("heap cap used by the plan: 2048 MB"))
        assertTrue(text.contains("Android API: 33"))
        assertTrue(text.contains("process ABI: arm64-v8a"))
        assertTrue(text.contains("GLES: OpenGL ES 3.2"))
    }

    @Test
    fun `classpath is summarised rather than printed in full`() {
        val text = LaunchDiagnosticsReport.render(input())
        assertTrue(text.contains("classpath elided; 3 entries"))
        assertFalse("individual jar paths must not bloat the report", text.contains("/data/a.jar"))
    }

    @Test
    fun `jre release and jli blockers are visible`() {
        val text = LaunchDiagnosticsReport.render(input())
        assertTrue(text.contains("JAVA_VERSION=21.0.5"))
        assertTrue(text.contains("JLI pre-launch adjustments"))
        assertTrue(text.contains("LD_LIBRARY_PATH contained libjvm.so"))
    }

    @Test
    fun `missing jre release is described instead of omitted`() {
        val base = input()
        val text = LaunchDiagnosticsReport.render(base.copy(jreRelease = null))
        assertTrue(text.contains("JRE release: release file not readable"))
    }

    // ── Native heap pointer tagging ─────────────────────────────────────────────────────────────

    @Test
    fun `the report states the pointer tagging state explicitly`() {
        val rendered = LaunchDiagnosticsReport.render(
            input().copy(
                nativeHeapPointerTagging =
                    LaunchDiagnosticsReport.PointerTaggingState.Disabled
            )
        )
        assertTrue(
            "the report must name the attribute so a reader can search for it",
            rendered.contains("allowNativeHeapPointerTagging")
        )
        assertTrue(
            "the report must say it was disabled by this build",
            rendered.contains("DISABLED")
        )
    }

    @Test
    fun `a disabled opt-out carries an explicit caveat`() {
        // The single most dangerous misreading of this report is "tagging off, so it is fixed".
        // The caveat must be in the artifact the user shares, not only in our documentation.
        val rendered = LaunchDiagnosticsReport.render(
            input().copy(
                nativeHeapPointerTagging =
                    LaunchDiagnosticsReport.PointerTaggingState.Disabled
            )
        )
        assertTrue(
            "a disabled opt-out must not be presented as a fix",
            rendered.contains("does not fix a native", ignoreCase = true)
        )
    }

    @Test
    fun `the platform default state does not claim tagging was disabled`() {
        val rendered = LaunchDiagnosticsReport.render(
            input().copy(
                nativeHeapPointerTagging =
                    LaunchDiagnosticsReport.PointerTaggingState.PlatformDefault
            )
        )
        assertTrue(rendered.contains("platform default"))
        assertFalse(
            "a build that did not change the attribute must not report it as disabled",
            rendered.contains("DISABLED by this build")
        )
    }

    @Test
    fun `an unknown state says so rather than guessing`() {
        val rendered = LaunchDiagnosticsReport.render(
            input().copy(
                nativeHeapPointerTagging = LaunchDiagnosticsReport.PointerTaggingState.Unknown
            )
        )
        assertTrue(
            "an unreadable value must be reported as unknown, never as a value",
            rendered.contains("unknown")
        )
    }

    @Test
    fun `every tagging state has a distinct report value`() {
        val values = LaunchDiagnosticsReport.PointerTaggingState.entries.map { it.reportValue }
        assertEquals(
            "two states rendering identically would make reports ambiguous",
            values.size,
            values.toSet().size
        )
    }
    @Test
    fun `a captured native fault names the library in the report`() {
        val digest = NativeFaultDigest.parse(
            "signal 6 (SIGABRT)\n" +
                "    #00 pc 0000000000051a4c  /apex/com.android.runtime/lib64/bionic/libc.so (abort+164)\n" +
                "    #01 pc 00000000000f4a6c  /data/user/0/p/files/native_engine/libpojavexec.so\n"
        )
        val rendered = LaunchDiagnosticsReport.render(
            input().copy(
                nativeFault = LaunchDiagnosticsReport.NativeFaultSection(
                    digest = digest,
                    captured = true,
                    summary = "process exit: crashed (native) (reason=5, status=6)"
                )
            )
        )
        assertTrue("the faulting library must appear", rendered.contains("libpojavexec.so"))
        assertTrue("the signal must appear", rendered.contains("SIGABRT"))
        assertTrue("the exit reason must appear", rendered.contains("reason=5"))
    }

    @Test
    fun `an unreadable exit buffer is not rendered as a clean run`() {
        val rendered = LaunchDiagnosticsReport.render(input())
        assertTrue(
            "a null capture must explain itself, not stay silent",
            rendered.contains("No native crash dump was available")
        )
    }
}
